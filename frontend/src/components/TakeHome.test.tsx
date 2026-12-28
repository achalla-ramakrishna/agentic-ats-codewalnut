import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { TakeHome } from '../api/takeHome'
import { AuthProvider } from '../auth/AuthContext'
import { TakeHomeCandidatePage } from '../pages/TakeHomeCandidatePage'
import { fakeFetch } from '../test/fakeFetch'
import { SendTakeHome } from './SendTakeHome'
import { TakeHomeList } from './TakeHomeList'

const templates = [
  { key: 'GREENFIELD', title: 'Greenfield: build from a spec', repoUrl: 'https://github.com/CW-Codewalnut/codewalnut-catalog-greenfield', summary: 'Build it.', rubric: ['A'], stack: 'Java', timebox: '4–8 hours', handIn: ['PR'], defaultHours: 6 },
  { key: 'REPAIR', title: 'Repair: fix an existing app', repoUrl: 'https://github.com/CW-Codewalnut/codewalnut-catalog-repair', summary: 'Fix it.', rubric: ['B'], stack: 'Java', timebox: '4–8 hours', handIn: ['PR'], defaultHours: 6 },
]

const row = (over: Partial<TakeHome> = {}): TakeHome => ({
  id: 't1', applicationId: 'a1', jobId: 'j1', jobTitle: 'Senior Java', candidateName: 'Ravi Sample', template: 'REPAIR',
  templateTitle: 'Repair: fix an existing app', repoUrl: templates[1].repoUrl, revision: 'v1.0', effortHours: 4, dueAt: '2026-12-20T18:29:00Z',
  reviewerName: 'Dhaval', reviewerEmail: 'dhaval@x', status: 'SUBMITTED', statusLabel: 'Pull request handed in · to review',
  sentAt: '2026-12-15T10:00:00Z', openedAt: '2026-12-15T11:00:00Z', submittedAt: '2026-12-16T10:00:00Z',
  prUrl: 'https://github.com/ravi/repair/pull/1', candidateNotes: null, rubric: ['Diagnosis: real root causes', 'Regression tests'],
  scores: {}, reviewNotes: null, verdict: null, reviewedBy: null, reviewedAt: null, link: 'http://x/assignment/tok', canReview: true, ...over,
})

const signedIn = [
  { path: '/auth/session', body: { type: 'STAFF' } },
  { path: '/me', body: { id: 'r1', email: 'dhaval@x', name: 'Dhaval', roles: ['AI_INTERVIEW_REVIEWER'], capabilities: ['REVIEW_AI_INTERVIEWS'], navigation: [] } },
]

