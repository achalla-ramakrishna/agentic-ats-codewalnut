import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { CandidatePack } from './CandidatePack'

const pack = {
  interviewId: 'i2',
  candidateName: 'Asha Rao',
  jobId: 'j1',
  jobTitle: 'Java Developer',
  round: 'HR',
  status: 'SCHEDULED',
  startAt: '2026-01-15T05:30:00Z',
  endAt: '2026-01-15T06:15:00Z',
  meetLink: 'https://meet.google.com/abc-defg-hij',
  missing: [],
  resume: { fileName: 'asha.pdf', fitPercent: 82, headline: 'Java developer, 6 years', currentRole: null, education: null, skills: ['Java', 'React'] },
  aiInterviews: [
    {
      inviteId: 'ai1',
      title: 'AI Coffee Chat',
      score: 78,
      summary: 'Clear on transactions.',
      strengths: ['REST design'],
      toCheck: ['Testing'],
      submittedAt: '2026-01-10T05:30:00Z',
      verdicts: [{ reviewer: 'Priya', decision: 'Select', feedback: 'Good depth' }],
      canOpen: true,
    },
  ],
  coding: {
    title: 'Coding assignment',
    status: 'Reviewed',
    prUrl: 'https://github.com/example/repo/pull/7',
    verdict: 'Hire',
    scores: [{ area: 'Tests: covers edge cases', score: 3 }],
    reviewNotes: 'Clean commits',
    reviewer: 'Dev Lead',
    candidateNotes: null,
    codeReview: {
      status: 'DONE', problem: null, score: 74, most: 100, summary: 'Strong search, thin tests.', scores: [], warnings: 0, finishedAt: null, note: null, outdated: false, version: 1,
    },
  },
  earlier: [
    {
      interviewId: 'i1',
      title: 'CodeWalnut interview',
      round: 'IN_PERSON',
      startAt: '2026-01-12T05:30:00Z',
      feedback: [{ author: 'Kiran', decision: 'Accepted', strengths: 'Designs well', concerns: null, questionsAsked: 'Queues', notes: null }],
      hidden: 0,
      recordingUrl: 'https://fathom.video/share/x',
      transcript: 'Asha: I split the service.',
    },
  ],
  recordingUrl: null,
  transcript: null,
  canEditRecording: true,
}

const show = () =>
  render(
    <MemoryRouter>
      <CandidatePack interviewId="i2" />
    </MemoryRouter>,
  )

describe('CandidatePack (INT-46, INT-48, INT-49)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows what every earlier round produced, with the links to open', async () => {
    fakeFetch([{ path: '/interviews/i2/pack', body: pack }])
    show()
    expect(await screen.findByRole('link', { name: 'Open the résumé' })).toHaveAttribute('href', '/api/v1/interviews/i2/pack/resume')
    const ai = screen.getByRole('region', { name: 'AI interview' })
    expect(within(ai).getByText('78/100')).toBeInTheDocument()
    expect(within(ai).getByText('Good depth')).toBeInTheDocument()
    expect(within(ai).getByRole('link', { name: 'Open AI review' })).toHaveAttribute('href', '/ai-reviews/ai1')
    const coding = screen.getByRole('region', { name: 'Coding assignment' })
    expect(within(coding).getByRole('link', { name: 'Open the pull request' })).toHaveAttribute('href', 'https://github.com/example/repo/pull/7')
    expect(within(coding).getByText('Clean commits')).toBeInTheDocument()
    // ASMT-58: the AI's score sheet, by the interview's own address.
    expect(coding).toHaveTextContent('74/100')
    expect(within(coding).getByRole('link', { name: "View the candidate's scorecard" })).toHaveAttribute('href', '/api/v1/interviews/i2/score-sheet.pdf')
    const earlier = screen.getByRole('region', { name: 'Earlier interviews' })
    expect(within(earlier).getByText('Accepted')).toBeInTheDocument()
    expect(within(earlier).getByRole('link', { name: 'Watch the recording' })).toHaveAttribute('href', 'https://fathom.video/share/x')
    expect(within(earlier).getByText('Asha: I split the service.')).toBeInTheDocument()
    expect(screen.queryByText('Not here yet:')).not.toBeInTheDocument()
  })

  it('says what is missing, and never links to something that is not a web page', async () => {
    fakeFetch([
      {
        path: '/interviews/i2/pack',
        body: {
          ...pack,
          missing: ['Résumé', 'AI interview'],
          resume: null,
          aiInterviews: [],
          coding: { ...pack.coding, prUrl: 'javascript:alert(1)' },
          earlier: [],
        },
      },
    ])
    show()
    expect(await screen.findByText('Not here yet:')).toBeInTheDocument()
    expect(screen.getByText('No résumé on file.')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Open the pull request' })).not.toBeInTheDocument()
  })

  it('says an emailed assignment was sent, though nothing came back (INT-46)', async () => {
    const coding = { ...pack.coding, status: 'Sent by email on 5 Jan, nothing handed in yet', prUrl: null, verdict: null, scores: [], codeReview: null }
    fakeFetch([{ path: '/interviews/i2/pack', body: { ...pack, missing: ['Coding pull request'], coding } }])
    show()
    const section = await screen.findByRole('region', { name: 'Coding assignment' })
    expect(section).toHaveTextContent('Sent by email on 5 Jan, nothing handed in yet')
    expect(section).not.toHaveTextContent('Not sent.')
    expect(within(section).queryByRole('link')).not.toBeInTheDocument()
  })

  it('saves the Fathom link and transcript for the next interviewer', async () => {
    const fetch = fakeFetch([
      { path: '/interviews/i2/pack', body: pack },
      { method: 'PUT', path: '/interviews/i2/recording', body: { ...pack, recordingUrl: 'https://fathom.video/share/y' } },
    ])
    show()
    await userEvent.type(await screen.findByLabelText('Recording link (Fathom or other)'), 'https://fathom.video/share/y')
    await userEvent.type(screen.getByLabelText('Transcript (optional, paste it)'), 'Hello')
    await userEvent.click(screen.getByRole('button', { name: 'Save recording' }))
    expect(await screen.findByText('Saved. The next interviewers will see it.')).toBeInTheDocument()
    const put = fetch.mock.calls.find(([, init]) => init?.method === 'PUT')
    expect(JSON.parse(String(put?.[1]?.body))).toEqual({ recordingUrl: 'https://fathom.video/share/y', transcript: 'Hello' })
  })
})
