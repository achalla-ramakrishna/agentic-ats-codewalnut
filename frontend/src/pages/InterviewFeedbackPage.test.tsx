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
  capabilities: ['VIEW_DASHBOARD', 'VIEW_INTERVIEWS'],
  navigation: [{ key: 'interviews', label: 'Interviews', path: '/interviews' }],
}

const interview = {
  id: 'i1',
  applicationId: 'a1',
  jobId: 'j1',
  jobTitle: 'Java Intern',
  candidateId: 'p1',
  candidateName: 'Asha Rao',
  title: 'CodeWalnut interview',
  startAt: '2026-01-15T05:30:00Z',
  endAt: '2026-01-15T06:15:00Z',
  timeZone: 'Asia/Kolkata',
  interviewers: ['interviewer@codewalnut.test'],
  message: null,
  status: 'SCHEDULED',
  meetLink: 'https://meet.google.com/abc-defg-hij',
  calendarLink: null,
  organizerEmail: 'recruiter@codewalnut.test',
  cancelReason: null,
  createdAt: '2026-01-01T00:00:00Z',
}

const competencies = [
  { name: 'Problem solving', guidance: 'Breaks the problem down.' },
  { name: 'Communication', guidance: 'Explains clearly.' },
]

const theirs = {
  authorEmail: 'recruiter@codewalnut.test',
  authorName: 'Dev Recruiter',
  attendance: 'HELD',
  ratings: [{ competency: 'Communication', rating: 4, note: null }],
  averageRating: 4,
  strengths: 'Clear explanations',
  concerns: null,
  questionsAsked: null,
  recommendation: 'STRONG_YES',
  notes: null,
  submittedAt: '2026-01-15T07:00:00Z',
  updatedAt: '2026-01-15T07:00:00Z',
}

const noRoom = { room: null, canManage: true, runnerAvailable: true, candidateHasEmail: false }

const before = {
  interview,
  onPanel: true,
  canSubmit: true,
  mine: null,
  others: [],
  hiddenCount: 1,
  competencies,
  areasFrom: "From this opening's job description.",
  jobDescription: 'Must have:\n- Java and SQL',
}

const pack = {
  interviewId: 'i1',
  candidateName: 'Asha Rao',
  jobId: 'j1',
  jobTitle: 'Java Intern',
  round: 'IN_PERSON',
  status: 'SCHEDULED',
  startAt: interview.startAt,
  endAt: interview.endAt,
  meetLink: interview.meetLink,
  missing: ['Coding pull request'],
  resume: { fileName: 'asha.pdf', fitPercent: 82, headline: 'Java developer', currentRole: null, education: null, skills: ['Java'] },
  aiInterviews: [],
  coding: null,
  earlier: [],
  recordingUrl: null,
  transcript: null,
  canEditRecording: false,
}