describe('Take-home coding assignments (ASMT-52)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('sends the Repair assignment with an effort cap, a deadline and a reviewer', async () => {
    const fetchMock = fakeFetch([
      { path: '/take-homes/templates', body: templates },
      { path: '/take-homes/reviewers', body: [{ name: 'Dhaval', email: 'dhaval@x' }] },
      { path: '/take-homes', method: 'POST', body: { sent: 2, skipped: [], message: 'Sent to 2 candidates.' } },
    ])
    const onDone = vi.fn()
    render(<SendTakeHome applicationIds={['a1', 'a2']} onDone={onDone} />)
    await screen.findByText('Repair: fix an existing app')
    await userEvent.clear(screen.getByRole('textbox', { name: 'Start from' }))
    await userEvent.type(screen.getByRole('textbox', { name: 'Start from' }), 'v1.0')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Reviewer' }), 'dhaval@x')
    await userEvent.type(screen.getByRole('textbox', { name: "Reviewer's GitHub usernames" }), 'dhaval-cw')
    await userEvent.click(screen.getByRole('button', { name: '💻 Send to 2 candidates' }))
    expect(onDone).toHaveBeenCalledWith('Sent to 2 candidates.')
    const call = fetchMock.mock.calls.find(([u, i]) => String(u).endsWith('/take-homes') && i?.method === 'POST')
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({
      applicationIds: ['a1', 'a2'], template: 'REPAIR', revision: 'v1.0', effortHours: 6, dueDays: 5,
      reviewerEmail: 'dhaval@x', reviewerGithub: 'dhaval-cw', email: true,
    })
  })

  // ASMT-56
  it('shows a repository that came by email, with no link to copy', async () => {
    fakeFetch([...signedIn, { path: '/take-homes', body: [row({ outside: true, link: null, prUrl: 'https://github.com/ravi/repair', statusLabel: 'Repository handed in · to review' })] }])
    render(
      <MemoryRouter>
        <AuthProvider>
          <TakeHomeList jobId="j1" />
        </AuthProvider>
      </MemoryRouter>,
    )
    const one = await screen.findByLabelText('Coding assignment for Ravi Sample')
    expect(one).toHaveTextContent(/Sent by email/)
    expect(one).toHaveTextContent(/Repository: ravi\/repair/)
    expect(one).not.toHaveTextContent(/Up to|due/)
    expect(screen.queryByRole('button', { name: /Copy candidate's link/ })).not.toBeInTheDocument()
  })

  it('lets the reviewer score the pull request', async () => {
    const fetchMock = fakeFetch([
      ...signedIn,
      { path: '/take-homes/t1/review', method: 'POST', body: row({ status: 'REVIEWED' }) },
      { path: '/take-homes/t1/job', body: { title: 'Senior Java', description: 'Must have:\n- Kafka at scale' } },
      { path: '/take-homes', body: [row()] },
    ])
    render(
      <MemoryRouter>
        <AuthProvider>
          <TakeHomeList />
        </AuthProvider>
      </MemoryRouter>,
    )
    expect(await screen.findByText('ravi/repair/pull/1')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Review' }))
    // ASMT-55: the JD and the pull request are beside the form.
    await userEvent.click(screen.getByRole('button', { name: 'Open JD' }))
    expect(await screen.findByText('Kafka at scale')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Open pull request' })).toHaveAttribute('href', 'https://github.com/ravi/repair/pull/1')

    await userEvent.click(screen.getByRole('button', { name: 'Diagnosis: 4' }))
    await userEvent.type(screen.getByRole('textbox', { name: 'Comment on Diagnosis' }), 'Read the logs')
    await userEvent.type(screen.getByRole('textbox', { name: 'What the interviewer should ask about' }), 'The new index')
    // The decision and its reason are both needed.
    await userEvent.click(screen.getByRole('button', { name: 'Save review' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Choose Rejected, Maybe or Accepted.')
    await userEvent.click(screen.getByRole('button', { name: 'Accepted' }))
    await userEvent.click(screen.getByRole('button', { name: 'Save review' }))
    expect(screen.getByRole('alert')).toHaveTextContent('Write the reason')
    await userEvent.type(screen.getByRole('textbox', { name: /Reason/ }), 'Real root causes')
    await userEvent.click(screen.getByRole('button', { name: 'Save review' }))
    expect(await screen.findByText(/Saved your review of Ravi Sample/)).toBeInTheDocument()
    const call = fetchMock.mock.calls.find(([u]) => String(u).endsWith('/take-homes/t1/review'))
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({
      scores: { 'Diagnosis: real root causes': 4 }, comments: { 'Diagnosis: real root causes': 'Read the logs' }, good: '', improve: '',
      ask: 'The new index', reason: 'Real root causes', verdict: 'HIRE', draft: false,
    })
  })

  it('keeps an unfinished review for its reviewer (ASMT-55)', async () => {
    const fetchMock = fakeFetch([
      ...signedIn,
      { path: '/take-homes/t1/review', method: 'POST', body: row() },
      { path: '/take-homes', body: [row({ draft: { good: 'Found the leak', scores: { 'Regression tests': 2 }, verdict: null } })] },
    ])
    render(
      <MemoryRouter>
        <AuthProvider>
          <TakeHomeList />
        </AuthProvider>
      </MemoryRouter>,
    )
    await userEvent.click(await screen.findByRole('button', { name: 'Continue review' }))
    expect(screen.getByRole('textbox', { name: 'What was good' })).toHaveValue('Found the leak')
    expect(screen.getByRole('button', { name: 'Regression tests: 2' })).toHaveAttribute('aria-pressed', 'true')
    await userEvent.click(screen.getByRole('button', { name: 'Save draft' }))
    expect(await screen.findByText(/Draft saved. Only you can see it/)).toBeInTheDocument()
    const call = fetchMock.mock.calls.find(([, i]) => i?.method === 'POST')
    expect(JSON.parse(String(call?.[1]?.body))).toMatchObject({ draft: true, good: 'Found the leak', verdict: null })
  })

  it('shows the candidate the steps and takes their pull-request link', async () => {
    const page = { firstName: 'Ravi', jobTitle: 'Senior Java', title: 'Repair: fix an existing app', brief: 'Ten seeded issues.',
      repoUrl: templates[1].repoUrl, revision: 'v1.0', effortHours: 4, dueAt: '2026-12-20T18:29:00Z', reviewerGithub: 'dhaval-cw',
      status: 'OPENED', prUrl: null, notes: null, late: false }
    const fetchMock = fakeFetch([
      { path: '/public/assignment/tok', method: 'POST', body: { ...page, status: 'SUBMITTED', prUrl: 'https://github.com/ravi/repair/pull/1' } },
      { path: '/public/assignment/tok', body: page },
    ])
    render(
      <MemoryRouter initialEntries={['/assignment/tok']}>
        <Routes>
          <Route path="/assignment/:token" element={<TakeHomeCandidatePage />} />
        </Routes>
      </MemoryRouter>,
    )
    expect(await screen.findByText(/no more than 4 hours/)).toBeInTheDocument()
    expect(screen.getByText('dhaval-cw')).toBeInTheDocument()
    await userEvent.type(screen.getByRole('textbox', { name: 'Your pull request link' }), 'https://github.com/ravi/repair/pull/1')
    await userEvent.click(screen.getByRole('button', { name: 'Hand in' }))
    expect(await screen.findByText(/You can update it until it's reviewed/)).toBeInTheDocument()
    const call = fetchMock.mock.calls.find(([, i]) => i?.method === 'POST')
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({ prUrl: 'https://github.com/ravi/repair/pull/1', notes: '' })
  })
})
