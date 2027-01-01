import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { CodeReview, Scorecard, TakeHome } from '../api/takeHome'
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

  it('puts the best match first, whoever is out last, and can sort by code (ASMT-60)', async () => {
    const scored = (score: number): CodeReview => ({
      status: 'DONE', problem: null, score, most: 100, summary: null, scores: [], warnings: 0, finishedAt: '2026-12-16T11:00:00Z', note: null, outdated: false, version: 1,
    })
    const person = (id: string, candidateName: string, points: number, code: number, closed: string | null = null) =>
      row({ id, candidateName, codeReview: scored(code), match: { points, jobFit: 70, projects: null, aiInterview: null, code, closed } })
    fakeFetch([
      ...signedIn,
      { path: '/take-homes', body: [person('t1', 'Rejected Sample', 99, 99, 'Rejected'), person('t2', 'Coder Sample', 70, 94), person('t3', 'Fit Sample', 82, 80),
        row({ id: 't4', candidateName: 'Waiting Sample', status: 'SENT', submittedAt: null, prUrl: null, match: { points: 90, jobFit: 90, projects: null, aiInterview: null, code: null, closed: null } })] },
    ])
    render(
      <MemoryRouter>
        <AuthProvider>
          <TakeHomeList />
        </AuthProvider>
      </MemoryRouter>,
    )
    const names = () => screen.getAllByLabelText(/^Coding assignment for/).map((x) => x.getAttribute('aria-label')!.replace('Coding assignment for ', ''))
    await screen.findByLabelText('Coding assignment for Fit Sample')
    expect(names()).toEqual(['Fit Sample', 'Coder Sample', 'Waiting Sample', 'Rejected Sample'])
    expect(screen.getByLabelText('Coding assignment for Fit Sample')).toHaveTextContent('Best match 82 · Job fit 70 · Code 80')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Order' }), 'Best code first')
    expect(names()).toEqual(['Coder Sample', 'Fit Sample', 'Waiting Sample', 'Rejected Sample'])
  })

  describe('the AI code review (ASMT-58)', () => {
    const areas = [
      { label: 'Functional correctness', points: 25, most: 30, reason: 'The main path is right' },
      { label: 'Backend engineering', points: 16, most: 20, reason: 'Clear layers' },
    ]
    const done: CodeReview = {
      status: 'DONE', problem: null, score: 74, most: 100, summary: 'Strong search, thin tests.', scores: areas, warnings: 0, finishedAt: '2026-12-16T11:00:00Z', note: null, outdated: false, version: 1,
    }
    const list = () =>
      render(
        <MemoryRouter>
          <AuthProvider>
            <TakeHomeList />
          </AuthProvider>
        </MemoryRouter>,
      )

    it('shows the score with its sheet to preview or download', async () => {
      fakeFetch([...signedIn, { path: '/take-homes', body: [row({ codeReview: done })] }])
      list()
      const one = await screen.findByLabelText('Coding assignment for Ravi Sample')
      expect(one).toHaveTextContent('74/100')
      expect(one).toHaveTextContent('Strong search, thin tests.')
      expect(one).toHaveTextContent('Functional correctness 25/30')
      expect(screen.getByRole('link', { name: "View Ravi Sample's scorecard" })).toHaveAttribute('href', '/api/v1/take-homes/t1/score-sheet.pdf')
      expect(screen.getByRole('link', { name: "Download Ravi Sample's scorecard" })).toHaveAttribute('href', '/api/v1/take-homes/t1/score-sheet.pdf?download=true')
      // Deciding stays a person's.
      expect(screen.getByRole('button', { name: 'Accept or reject' })).toBeInTheDocument()
      // Only the hiring team starts it for everyone.
      expect(screen.queryByRole('button', { name: /everyone waiting/ })).not.toBeInTheDocument()
    })

    it('previews it in place, and never makes a partial score look full (ASMT-59)', async () => {
      const card: Scorecard = {
        takeHomeId: 't1', state: 'REVIEWED', problem: null, workLabel: 'Pull request', workUrl: 'https://github.com/ravi/repair/pull/1', pending: true,
        versions: [
          {
            id: 'v1', number: 1, finishedAt: '2026-12-16T11:00:00Z', score: 61, most: 85, outdated: false, evidence: 'The AI read the code, nobody ran it', standard: 'December 2026',
            workLabel: 'Pull request 1', workUrl: 'https://github.com/ravi/repair/pull/1', commit: '0123456789ab', commitUrl: 'https://github.com/ravi/repair/tree/0123456789ab',
            checked: true, corrected: 0, note: 'No frontend', summary: 'Strong search.', scores: [{ ...areas[0] }, { label: 'Frontend', points: 0, most: 0, reason: '' }],
            strengths: [{ title: 'Queries', text: 'The database pages.', severity: null }], gaps: [{ title: 'Tests', text: 'None for wrong input.', severity: 'HIGH' }],
            nextStep: 'Have them run the tests.', toCheck: [], testsRun: null,
          },
        ],
      }
      const fetchMock = fakeFetch([...signedIn, { path: '/take-homes/t1/scorecard', body: card }, { path: '/take-homes', body: [row({ codeReview: { ...done, score: 61, most: 85 } })] }])
      list()
      const one = await screen.findByLabelText('Coding assignment for Ravi Sample')
      expect(one).toHaveTextContent('61 of 85 points')
      expect(one).toHaveTextContent('No full score')
      expect(one).not.toHaveTextContent('61/100')
      expect(fetchMock.mock.calls.some(([u]) => String(u).endsWith('/scorecard'))).toBe(false)
      await userEvent.click(within(one).getByRole('button', { name: "Preview Ravi Sample's scorecard" }))
      expect(await within(one).findByText('Have them run the tests.', { exact: false })).toBeInTheDocument()
      expect(one).toHaveTextContent('High: Tests: None for wrong input.')
      expect(one).toHaveTextContent('Not asked')
      expect(one).toHaveTextContent("15 points weren't asked for or couldn't be judged")
    })

    it('starts one with what the candidate was asked for', async () => {
      const fetchMock = fakeFetch([
        ...signedIn,
        { path: '/take-homes/t1/code-review', method: 'POST', body: { ...done, status: 'RUNNING', score: null, summary: null, scores: [] } },
        { path: '/take-homes', body: [row()] },
      ])
      list()
      await userEvent.click(await screen.findByRole('button', { name: 'Review with AI: Ravi Sample' }))
      await userEvent.type(screen.getByRole('textbox', { name: /What were they asked to do/ }), 'Four hours, no sign-in')
      await userEvent.click(screen.getByRole('button', { name: 'Start the review' }))
      expect(await screen.findByText(/The AI is reading Ravi Sample's code/)).toBeInTheDocument()
      const call = fetchMock.mock.calls.find(([u]) => String(u).endsWith('/code-review'))
      expect(JSON.parse(String(call?.[1]?.body))).toEqual({ note: 'Four hours, no sign-in' })
    })

    it('says why there is no review, and warns when the sheet needs a look first or is of older work', async () => {
      fakeFetch([
        ...signedIn,
        {
          path: '/take-homes',
          body: [
            row({ codeReview: { ...done, status: 'BLOCKED', score: null, most: null, summary: null, scores: [], problem: 'The repository is private.' } }),
            row({ id: 't2', candidateName: 'Mira Sample', codeReview: { ...done, warnings: 1, outdated: true } }),
            row({ id: 't3', candidateName: 'Omar Sample', codeReview: { ...done, status: 'RUNNING', score: null, summary: null, scores: [] } }),
          ],
        },
      ])
      list()
      const first = await screen.findByLabelText('Coding assignment for Ravi Sample')
      expect(first).toHaveTextContent('No AI review: The repository is private.')
      expect(within(first).queryByRole('link', { name: /scorecard/ })).not.toBeInTheDocument()
      const second = screen.getByLabelText('Coding assignment for Mira Sample')
      expect(second).toHaveTextContent('1 thing to check, at the top of the scorecard')
      expect(second).toHaveTextContent('They sent another link since')
      const third = screen.getByLabelText('Coding assignment for Omar Sample')
      expect(third).toHaveTextContent('The AI is reading the code')
      expect(within(third).queryByRole('button', { name: /with AI/ })).not.toBeInTheDocument()
    })

    it('lets the hiring team have everyone who waits reviewed, after a look at the cost', async () => {
      const fetchMock = fakeFetch([
        { path: '/auth/session', body: { type: 'STAFF' } },
        { path: '/me', body: { id: 'r1', email: 'r@x', name: 'Rita', roles: ['RECRUITER'], capabilities: ['VIEW_JOBS', 'MANAGE_JOBS'], navigation: [] } },
        { path: '/take-homes/code-reviews', method: 'POST', body: { started: 1, waiting: 1 } },
        { path: '/take-homes', body: [row(), row({ id: 't2', candidateName: 'Mira Sample', codeReview: done })] },
      ])
      const confirm = vi.fn().mockReturnValueOnce(false).mockReturnValue(true)
      vi.stubGlobal('confirm', confirm)
      list()
      const all = await screen.findByRole('button', { name: 'Review everyone waiting with AI (1)' })
      const asked = () => fetchMock.mock.calls.filter(([u]) => String(u).endsWith('/code-reviews'))
      await userEvent.click(all)
      expect(confirm.mock.calls[0][0]).toContain('costs a few cents')
      expect(asked()).toHaveLength(0)
      await userEvent.click(all)
      expect(await screen.findByText(/reading 1 person's code/)).toBeInTheDocument()
      expect(asked()).toHaveLength(1)
    })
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
    await userEvent.click(screen.getByRole('button', { name: 'Accept or reject' }))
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
