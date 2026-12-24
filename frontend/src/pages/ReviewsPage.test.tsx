import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

const reviewer: Me = {
  id: 'r1',
  email: 'reviewer@codewalnut.test',
  name: 'Dev Reviewer',
  roles: ['AI_INTERVIEW_REVIEWER'],
  capabilities: ['REVIEW_AI_INTERVIEWS'],
  navigation: [{ key: 'my-reviews', label: 'My reviews', path: '/reviews' }],
}
const pullRequest = {
  id: 't1', jobId: 'j1', jobTitle: 'React Developer', applicationId: 'a1', candidateName: 'Ravi Sample', template: 'REPAIR',
  templateTitle: 'Repair: fix an existing app', effortHours: 6, revision: 'main', status: 'SUBMITTED', statusLabel: 'Pull request handed in · to review',
  sentAt: '2026-12-20T10:00:00Z', dueAt: '2026-12-26T10:00:00Z', openedAt: null, submittedAt: '2026-12-22T10:00:00Z',
  prUrl: 'https://github.com/example/repo/pull/12', candidateNotes: null, reviewerName: 'Dev Reviewer', scores: {}, rubric: [], verdict: null,
  review: null, draft: null, reviewNotes: null, link: null, canReview: true,
}

describe('ReviewsPage (ASMT-54)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('opens on what is waiting and says how much, without a link to an opening the reviewer cannot open', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: reviewer },
      { path: '/ai-reviews', body: { interviews: [], toReview: 0 } },
      { path: '/take-homes', body: [pullRequest] },
    ])
    render(
      <MemoryRouter initialEntries={['/reviews']}>
        <AuthProvider>
          <App />
        </AuthProvider>
      </MemoryRouter>,
    )
    expect(await screen.findByRole('tab', { name: 'Coding pull requests (1 to review)' })).toHaveAttribute('aria-selected', 'true')
    expect(await screen.findByText('Ravi Sample')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'React Developer' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('tab', { name: 'AI interviews' }))
    expect(screen.getByRole('tab', { name: 'AI interviews' })).toHaveAttribute('aria-selected', 'true')
  })
})
