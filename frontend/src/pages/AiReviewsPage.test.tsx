import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { AiReviewPage, AiReviewsPage } from './AiReviewsPage'

const can = vi.hoisted(() => ({ review: true }))
vi.mock('../auth/AuthContext', () => ({ useCan: () => can.review }))

const row = (inviteId: string, candidateName: string, mine: string | null) => ({
  inviteId, candidateName, jobId: 'j1', jobTitle: 'Senior Java Developer', stage: 'SCREENING', submittedAt: '2026-11-13T10:00:00Z',
  aiScore: 72, evaluation: 'DONE', mine, verdicts: mine ? [{ reviewerName: 'Dev AI Reviewer', decision: mine }] : [],
})

const page = (verdicts: unknown[] = [], extra: object = {}) => ({
  inviteId: 'i1', candidateName: 'Meera Sample', jobId: 'j1', jobTitle: 'Senior Java Developer', stage: 'SCREENING',
  detail: {
    invite: { id: 'i1', submittedAt: '2026-11-13T10:00:00Z' },
    answers: [
      { position: 1, kind: 'VIDEO', prompt: 'Tell us about a service you own.', code: null, options: [], given: ['v1', 'I own payments.'],
        correct: [], acceptedAnswers: [], points: 0, earned: 0, figure: null, optionFigures: null, section: 'INTRO', codeResult: null,
        explanation: 'Clear ownership' },
    ],
    sections: [], activity: null, review: null,
  },
  verdicts,
  emailTo: 'Dev Admin (admin@codewalnut.test)',
  emailResult: null,
  job: { title: 'Senior Java Developer', description: 'We build payments.', mustHaves: ['Java 17 and Spring Boot', 'SQL'],
    niceToHaves: ['Kafka'], fromDescription: false },
  resume: { fileName: 'meera.pdf', headline: 'Java developer, 6 years', currentRole: 'Senior Engineer at Acme', education: 'B.Tech',
    skills: ['Java', 'Spring'], experience: [{ role: 'Senior Engineer', organisation: 'Acme', period: '2021–now', summary: 'Owns payments' }],
    projects: [{ name: 'Ledger', summary: 'Double-entry ledger in Spring Boot' }] },
  assignedTo: null,
  ...extra,
})

