import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { JourneyStep } from '../api/openingDashboard'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch, type FakeRoute } from '../test/fakeFetch'

const recruiter: Me = {
  id: 'u1',
  email: 'recruiter@codewalnut.test',
  name: 'Dev Recruiter',
  roles: ['RECRUITER'],
  capabilities: ['VIEW_JOBS', 'MANAGE_JOBS', 'VIEW_CANDIDATES', 'MESSAGE_CANDIDATES', 'VIEW_INTERVIEWS'],
  navigation: [
    { key: 'jobs', label: 'Openings', path: '/jobs' },
    { key: 'candidates', label: 'Candidates', path: '/candidates' },
  ],
}
const manager: Me = { ...recruiter, capabilities: ['VIEW_JOBS', 'VIEW_CANDIDATES', 'VIEW_INTERVIEWS'] }

const row = {
  id: 'a1', jobId: 'j1', jobTitle: 'React Developer', clientName: null, candidateId: 'c1', name: 'Asha Example', email: 'asha@example.com',
  phone: null, stage: 'SOURCED', stageLabel: 'Applied / Sourced', updatedAt: '2026-12-24T10:00:00Z', lastNote: null, documents: [],
}
const step = (s: Partial<JourneyStep> & Pick<JourneyStep, 'key' | 'label'>): JourneyStep => ({
  state: 'NEXT', result: null, who: null, at: null, links: [], mark: null, notes: [], ...s,
})
const steps: JourneyStep[] = [
  step({ key: 'CALL', label: '15 min call' }),
  step({ key: 'AI_INTERVIEW', label: 'AI interview' }),
  step({ key: 'CODING', label: 'Coding assignment' }),
  step({ key: 'IN_PERSON', label: 'In person interview' }),
  step({ key: 'HR', label: 'HR round' }),
  step({ key: 'OFFER', label: 'Offer' }),
  step({ key: 'ONBOARDING', label: 'Onboarding' }),
]
const later: JourneyStep[] = [
  step({ key: 'CALL', label: '15 min call', state: 'DONE', result: 'Accepted', who: 'Dev Recruiter', at: '2026-12-20T10:00:00Z',
    links: [{ label: 'Read the feedback', href: '/interviews/i1/feedback', external: false }] }),
  step({ key: 'AI_INTERVIEW', label: 'AI interview', state: 'SKIPPED' }),
  step({ key: 'CODING', label: 'Coding assignment', state: 'DONE', result: 'Accepted',
    links: [{ label: 'Pull request', href: 'https://github.com/example/repo/pull/7', external: true }] }),
  ...steps.slice(3),
]
const journey = (list: JourneyStep[]) => ({
  applicationId: 'a1', jobId: 'j1', name: 'Asha Example', email: 'asha@example.com', jobTitle: 'React Developer', stage: 'Applied / Sourced',
  step: 'Coding assignment · Accepted', waitingOn: 'You', steps: list,
  events: [{ at: '2026-12-21T10:00:00Z', icon: '📌', title: 'Note by recruiter@codewalnut.test', detail: 'Free from January' }],
})

