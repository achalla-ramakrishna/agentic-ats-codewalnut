import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { HandsOn } from '../api/handsOn'
import { HandsOnCandidatePage } from '../pages/HandsOnCandidatePage'
import { fakeFetch } from '../test/fakeFetch'
import { HandsOnPanel } from './HandsOnPanel'

const assignment = (over: Partial<HandsOn> = {}): HandsOn => ({
  id: 'h1', jobId: 'j1', jobTitle: 'Java Full Stack Developer', title: 'Meeting-room booking service',
  brief: 'Build the core of a booking service. You may use Claude or any AI tool.',
  requirements: ['No double booking'], openQuestions: ['Who may cancel?'], deliverables: ['A Git repository'], minutes: 90,
  rubric: ['Plans before coding', 'Tests'], walkthrough: ['Share screen'], status: 'DRAFT', statusLabel: 'Draft', draftedByAi: false,
  asked: [], reviews: [], sessions: [], canEdit: true, canRun: true, canReview: true, updatedAt: '2026-12-15T10:00:00Z', ...over,
})

describe('Hands-on assignment (ASMT-50)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('drafts from the JD, emails the interviewers to approve, and makes a candidate’s link', async () => {
    const asked = assignment({ status: 'IN_REVIEW', statusLabel: 'Waiting for the interviewers',
      asked: [{ name: 'Kaiser', email: 'kaiser@x' }, { name: 'Dhaval', email: 'dhaval@x' }] })
    const withSession = assignment({ sessions: [{ token: 't1', applicationId: 'a1', candidateName: 'Ravi', link: 'http://x/hands-on/do/t1',
      createdAt: '2026-12-15T10:00:00Z', openedAt: null, submittedAt: null, repoUrl: null, candidateNotes: null, scores: {},
      interviewerNotes: null, verdict: null, scoredBy: null, scoredAt: null }] })
    const fetchMock = fakeFetch([
      { path: '/jobs/j1/hands-on/draft', method: 'POST', body: assignment() },
      { path: '/jobs/j1/applications', body: [{ id: 'a1', name: 'Ravi', stage: 'SCREENING' }] },
      { path: '/jobs/j1/hands-on', status: 204, body: null },
      { path: '/hands-on/interviewers', body: [{ name: 'Kaiser', email: 'kaiser@x' }, { name: 'Dhaval', email: 'dhaval@x' }] },
      { path: '/hands-on/h1/ask', method: 'POST', body: { assignment: asked, message: 'Emailed Kaiser and Dhaval to approve it.' } },
      { path: '/hands-on/h1/sessions', method: 'POST', body: { assignment: withSession, message: 'Link ready for Ravi.' } },
    ])
    render(<HandsOnPanel jobId="j1" />)
    await userEvent.click(await screen.findByRole('button', { name: '✨ Draft from the job description' }))
    expect(await screen.findByText(/Meeting-room booking service/)).toBeInTheDocument()
    await userEvent.click(await screen.findByRole('checkbox', { name: 'Kaiser' }))
    await userEvent.click(screen.getByRole('checkbox', { name: 'Dhaval' }))
    await userEvent.click(screen.getByRole('button', { name: '✉️ Email them to approve (2)' }))
    expect(await screen.findByText('Emailed Kaiser and Dhaval to approve it.')).toBeInTheDocument()
    const ask = fetchMock.mock.calls.find(([u, i]) => String(u).endsWith('/hands-on/h1/ask') && i?.method === 'POST')
    expect(JSON.parse(String(ask?.[1]?.body))).toEqual({ emails: ['kaiser@x', 'dhaval@x'] })

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Candidate' }), 'a1')
    await userEvent.click(screen.getByRole('button', { name: '🔗 Create their link' }))
    expect(await screen.findByText('Link ready for Ravi.')).toBeInTheDocument()
    expect(screen.getByRole('generic', { name: 'Session for Ravi' })).toHaveTextContent('link not opened yet')
  })

  it('lets an interviewer approve or ask for changes (a comment is needed for changes)', async () => {
    fakeFetch([
      { path: '/jobs/j1/applications', body: [] },
      { path: '/hands-on/h1/review', method: 'POST', body: { assignment: assignment({ status: 'APPROVED', statusLabel: 'Approved by the interviewers' }), message: 'Thanks, you approved it.' } },
    ])
    render(<HandsOnPanel initial={assignment({ canEdit: false })} />)
    expect(screen.getByRole('button', { name: '✏️ Ask for changes' })).toBeDisabled()
    await userEvent.click(screen.getByRole('button', { name: '✅ Approve' }))
    expect(await screen.findByText('Thanks, you approved it.')).toBeInTheDocument()
    expect(screen.getByText('Approved by the interviewers')).toBeInTheDocument()
  })

  it('shows the candidate the brief without the rubric and takes their repo', async () => {
    const page = { firstName: 'Ravi', jobTitle: 'Java Developer', title: 'Booking', brief: 'Build the booking core.',
      requirements: ['No double booking'], openQuestions: [], deliverables: ['A Git repository'], minutes: 90, submitted: false,
      repoUrl: null, notes: null }
    const fetchMock = fakeFetch([
      { path: '/public/hands-on/t1/submit', method: 'POST', body: { ...page, submitted: true, repoUrl: 'https://github.com/r/b' } },
      { path: '/public/hands-on/t1', body: page },
    ])
    render(
      <MemoryRouter initialEntries={['/hands-on/do/t1']}>
        <Routes>
          <Route path="/hands-on/do/:token" element={<HandsOnCandidatePage />} />
        </Routes>
      </MemoryRouter>,
    )
    expect(await screen.findByText(/Hi Ravi! Keep sharing your screen/)).toBeInTheDocument()
    expect(screen.getByText('No double booking')).toBeInTheDocument()
    await userEvent.type(screen.getByRole('textbox', { name: /Link to your repository/ }), 'https://github.com/r/b')
    await userEvent.click(screen.getByRole('button', { name: 'Hand it in' }))
    expect(await screen.findByText(/Handed in/)).toBeInTheDocument()
    const post = fetchMock.mock.calls.find(([u, i]) => String(u).endsWith('/submit') && i?.method === 'POST')
    expect(JSON.parse(String(post?.[1]?.body))).toEqual({ repoUrl: 'https://github.com/r/b', notes: '' })
  })
})