describe('AI interview reviews (AINT-21)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('lists the interviews waiting for my verdict first', async () => {
    fakeFetch([{ path: '/ai-reviews', body: { interviews: [row('i1', 'Meera Sample', null), row('i2', 'Arun Sample', 'SELECT')], toReview: 1 } }])
    render(<MemoryRouter><AiReviewsPage /></MemoryRouter>)
    const table = await screen.findByRole('table', { name: 'AI interviews to review' })
    expect(within(table).getByRole('link', { name: 'Meera Sample' })).toHaveAttribute('href', '/ai-reviews/i1')
    expect(within(table).queryByText('Arun Sample')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Reviewed by me (1)' }))
    expect(screen.getByText('Arun Sample')).toBeInTheDocument()
    expect(screen.getByText(/✅ Dev/)).toBeInTheDocument()
  })

  it('comes with the best match first and sorts by any heading (ASMT-60)', async () => {
    const person = (id: string, name: string, points: number, aiScore: number | null, closed: string | null = null) => ({
      ...row(id, name, null), aiScore, match: { points, jobFit: 80, projects: 67, aiInterview: aiScore, code: null, closed },
    })
    fakeFetch([{ path: '/ai-reviews', body: { interviews: [person('i1', 'Meera Sample', 78, 72), person('i2', 'Arun Sample', 60, 91), person('i3', 'Zoya Sample', 95, null, 'Rejected')], toReview: 3 } }])
    render(<MemoryRouter><AiReviewsPage /></MemoryRouter>)
    const names = () => screen.getAllByRole('link', { name: / Sample$/ }).map((a) => a.textContent)
    const table = await screen.findByRole('table', { name: 'AI interviews to review' })
    expect(names()).toEqual(['Meera Sample', 'Arun Sample', 'Zoya Sample'])
    expect(screen.getByRole('columnheader', { name: /Best match/ })).toHaveAttribute('aria-sort', 'descending')
    expect(within(table).getByText('Job fit 80 · Projects 67 · AI interview 72')).toBeInTheDocument()
    expect(within(table).getByText('Rejected')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: /AI score/ }))
    expect(names()).toEqual(['Arun Sample', 'Meera Sample', 'Zoya Sample'])
    await userEvent.click(screen.getByRole('button', { name: /AI score/ }))
    expect(names()).toEqual(['Zoya Sample', 'Meera Sample', 'Arun Sample'])
    await userEvent.click(screen.getByRole('button', { name: /Candidate/ }))
    expect(names()).toEqual(['Arun Sample', 'Meera Sample', 'Zoya Sample'])
    expect(screen.getByRole('columnheader', { name: /Candidate/ })).toHaveAttribute('aria-sort', 'ascending')
  })

  it('lets the hiring team open a shared interview and share it, without the verdict form (AINT-28)', async () => {
    can.review = false
    fakeFetch([{ path: '/ai-reviews/i1', body: page() }])
    render(
      <MemoryRouter initialEntries={['/ai-reviews/i1']}>
        <Routes>
          <Route path="/ai-reviews/:id" element={<AiReviewPage />} />
        </Routes>
      </MemoryRouter>,
    )
    expect(await screen.findByRole('heading', { name: 'Meera Sample' })).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: 'Your verdict' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: '← Back to the opening' })).toHaveAttribute('href', '/jobs/j1?tab=interview')
    await userEvent.click(screen.getByRole('button', { name: '🔗 Share' }))
    expect(screen.getByLabelText('Interview link')).toHaveValue(`${window.location.origin}/ai-reviews/i1`)
    expect(screen.getByRole('link', { name: '💬 WhatsApp' }).getAttribute('href')).toContain(encodeURIComponent('/ai-reviews/i1'))
    expect(screen.getByRole('link', { name: '✉️ Email' }).getAttribute('href')).toMatch(/^mailto:\?subject=AI%20interview%3A%20Meera%20Sample/)
    can.review = true
  })

  it('marks answers and saves a verdict; not selecting needs a reason', async () => {
    const fetchMock = fakeFetch([
      { path: '/ai-reviews/i1', method: 'PUT', body: page([{ reviewerName: 'Me', reviewerEmail: 'me@x', decision: 'HOLD',
        decisionLabel: 'Maybe — discuss', feedback: 'Thin on testing', marks: [], updatedAt: '2026-11-14T10:00:00Z', mine: true,
        notes: 'Check testing in the Google Meet' }], { emailResult: 'Emailed your review to admin@codewalnut.test.' }) },
      { path: '/ai-reviews/i1', body: page([{ reviewerName: 'Dhaval', reviewerEmail: 'd@x', decision: 'SELECT', decisionLabel: 'Select for next round',
        feedback: 'Strong design', marks: [], updatedAt: '2026-11-14T09:00:00Z', mine: false }]) },
    ])
    render(
      <MemoryRouter initialEntries={['/ai-reviews/i1']}>
        <Routes>
          <Route path="/ai-reviews/:id" element={<AiReviewPage />} />
        </Routes>
      </MemoryRouter>,
    )
    expect(await screen.findByRole('heading', { name: 'Meera Sample' })).toBeInTheDocument()
    expect(screen.getByText('Strong design')).toBeInTheDocument() // the other reviewer's verdict
    // AINT-39: the role's must-haves and the résumé beside the answers.
    const jd = screen.getByRole('region', { name: 'Job description' })
    expect(jd).toHaveTextContent('Java 17 and Spring Boot')
    expect(jd).toHaveTextContent('Kafka')
    const cv = screen.getByRole('region', { name: 'Résumé' })
    expect(cv).toHaveTextContent('Ledger — Double-entry ledger in Spring Boot')
    expect(screen.getByRole('link', { name: 'Open PDF' })).toHaveAttribute('href', '/api/v1/ai-reviews/i1/resume')
    expect(screen.getByText('Transcript: I own payments.')).toBeInTheDocument()
    await userEvent.click(within(screen.getByRole('group', { name: 'Your mark for question 1' })).getByRole('button', { name: '✓ Good' }))
    await userEvent.click(screen.getByRole('radio', { name: /Maybe — discuss/ }))
    const save = screen.getByRole('button', { name: 'Save verdict' })
    expect(save).toBeDisabled()
    expect(screen.getByText('(required — why?)')).toBeInTheDocument()
    await userEvent.type(screen.getByRole('textbox', { name: /Feedback/ }), 'Thin on testing')
    // AINT-37: notes for the team, and the internal email (ticked by default).
    await userEvent.type(screen.getByRole('textbox', { name: /Notes for the team/ }), 'Check testing in the Google Meet')
    expect(screen.getByRole('checkbox', { name: /Email this review to Dev Admin \(admin@codewalnut.test\)/ })).toBeChecked()
    await userEvent.click(save)
    expect(await screen.findByRole('status')).toHaveTextContent('Saved.')
    expect(screen.getByRole('status')).toHaveTextContent('Emailed your review to admin@codewalnut.test.')
    const put = fetchMock.mock.calls.find(([, init]) => init?.method === 'PUT')!
    expect(JSON.parse(put[1]!.body as string)).toEqual({
      decision: 'HOLD', feedback: 'Thin on testing', marks: [{ position: 1, mark: 'GOOD', note: null }],
      notes: 'Check testing in the Google Meet', emailTeam: true,
    })
  })
})