function open(me: Me, list: JourneyStep[], extra: FakeRoute[] = [], at = '/candidates/a1') {
  const mock = fakeFetch([
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: me },
    { path: '/stages', body: [{ key: 'SOURCED', label: 'Applied / Sourced', exit: false }, { key: 'REJECTED', label: 'Rejected', exit: true }] },
    ...extra,
    { path: '/applications/a1/journey', body: journey(list) },
    { path: '/applications/a1/interviews', body: [] },
    { path: '/applications/a1/messages', body: [] },
    { path: '/google/status', body: { available: true, calendarConnected: true, mailConnected: true, redirectUri: 'x' } },
    { path: '/applications/a1', body: row },
  ])
  render(
    <MemoryRouter initialEntries={[at]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
  return mock
}

const sent = (mock: ReturnType<typeof fakeFetch>, end: string) =>
  mock.mock.calls.filter(([url, init]) => String(url).endsWith(end) && init?.method && init.method !== 'GET').map(([, init]) => JSON.parse(String(init!.body)))

describe('CandidatePage (PIPE-54)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows what every step gave, who did it and what was skipped', async () => {
    open(recruiter, later)
    const list = await screen.findByRole('list', { name: 'Hiring steps' })
    const items = within(list).getAllByRole('listitem')
    expect(items).toHaveLength(7)
    expect(items[0]).toHaveTextContent('Accepted')
    expect(items[0]).toHaveTextContent('Dev Recruiter')
    expect(within(items[0]).getByRole('link', { name: 'Read the feedback' })).toHaveAttribute('href', '/interviews/i1/feedback')
    expect(items[1]).toHaveTextContent('Skipped')
    expect(within(items[2]).getByRole('link', { name: 'Pull request' })).toHaveAttribute('href', 'https://github.com/example/repo/pull/7')
    expect(within(items[3]).getByRole('button', { name: 'Book interview' })).toBeInTheDocument()
    expect(within(items[5]).queryByRole('button')).not.toBeInTheDocument()
    expect(screen.getByText(/waiting on You/)).toBeInTheDocument()
  })

  it('stops offering skipped steps once there is an offer', async () => {
    open(recruiter, [
      step({ key: 'CALL', label: '15 min call', state: 'SKIPPED' }),
      ...later.slice(1, 3),
      step({ key: 'IN_PERSON', label: 'In person interview', state: 'DONE', result: 'Accepted' }),
      step({ key: 'HR', label: 'HR round', state: 'DONE', result: 'Accepted' }),
      step({ key: 'OFFER', label: 'Offer', state: 'NOW', result: 'With Finance' }),
      step({ key: 'ONBOARDING', label: 'Onboarding' }),
    ])
    const list = await screen.findByRole('list', { name: 'Hiring steps' })
    expect(within(list).getByText('With Finance')).toBeInTheDocument()
    expect(within(list).getAllByRole('button').every((b) => b.textContent === 'Add note')).toBe(true)
  })

  it('arranges the 15 min call with the AI or with a person (INT-52)', async () => {
    const mock = open(recruiter, steps, [
      { method: 'POST', path: '/ai-interviews/coffee-chats', body: { sent: ['Asha Example'], skipped: [] } },
      { path: '/interview-pack', body: [] },
    ])
    await userEvent.click(await screen.findByRole('button', { name: 'Arrange the call' }))
    const dialog = screen.getByRole('dialog', { name: '15 min call: Asha Example' })
    await userEvent.click(within(dialog).getByRole('radio', { name: 'A person: pick a time' }))
    expect(await within(dialog).findByLabelText('Round')).toHaveValue('SCREENING')
    expect(within(dialog).getByLabelText('Duration')).toHaveValue('15')
    await userEvent.click(within(dialog).getByRole('radio', { name: 'AI Coffee Chat' }))
    await userEvent.click(within(dialog).getByRole('button', { name: 'Send the Coffee Chat' }))
    expect(await screen.findByText(/Sent the AI Coffee Chat to Asha Example/)).toBeInTheDocument()
    expect(sent(mock, '/ai-interviews/coffee-chats')).toEqual([{ applicationIds: ['a1'], dueDays: 2, sendEmail: true }])
  })

  it('shows what was said and sent at each step, newest first (PIPE-61)', async () => {
    const long = `Please find my work. ${'It covers search and paging. '.repeat(20)}Thank you.`
    open(recruiter, [
      ...steps.slice(0, 2),
      step({ key: 'CODING', label: 'Coding assignment', state: 'NOW', result: 'Handed in', notes: [
        { at: '2026-12-28T05:00:00Z', how: 'Email', in: true, who: 'Asha Example', text: long },
        { at: '2026-12-27T05:00:00Z', how: 'Email', in: false, who: 'recruiter@codewalnut.test', text: '“Your assignment” How is it going?' },
        { at: '2026-12-26T05:00:00Z', how: 'Call', in: false, who: 'recruiter@codewalnut.test', text: null },
      ] }),
      ...steps.slice(3),
    ])
    const notes = await screen.findByRole('list', { name: 'Notes: Coding assignment' })
    const items = within(notes).getAllByRole('listitem')
    expect(items).toHaveLength(2)
    expect(items[0]).toHaveTextContent('Email from Asha')
    expect(items[0]).not.toHaveTextContent('Thank you.')
    expect(items[1]).toHaveTextContent('Email to Asha · recruiter@codewalnut.test')
    await userEvent.click(within(items[0]).getByRole('button', { name: 'Read all' }))
    expect(items[0]).toHaveTextContent('Thank you.')
    await userEvent.click(screen.getByRole('button', { name: 'Show all 3 notes' }))
    expect(within(notes).getAllByRole('listitem')[2]).toHaveTextContent('Call · recruiter@codewalnut.test')
    expect(screen.queryByRole('list', { name: 'Notes: 15 min call' })).not.toBeInTheDocument()
  })

  it('adds a call or a plain note to one step (PIPE-61)', async () => {
    const mock = open(recruiter, steps, [
      { method: 'POST', path: '/applications/a1/contacts', body: {} },
      { method: 'POST', path: '/applications/a1/notes', body: {} },
    ])
    await userEvent.click(await screen.findByRole('button', { name: 'Add note: HR round' }))
    let dialog = screen.getByRole('dialog', { name: 'HR round: note about Asha Example' })
    await userEvent.type(within(dialog).getByLabelText(/What was said/), 'Can join in January')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Saved under HR round.')).toBeInTheDocument()
    expect(sent(mock, '/contacts')).toEqual([{ how: 'CALL', note: 'Can join in January', step: 'HR' }])

    await userEvent.click(screen.getByRole('button', { name: 'Add note: 15 min call' }))
    dialog = screen.getByRole('dialog')
    await userEvent.selectOptions(within(dialog).getByLabelText('How'), 'NOTE')
    expect(within(dialog).getByRole('button', { name: 'Save' })).toBeDisabled()
    await userEvent.type(within(dialog).getByLabelText('Note'), 'Prefers mornings')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Saved under 15 min call.')).toBeInTheDocument()
    expect(sent(mock, '/notes')).toEqual([{ text: 'Prefers mornings', step: 'CALL' }])
  })

  it('offers no notes to people who may only look, and only contacts to those who may not edit openings (PIPE-61)', async () => {
    open(manager, steps)
    await screen.findByRole('list', { name: 'Hiring steps' })
    expect(screen.queryByRole('button', { name: /Add note/ })).not.toBeInTheDocument()
    cleanup()
    open({ ...manager, capabilities: [...manager.capabilities, 'MESSAGE_CANDIDATES'] }, steps)
    await userEvent.click(await screen.findByRole('button', { name: 'Add note: HR round' }))
    expect(screen.queryByRole('option', { name: 'Just a note' })).not.toBeInTheDocument()
  })

  it('says how a step went and goes on to the next one (PIPE-58)', async () => {
    const mock = open(recruiter, steps, [{ method: 'PUT', path: '/applications/a1/steps/CALL', status: 204 }])
    await userEvent.click(await screen.findByRole('button', { name: 'Update status: 15 min call' }))
    const dialog = screen.getByRole('dialog', { name: '15 min call: Asha Example' })
    expect(within(dialog).getByRole('radio', { name: /^Passed/ })).toBeChecked()
    expect(within(dialog).queryByRole('button', { name: 'Clear this status' })).not.toBeInTheDocument()
    await userEvent.type(within(dialog).getByLabelText(/Note for the team/), 'Spoke by phone')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('15 min call: passed. Asha can go on to the next step.')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(sent(mock, '/steps/CALL')).toEqual([{ status: 'PASSED', note: 'Spoke by phone' }])
  })

  it('shows the status someone gave, and clears it', async () => {
    const mock = open(
      recruiter,
      [step({ key: 'CALL', label: '15 min call', state: 'DONE', result: 'Taken', who: 'Dev Recruiter', mark: 'NOT_PASSED' }), ...steps.slice(1)],
      [{ method: 'DELETE', path: '/applications/a1/steps/CALL', status: 204 }],
    )
    const items = within(await screen.findByRole('list', { name: 'Hiring steps' })).getAllByRole('listitem')
    expect(items[0]).toHaveTextContent('Not passed')
    await userEvent.click(within(items[0]).getByRole('button', { name: 'Update status: 15 min call' }))
    await userEvent.click(screen.getByRole('button', { name: 'Clear this status' }))
    expect(await screen.findByText(/follows what happened in the app/)).toBeInTheDocument()
    expect(mock.mock.calls.some(([url, init]) => String(url).endsWith('/steps/CALL') && init?.method === 'DELETE')).toBe(true)
  })

  it('keeps the form open when the status is refused, and never offers to skip the HR round', async () => {
    open(recruiter, steps, [{ method: 'PUT', path: '/applications/a1/steps/HR', status: 409, body: { error: 'Asha Example already has an offer' } }])
    await userEvent.click(await screen.findByRole('button', { name: 'Update status: HR round' }))
    expect(screen.queryByRole('radio', { name: /Skip this step/ })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('already has an offer')
    expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled()
  })

  it('rejects only with a reason, and leaves telling the candidate to the recruiter', async () => {
    const mock = open(recruiter, later, [{ method: 'PATCH', path: '/applications/a1/stage', body: { ...row, stage: 'REJECTED' } }])
    await userEvent.selectOptions(await screen.findByLabelText('Stage'), 'REJECTED')
    expect(screen.getByRole('button', { name: 'Reject' })).toBeDisabled()
    expect(sent(mock, '/stage')).toEqual([])
    await userEvent.type(screen.getByLabelText(/Why are they rejected/), 'Not enough React yet')
    await userEvent.click(screen.getByRole('button', { name: 'Reject' }))
    expect(await screen.findByText(/Let them know/)).toBeInTheDocument()
    expect(sent(mock, '/stage')).toEqual([{ stage: 'REJECTED', note: 'Not enough React yet' }])
    expect(sent(mock, '/messages')).toEqual([])
  })

  it('opens the conversation an older link asks for, and shows the history', async () => {
    open(recruiter, later, [{ path: '/jobs/j1', status: 404 }], '/jobs/j1?candidate=a1&tab=team')
    expect(await screen.findByRole('tab', { name: 'Messages' })).toHaveAttribute('aria-selected', 'true')
    expect(screen.getByRole('button', { name: 'Team only' })).toHaveAttribute('aria-pressed', 'true')
    await userEvent.click(screen.getByRole('tab', { name: 'History' }))
    expect(await screen.findByText('Free from January')).toBeInTheDocument()
  })

  it('lets a hiring manager read it but not start steps or change the stage', async () => {
    open(manager, steps)
    await screen.findByRole('list', { name: 'Hiring steps' })
    expect(screen.queryByRole('button', { name: 'Arrange the call' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Update status/ })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Stage')).not.toBeInTheDocument()
    expect(screen.queryByRole('tab', { name: 'Messages' })).not.toBeInTheDocument()
  })
})

describe('CandidatesPage (PIPE-55)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('lists where everyone is, a page at a time, and links to their page', async () => {
    const listed = { applicationId: 'a1', name: 'Asha Example', email: 'asha@example.com', phone: null, jobId: 'j1', jobTitle: 'React Developer',
      clientName: 'Acme', stage: 'Applied / Sourced', step: '15 min call · Sent', waitingOn: 'Candidate', lastActivity: '2026-12-24T10:00:00Z' }
    const mock = open(recruiter, steps, [{ path: '/candidates?', body: { rows: [listed], total: 73, page: 0, pages: 2 } }], '/candidates')
    expect(await screen.findByRole('link', { name: 'Asha Example' })).toHaveAttribute('href', '/candidates/a1')
    expect(screen.getByRole('cell', { name: 'Candidate' })).toBeInTheDocument()
    expect(screen.getByText('73 candidates · page 1 of 2')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Next ›' }))
    await vi.waitFor(() => expect(mock.mock.calls.some(([url]) => String(url).includes('/candidates?page=1'))).toBe(true))
    await userEvent.type(screen.getByLabelText('Search'), 'asha')
    await vi.waitFor(() => expect(mock.mock.calls.some(([url]) => String(url).includes('/candidates?page=0&q=asha'))).toBe(true))
  })
})
