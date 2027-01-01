import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

const interviewer: Me = {
  id: 'u1',
  email: 'interviewer@codewalnut.test',
  name: 'Dev Interviewer',
  roles: ['INTERVIEWER'],
  capabilities: ['VIEW_INTERVIEWS'],
  navigation: [{ key: 'interviews', label: 'Interviews', path: '/interviews' }],
}

const interview = (id: string, name: string) => ({
  id,
  applicationId: 'a1',
  jobId: 'j1',
  jobTitle: 'Java Intern',
  candidateName: name,
  title: 'CodeWalnut interview',
  startAt: '2026-10-04T05:30:00Z',
  endAt: '2026-10-04T06:15:00Z',
  timeZone: 'Asia/Kolkata',
  interviewers: ['interviewer@codewalnut.test'],
  message: null,
  status: 'SCHEDULED',
  meetLink: 'https://meet.google.com/abc-defg-hij',
  calendarLink: null,
  organizerEmail: 'recruiter@codewalnut.test',
  cancelReason: null,
  createdAt: '2026-10-01T00:00:00Z',
})

const page = () =>
  render(
    <MemoryRouter initialEntries={['/interviews']}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )

const group = (name: string) => screen.findByRole('list', { name })

describe('InterviewsPage (INT-34, INT-53)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('puts the feedback you owe first and what is done last', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: interviewer },
      { path: '/interviews/feedback-due', body: [interview('i1', 'Asha Rao')] },
      { path: '/interviews/recent', body: [
        { interview: interview('i1', 'Asha Rao'), submitted: 0, panelSize: 2, onPanel: true, mineSubmitted: false, canSubmit: true },
        { interview: interview('i2', 'Ravi Kumar'), submitted: 2, panelSize: 2, onPanel: true, mineSubmitted: true, canSubmit: true },
      ] },
      { path: '/interviews', body: [interview('i3', 'Meera Iyer')] },
    ])
    page()
    const due = await group('Waiting for your feedback')
    expect(within(due).getByText('Asha Rao')).toBeInTheDocument()
    expect(within(due).getByRole('link', { name: 'Give feedback' })).toHaveAttribute('href', '/interviews/i1/feedback')
    const next = await group('Coming up')
    expect(await within(next).findByRole('link', { name: 'Join Google Meet' })).toHaveAttribute('href', 'https://meet.google.com/abc-defg-hij')
    const done = await group('Done in the last 30 days')
    expect(within(done).getByText('Ravi Kumar')).toBeInTheDocument()
    expect(within(done).getByRole('link', { name: 'View feedback' })).toBeInTheDocument()
    // An interviewer has no candidate list to open, nobody to chase and no HR rounds to book.
    expect(screen.queryByRole('link', { name: 'Asha Rao' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Ask for feedback/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('list', { name: /book the HR round/ })).not.toBeInTheDocument()
  })

  it('gives HR the candidates the interviewers accepted (INT-51)', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: { ...interviewer, roles: ['HR'], capabilities: ['VIEW_INTERVIEWS', 'RUN_HR_ROUNDS'] } },
      { path: '/interviews/feedback-due', body: [] },
      { path: '/interviews/recent', body: [] },
      { path: '/interviews/hr-to-book', body: [
        { applicationId: 'a7', candidateName: 'Asha Rao', jobTitle: 'Java Intern', interviewId: 'i1', acceptedBy: ['Dev Interviewer'], acceptedAt: '2026-10-04T07:00:00Z' },
      ] },
      { path: '/interviews', body: [] },
    ])
    page()
    const list = await group('Accepted by the interviewers: book the HR round')
    expect(within(list).getByText('Asha Rao')).toBeInTheDocument()
    expect(within(list).getByText(/Dev Interviewer/)).toBeInTheDocument()
  })

  it('lists who joined, and lets the hiring team say how an interview went (INT-55)', async () => {
    const mock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: { ...interviewer, roles: ['RECRUITER'], capabilities: ['VIEW_INTERVIEWS', 'MANAGE_JOBS'] } },
      { path: '/interviews/feedback-due', body: [] },
      { method: 'PUT', path: '/applications/a1/steps/CALL', body: {} },
      { path: '/interviews/recent', body: [
        { interview: { ...interview('i1', 'Asha Rao'), round: 'SCREENING', joined: 'Asha R (14 min), Dev Recruiter (16 min)' }, submitted: 0, panelSize: 1, onPanel: false, mineSubmitted: false, canSubmit: true, settled: false },
        { interview: { ...interview('i2', 'Ravi Kumar'), round: 'SCREENING' }, submitted: 0, panelSize: 1, onPanel: false, mineSubmitted: false, canSubmit: true, settled: true },
      ] },
      { path: '/interviews/hr-to-book', body: [] },
      { path: '/interviews', body: [{ ...interview('i3', 'Meera Iyer'), round: 'HR', candidateReply: 'declined' }] },
    ])
    page()
    const missing = await group('Feedback missing')
    expect(within(missing).getByText('In the Google Meet: Asha R (14 min), Dev Recruiter (16 min)')).toBeInTheDocument()
    // The team already said how it went, or the candidate is past it.
    expect(within(missing).queryByText('Ravi Kumar')).not.toBeInTheDocument()
    expect(within(await group('Coming up')).getByText('Declined the invitation')).toBeInTheDocument()

    await userEvent.click(within(missing).getByRole('button', { name: 'Say how it went: Asha Rao' }))
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Save' }))
    expect(await screen.findByText(/15 min call: .*Asha can go on to the next step/)).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    const put = mock.mock.calls.find(([, init]) => init?.method === 'PUT')
    expect(JSON.parse(String(put?.[1]?.body))).toMatchObject({ status: 'PASSED' })
  })

  it('shows the steps and interviews of the opening you choose (INT-56)', async () => {
    const flow = (names: string[]) => ({
      counts: { RESUME: 0, AI_INTERVIEW: 0, CODING: 0, CALL: names.length, IN_PERSON: 0, HR: 0, OFFER: 0 }, need: 'CALL', late: 0, rule: null, total: names.length, page: 0, pages: 1,
      rows: names.map((name) => ({ applicationId: name, name, jobId: 'j1', jobTitle: 'Java Intern', fit: 80, step: 'New', waitingOn: 'You', next: 'CALL', lastActivity: null })),
    })
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: { ...interviewer, roles: ['RECRUITER'], capabilities: ['VIEW_INTERVIEWS', 'MANAGE_JOBS', 'VIEW_CANDIDATES'], navigation: [{ key: 'interviews', label: 'Hiring steps', path: '/interviews' }] } },
      { path: '/jobs', body: [{ id: 'j1', title: 'Java Intern', status: 'OPEN' }, { id: 'j2', title: 'React Lead', status: 'OPEN' }, { id: 'j3', title: 'Old role', status: 'CLOSED' }] },
      { path: '/hiring-flow?jobId=j2', body: flow(['Ravi Kumar']) },
      { path: '/hiring-flow', body: flow(['Asha Rao', 'Ravi Kumar']) },
      { path: '/interviews/feedback-due', body: [] },
      { path: '/interviews/recent', body: [] },
      { path: '/interviews', body: [interview('i1', 'Meera Iyer'), { ...interview('i2', 'Kiran Das'), jobId: 'j2' }] },
    ])
    page()
    expect(await screen.findByRole('heading', { name: 'Hiring steps' })).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Step 4 - 15 min call 2' })).toHaveAttribute('aria-pressed', 'true')
    expect(within(await group('Coming up')).getAllByRole('listitem')).toHaveLength(2)
    const opening = screen.getByLabelText('Opening')
    expect(within(opening).getAllByRole('option').map((o) => o.textContent)).toEqual(['All open positions', 'Java Intern', 'React Lead'])

    await userEvent.selectOptions(opening, 'React Lead')
    expect(await screen.findByRole('button', { name: 'Step 4 - 15 min call 1' })).toBeInTheDocument()
    expect(within(await group('Candidates')).queryByText('Asha Rao')).not.toBeInTheDocument()
    expect(within(await group('Coming up')).getByText('Kiran Das')).toBeInTheDocument()
    expect(within(await group('Coming up')).queryByText('Meera Iyer')).not.toBeInTheDocument()
  })

  it('lets the hiring team ask for missing feedback, and says how to connect Gmail (INT-41)', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: { ...interviewer, roles: ['RECRUITER'], capabilities: ['VIEW_INTERVIEWS', 'MANAGE_JOBS'] } },
      { path: '/interviews/feedback-due', body: [] },
      { method: 'POST', path: '/interviews/i1/ask-feedback', status: 428, body: { error: 'Connect Google first' } },
      { path: '/interviews/recent', body: [
        { interview: { ...interview('i1', 'Asha Rao'), round: 'IN_PERSON' }, submitted: 0, panelSize: 1, onPanel: false, mineSubmitted: false, canSubmit: false },
        { interview: interview('i2', 'Ravi Kumar'), submitted: 2, panelSize: 2, onPanel: false, mineSubmitted: false, canSubmit: false },
      ] },
      { path: '/interviews', body: [] },
    ])
    page()
    const table = await group('Feedback missing')
    expect(within(table).getByText(/In person interview/)).toBeInTheDocument()
    expect(within(table).queryByRole('button', { name: 'Ask for feedback on Ravi Kumar' })).not.toBeInTheDocument()
    await userEvent.click(within(table).getByRole('button', { name: 'Ask for feedback on Asha Rao' }))
    expect(await within(table).findByRole('link', { name: 'Connect Google' })).toHaveAttribute('href', expect.stringContaining('/google/connect'))
  })
})
