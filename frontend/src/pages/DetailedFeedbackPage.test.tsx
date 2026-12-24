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
  navigation: [{ key: 'interviews', label: 'My interviews', path: '/interviews' }],
}

const interview = {
  id: 'i1', applicationId: 'a1', jobId: 'j1', jobTitle: 'Java Developer', candidateId: 'p1', candidateName: 'Asha Rao',
  title: 'CodeWalnut interview', startAt: '2026-01-15T05:30:00Z', endAt: '2026-01-15T06:15:00Z', timeZone: 'Asia/Kolkata',
  interviewers: ['interviewer@codewalnut.test'], message: null, status: 'SCHEDULED', meetLink: null, calendarLink: null,
  organizerEmail: 'recruiter@codewalnut.test', cancelReason: null, createdAt: '2026-01-01T00:00:00Z', round: 'IN_PERSON',
}

const page = {
  interview, onPanel: true, canSubmit: true, mine: null, others: [], hiddenCount: 0, detailed: true,
  competencies: [
    { name: 'Kafka', guidance: 'A must-have for this opening.', need: 'MUST' },
    { name: 'Java', guidance: 'A must-have for this opening.', need: 'MUST' },
    { name: 'Public speaking', guidance: 'Nice to have for this opening.', need: 'NICE' },
    { name: 'Problem solving', guidance: 'Breaks the problem down.', need: 'GENERAL' },
  ],
  codingAreas: [{ name: 'Explains their own code', guidance: 'Can walk through it.', need: 'GENERAL' }],
  areasFrom: "From this opening's must-haves.", jobDescription: null,
}

const pack = {
  interviewId: 'i1', candidateName: 'Asha Rao', jobId: 'j1', jobTitle: 'Java Developer', round: 'IN_PERSON', status: 'SCHEDULED',
  startAt: interview.startAt, endAt: interview.endAt, meetLink: null, missing: [], resume: null, earlier: [], recordingUrl: null,
  transcript: null, canEditRecording: false,
  aiInterviews: [{ inviteId: 'v1', title: 'AI Interview', score: 78, summary: 'Clear on transactions.', strengths: [], toCheck: [], submittedAt: null, verdicts: [], canOpen: true }],
  coding: {
    title: 'Repair', status: 'Reviewed', prUrl: 'https://github.com/x/y/pull/7', verdict: 'Accepted', scores: [{ area: 'Tests: real ones', score: 4, comment: null }],
    reviewNotes: null, reviewer: 'Dev Reviewer', submittedAt: null, candidateNotes: null, reason: 'Real root causes', good: null, improve: null, ask: 'Why a new index?',
  },
}

function open(packBody: object = pack) {
  const fetch = fakeFetch([
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: interviewer },
    { path: '/interviews/i1/coding-room', body: { room: null, canManage: true, runnerAvailable: true, candidateHasEmail: false } },
    { path: '/interviews/i1/pack', body: packBody },
    { path: '/interviews/i1/feedback', body: page },
    { method: 'PUT', path: '/interviews/i1/feedback', body: page },
  ])
  render(
    <MemoryRouter initialEntries={['/interviews/i1/feedback']}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
  return fetch
}

describe('Detailed feedback (INT-50)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('goes through the JD, the coding assignment, the interview and the AI interview', async () => {
    const fetch = open()
    // The short form leaves nice-to-haves to the detailed one.
    expect(await screen.findByRole('group', { name: 'Kafka' })).toBeInTheDocument()
    expect(screen.queryByRole('group', { name: 'Public speaking' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Give detailed feedback' }))

    const jd = await screen.findByRole('region', { name: '1. What the JD asks for' })
    expect(within(jd).getAllByText('Must have')).toHaveLength(2)
    expect(within(jd).getByText('Nice to have')).toBeInTheDocument()
    await userEvent.click(within(jd).getByRole('button', { name: 'Kafka: 4 Strong' }))
    await userEvent.type(within(jd).getByRole('textbox', { name: 'Kafka note' }), 'Ran it in production')

    const coding = screen.getByRole('region', { name: '2. Coding Assignment' })
    expect(within(coding).getByText(/Dev Reviewer decided/)).toHaveTextContent('Accepted')
    expect(within(coding).getByText(/Why a new index/)).toBeInTheDocument()
    await userEvent.click(within(coding).getByRole('button', { name: 'Explains their own code: 3 Meets the bar' }))
    expect(within(screen.getByRole('region', { name: '3. In Person Interview' })).getByRole('group', { name: 'Problem solving' })).toBeInTheDocument()

    const ai = screen.getByRole('region', { name: '4. AI Interview' })
    await userEvent.click(within(ai).getByRole('button', { name: 'Partly' }))
    await userEvent.type(within(ai).getByRole('textbox', { name: 'What was different?' }), 'Stronger in person')

    const overall = screen.getByRole('region', { name: '5. Overall' })
    await userEvent.type(within(overall).getByRole('textbox', { name: 'For the HR round to check' }), 'Joining date')
    await userEvent.click(within(overall).getByRole('button', { name: 'Accepted' }))
    await userEvent.type(within(overall).getByRole('textbox', { name: 'Reason (required)' }), 'Knows Kafka well')

    // Every must-have needs a rating or "Not discussed".
    await userEvent.click(screen.getByRole('button', { name: 'Submit feedback' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Rate these must-haves or choose Not discussed: Java.')
    await userEvent.click(within(jd).getByRole('button', { name: 'Java: Not discussed' }))
    await userEvent.click(screen.getByRole('button', { name: 'Submit feedback' }))

    expect(await screen.findByText('Thanks, your feedback is saved.')).toBeInTheDocument()
    const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT' && JSON.parse(String(init.body)).draft === false)
    expect(JSON.parse(String(put?.[1]?.body))).toMatchObject({
      recommendation: 'YES',
      reason: 'Knows Kafka well',
      ratings: [
        { competency: 'Kafka', rating: 4, note: 'Ran it in production' },
        { competency: 'Java', rating: null, notDiscussed: true },
        { competency: 'Public speaking', rating: null },
        { competency: 'Problem solving', rating: null },
      ],
      detail: { coding: [{ competency: 'Explains their own code', rating: 3 }], aiMatch: 'PARTLY', aiDifference: 'Stronger in person', forHr: 'Joining date' },
    })
  }, 20000)

  it('leaves out the parts this candidate has nothing for', async () => {
    open({ ...pack, coding: null, aiInterviews: [] })
    await userEvent.click(await screen.findByRole('button', { name: 'Give detailed feedback' }))
    expect(await screen.findByRole('region', { name: '2. In Person Interview' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: '3. Overall' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: /Coding Assignment/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: /AI Interview/ })).not.toBeInTheDocument()
  })
})