function renderPage() {
  return render(
    <MemoryRouter initialEntries={['/interviews/i1/feedback']}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('InterviewFeedbackPage (INT-24…INT-26, INT-44…INT-46)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('has the Meet link, the JD and the candidate details on the same screen as the form', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: interviewer },
      { path: '/interviews/i1/coding-room', body: noRoom },
      { path: '/interviews/i1/pack', body: pack },
      { path: '/interviews/i1/feedback', body: before },
    ])
    renderPage()

    expect(await screen.findByRole('link', { name: /Join Google Meet/ })).toHaveAttribute('href', interview.meetLink)
    const details = await screen.findByRole('region', { name: 'Candidate details' })
    expect(await within(details).findByText('82% fit to the JD')).toBeInTheDocument()
    expect(within(details).getByText(/Coding pull request/)).toBeInTheDocument()
    expect(screen.getByText("From this opening's job description.")).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Open JD' }))
    expect(within(screen.getByRole('region', { name: 'Job description' })).getByText('Java and SQL')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Close JD' }))
    expect(screen.queryByRole('region', { name: 'Job description' })).not.toBeInTheDocument()
  })

  it('says so when the opening has no JD, and takes a strong rejection', async () => {
    const fetch = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: interviewer },
      { path: '/interviews/i1/coding-room', body: noRoom },
      { path: '/interviews/i1/pack', body: pack },
      { path: '/interviews/i1/feedback', body: { ...before, jobDescription: null } },
      { method: 'PUT', path: '/interviews/i1/feedback', body: before },
    ])
    renderPage()

    await userEvent.click(await screen.findByRole('button', { name: 'Open JD' }))
    expect(screen.getByText(/no job description yet/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Communication: 1 Weak' }))
    await userEvent.click(screen.getByRole('button', { name: 'Rejected' }))
    await userEvent.click(screen.getByRole('checkbox', { name: 'I feel strongly about this' }))
    // INT-50: the decision needs its reason, on the short form too.
    await userEvent.click(screen.getByRole('button', { name: 'Submit feedback' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Write the reason for your decision.')
    await userEvent.type(screen.getByRole('textbox', { name: 'Reason (required)' }), 'Could not explain the code')
    await userEvent.click(screen.getByRole('button', { name: 'Submit feedback' }))
    await screen.findByText('Thanks, your feedback is saved.')
    const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT' && JSON.parse(String(init.body)).draft === false)
    expect(JSON.parse(String(put?.[1]?.body))).toMatchObject({ recommendation: 'STRONG_NO', reason: 'Could not explain the code' })
  })

  it('hides the panel until you submit, then sends ratings and a recommendation', async () => {
    const mine = { ...theirs, authorEmail: interviewer.email, authorName: interviewer.name, recommendation: 'YES', averageRating: 3, strengths: 'Good with hash maps' }
    const fetch = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: interviewer },
      { path: '/interviews/i1/coding-room', body: noRoom },
      { path: '/interviews/i1/pack', body: pack },
      { path: '/interviews/i1/feedback', body: before },
      { method: 'PUT', path: '/interviews/i1/feedback', body: { ...before, mine, others: [theirs], hiddenCount: 0 } },
    ])
    renderPage()

    expect(await screen.findByRole('heading', { name: 'Interview: Asha Rao' })).toBeInTheDocument()
    expect(screen.getByText(/1 other person has given feedback/)).toBeInTheDocument()
    expect(screen.queryByText('Clear explanations')).not.toBeInTheDocument()

    // A decision is required when the interview happened.
    await userEvent.click(screen.getByRole('button', { name: 'Problem solving: 3 Meets the bar' }))
    await userEvent.click(screen.getByRole('button', { name: 'Submit feedback' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Choose Accepted or Rejected.')

    await userEvent.type(screen.getByLabelText('Problem solving note'), 'Found the O(n) approach')
    await userEvent.type(screen.getByLabelText('Strengths'), 'Good with hash maps')
    await userEvent.click(screen.getByRole('button', { name: 'Accepted' }))
    await userEvent.type(screen.getByRole('textbox', { name: 'Reason (required)' }), 'Solid basics')
    await userEvent.click(screen.getByRole('button', { name: 'Submit feedback' }))

    expect(await screen.findByText('Thanks, your feedback is saved.')).toBeInTheDocument()
    expect(screen.getByText('Clear explanations')).toBeInTheDocument()
    const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT' && JSON.parse(String(init.body)).draft === false)
    const body = JSON.parse(String(put?.[1]?.body)) as Record<string, unknown>
    expect(body).toMatchObject({
      attendance: 'HELD',
      recommendation: 'YES',
      strengths: 'Good with hash maps',
      ratings: [
        { competency: 'Problem solving', rating: 3, note: 'Found the O(n) approach' },
        { competency: 'Communication', rating: null, note: null },
      ],
    })
  }, 15000)

  it('asks HR for what the offer needs in the HR round, and has no detailed form there (INT-51)', async () => {
    const fetch = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: interviewer },
      { path: '/interviews/i1/coding-room', body: noRoom },
      { path: '/interviews/i1/pack', body: pack },
      { path: '/interviews/i1/feedback', body: { ...before, interview: { ...interview, round: 'HR' }, detailed: false } },
      { method: 'PUT', path: '/interviews/i1/feedback', body: before },
    ])
    renderPage()
    await userEvent.type(await screen.findByLabelText('Expected pay a year'), '12 lakh')
    await userEvent.type(screen.getByLabelText('Notice period'), '30 days')
    expect(screen.queryByRole('button', { name: 'Give detailed feedback' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Save draft' }))
    await screen.findByText(/Draft saved at/)
    const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT')
    expect(JSON.parse(String(put?.[1]?.body))).toMatchObject({ hr: { expectedPay: '12 lakh', noticePeriod: '30 days', canJoinOn: null } })
  })

  it('a no-show needs only a note', async () => {
    const fetch = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: interviewer },
      { path: '/interviews/i1/coding-room', body: noRoom },
      { path: '/interviews/i1/pack', body: pack },
      { path: '/interviews/i1/feedback', body: before },
      { method: 'PUT', path: '/interviews/i1/feedback', body: before },
    ])
    renderPage()

    await userEvent.click(await screen.findByRole('button', { name: "The candidate didn't join" }))
    expect(screen.queryByRole('group', { name: 'Problem solving' })).not.toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('What happened'), 'Waited 15 minutes')
    const form = screen.getByRole('form', { name: 'Interview feedback' })
    await userEvent.click(within(form).getByRole('button', { name: 'Submit feedback' }))

    await screen.findByText('Thanks, your feedback is saved.')
    const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT' && JSON.parse(String(init.body)).draft === false)
    expect(JSON.parse(String(put?.[1]?.body))).toMatchObject({
      attendance: 'CANDIDATE_NO_SHOW',
      ratings: [],
      recommendation: null,
      notes: 'Waited 15 minutes',
    })
  })

  it('saves a private draft during the interview without a recommendation (INT-35)', async () => {
    const draftMine = { ...theirs, authorEmail: interviewer.email, recommendation: null, draft: true, updatedAt: '2026-01-15T05:40:00Z' }
    const fetch = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: interviewer },
      { path: '/interviews/i1/coding-room', body: noRoom },
      { path: '/interviews/i1/pack', body: pack },
      { path: '/interviews/i1/feedback', body: before },
      { method: 'PUT', path: '/interviews/i1/feedback', body: { ...before, mine: draftMine } },
    ])
    renderPage()

    await userEvent.click(await screen.findByRole('button', { name: 'Communication: 4 Strong' }))
    expect(screen.getByText(/save automatically as a private draft/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Save draft' }))

    expect(await screen.findByText(/Draft saved at .* only you can see it/)).toBeInTheDocument()
    const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT')
    expect(JSON.parse(String(put?.[1]?.body))).toMatchObject({
      draft: true,
      recommendation: null,
      ratings: [
        { competency: 'Problem solving', rating: null },
        { competency: 'Communication', rating: 4 },
      ],
    })
    // Still editable, and nothing was shared.
    expect(screen.getByRole('button', { name: 'Submit feedback' })).toBeInTheDocument()
    expect(screen.queryByText('Thanks, your feedback is saved.')).not.toBeInTheDocument()
  })
})
