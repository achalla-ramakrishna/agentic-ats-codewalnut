import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { HiringFlowList } from './HiringFlowList'

const counts = { CALL: 40, AI_INTERVIEW: 6, CODING: 45, IN_PERSON: 1, HR: 0, OFFER: 2 }
const asha = {
  applicationId: 'a1', name: 'Asha Sample', jobId: 'j1', jobTitle: 'Java Developer', fit: 82, step: 'AI interview · Taken (50)',
  waitingOn: 'You', next: 'IN_PERSON', lastActivity: null,
}
const ravi = { ...asha, applicationId: 'a2', name: 'Ravi Sample', fit: null, step: 'Coffee Chat · Sent', waitingOn: 'Candidate', next: null }
const row = { id: 'a1', jobId: 'j1', jobTitle: 'Java Developer', name: 'Asha Sample', email: 'asha@example.com', stage: 'SELECTED_FOR_INTERVIEW' }
const steps = [
  { key: 'CALL', label: '15 min call', state: 'SKIPPED', result: null, who: null, at: null, links: [], notes: [] },
  { key: 'AI_INTERVIEW', label: 'AI interview', state: 'DONE', result: 'Taken', who: null, at: null, links: [], notes: [] },
  { key: 'CODING', label: 'Coding assignment', state: 'NEXT', result: null, who: null, at: null, links: [], notes: [] },
  { key: 'IN_PERSON', label: 'In person interview', state: 'NEXT', result: null, who: null, at: null, links: [], notes: [] },
  { key: 'HR', label: 'HR round', state: 'NEXT', result: null, who: null, at: null, links: [], notes: [] },
  { key: 'OFFER', label: 'Offer', state: 'NEXT', result: null, who: null, at: null, links: [], notes: [] },
]

const ladder = { finished: { CALL: 30, AI_INTERVIEW: 21, CODING: 53, IN_PERSON: 11, HR: 3, OFFER: 2 }, joined: 1, seats: 5 }
const list = (over: object) => ({ counts, coding: { sent: 719, handedIn: 53, toReview: 45 }, ladder, need: 'IN_PERSON', rows: [asha], total: 1, page: 0, pages: 1, ...over })

function show(onStarted = vi.fn(), over: { jobId?: string; canStart?: boolean } = {}) {
  const fetch = fakeFetch([
    { path: '/hiring-flow?q=ravi', body: list({ need: null, rows: [ravi], counts: { CALL: 0, AI_INTERVIEW: 0, CODING: 0, IN_PERSON: 0, HR: 0 } }) },
    { path: '/hiring-flow?need=HR', body: list({ need: 'HR', rows: [], total: 0 }) },
    { path: '/hiring-flow?need=CODING', body: list({ need: 'CODING', rows: [{ ...ravi, step: 'Coding assignment · Handed in', waitingOn: 'Reviewer' }] }) },
    { path: '/hiring-flow', body: list({}) },
    { path: '/applications/a1/journey', body: { steps } },
    { method: 'POST', path: '/applications/a1/interviews', status: 201, body: {
      id: 'i1', startAt: '2027-01-15T05:30:00Z', endAt: '2027-01-15T06:15:00Z', timeZone: 'Asia/Kolkata', interviewers: [], status: 'SCHEDULED' } },
    { path: '/applications/a1', body: row },
    { path: '/google/status', body: { available: true, calendarConnected: true, mailConnected: true, redirectUri: 'x' } },
  ])
  render(
    <MemoryRouter>
      <HiringFlowList jobId="" canStart canMessage onStarted={onStarted} {...over} />
    </MemoryRouter>,
  )
  return fetch
}

describe('HiringFlowList (INT-54)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows who is ready for each step and books the next one in place', async () => {
    const started = vi.fn()
    const fetch = show(started)
    const people = await screen.findByRole('list', { name: 'Candidates' })
    expect(await within(people).findByRole('link', { name: 'Asha Sample' })).toHaveAttribute('href', '/candidates/a1')
    expect(screen.getByRole('button', { name: 'Step 1 - 15 min call 40' })).toHaveAttribute('aria-pressed', 'false')
    expect(screen.getByRole('button', { name: 'Step 4 - In person interview 1' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('button', { name: 'Step 6 - Offer 2' })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Book interview: Asha Sample' }))
    const window = await screen.findByRole('dialog')
    await userEvent.type(await within(window).findByLabelText(/Interviewers/), 'priya@codewalnut.test')
    expect(fetch.mock.calls.some(([, init]) => init?.method === 'POST')).toBe(false) // nothing sent yet
    await userEvent.click(within(window).getByRole('button', { name: 'Schedule & send invite' }))
    expect(await screen.findByText(/Asha Sample: Booked for/)).toBeInTheDocument()
    expect(started).toHaveBeenCalled()
  })

  it('switches step, finds anyone, and offers no button while someone else has to act', async () => {
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'Step 5 - HR round 0' }))
    expect(await screen.findByText('Nobody is at this step.')).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Find a candidate'), 'ravi')
    // The chosen step stays in the question; the server ignores it for a search.
    await waitFor(() => expect(vi.mocked(fetch).mock.calls.some(([url]) => String(url).includes('q=ravi'))).toBe(true))
  })

  it('says how the coding assignments stand at that step, those sent by email included (ASMT-56)', async () => {
    show()
    await screen.findByRole('link', { name: 'Asha Sample' })
    expect(screen.queryByText(/to review/)).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Step 3 - Coding assignment 45' }))
    expect(await screen.findByText(/Coding assignment · Handed in/)).toHaveTextContent('waiting on Reviewer')
    expect(screen.getByRole('link', { name: 'Review them' })).toHaveAttribute('href', '/coding-assignments')
    expect(screen.getByRole('link', { name: 'Review them' }).parentElement).toHaveTextContent('719 sent · 53 handed in · 45 to review')
  })

  it('shows one opening without repeating its name, and no buttons to people who only look (INT-56)', async () => {
    const mock = show(vi.fn(), { jobId: 'j1', canStart: false })
    await screen.findByRole('link', { name: 'Asha Sample' })
    expect(String(mock.mock.calls[0][0])).toContain('jobId=j1')
    expect(screen.queryByText(/Java Developer/)).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Book interview: Asha Sample' })).not.toBeInTheDocument()
  })

  it('is a ladder with the goal at the top: who is on each step, and who finished it (INT-59)', async () => {
    show()
    const steps = await screen.findByRole('group', { name: 'Steps' })
    await within(steps).findByText('of 5 to fill')
    const rungs = [...steps.querySelectorAll('.ladder-rung')].map((r) => r.textContent)
    expect(rungs).toEqual([
      'Goal - Joined 1of 5 to fill',
      'Step 6 - Offer 2 here now2 sent',
      'Step 5 - HR round 0 here now3 held',
      'Step 4 - In person interview 1 here now11 held',
      'Step 3 - Coding assignment 45 here now53 handed in',
      'Step 2 - AI interview 6 here now21 taken',
      'Step 1 - 15 min call 40 here now30 done',
    ])
    // A figure for each person stands on their rung.
    expect([...steps.querySelectorAll('.ladder-stand')].map((r) => r.querySelectorAll('i').length)).toEqual([1, 2, 0, 1, 45, 6, 40])
    expect(screen.getByText('Each figure is one person.')).toBeInTheDocument()
  })

  it('lets a figure stand for more people when a step is crowded (INT-59)', async () => {
    fakeFetch([{ path: '/hiring-flow', body: list({ counts: { ...counts, CALL: 574, AI_INTERVIEW: 149 } }) }])
    render(
      <MemoryRouter>
        <HiringFlowList jobId="" canStart canMessage onStarted={vi.fn()} />
      </MemoryRouter>,
    )
    expect(await screen.findByText('Each figure is up to 10 people.')).toBeInTheDocument()
    const call = screen.getByRole('button', { name: 'Step 1 - 15 min call 574' })
    expect(call.querySelectorAll('i')).toHaveLength(58)
    expect(screen.getByRole('button', { name: 'Step 4 - In person interview 1' }).querySelectorAll('i')).toHaveLength(1)
  })

  it('opens the whole flow for one candidate', async () => {
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'All steps for Asha Sample' }))
    const all = await screen.findByRole('list', { name: 'Hiring steps' })
    expect(within(all).getByRole('button', { name: 'Send assignment' })).toBeInTheDocument()
    expect(within(all).getByRole('button', { name: 'Arrange the call' })).toBeInTheDocument()
    expect(within(all).getByText('HR makes it once the HR round is accepted; Finance approves it.')).toBeInTheDocument()
  })

  it('says who has to act when a search finds someone who is waiting', async () => {
    show()
    await screen.findByRole('link', { name: 'Asha Sample' })
    await userEvent.type(screen.getByLabelText('Find a candidate'), 'ravi')
    expect(await screen.findByText(/waiting on Candidate/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /: Ravi Sample$/ })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Step 1 - 15 min call 40' })).toBeInTheDocument() // still everyone, not just whom it found
  })
})
