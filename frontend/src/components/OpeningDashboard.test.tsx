import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { OpeningDashboard as Data } from '../api/openingDashboard'
import { fakeFetch } from '../test/fakeFetch'
import { OpeningDashboard } from './OpeningDashboard'

const data: Data = {
  jobId: 'j1', title: 'Java Developer', seats: 3, total: 120, active: 80, rejected: 38, hired: 2, waitingOnCandidates: 30, waitingOnTeam: 7,
  autopilotOn: true,
  funnel: [
    { key: 'in', label: 'In the opening', count: 120 },
    { key: 'chat', label: 'AI Coffee Chat sent', count: 60 },
    { key: 'chatDone', label: 'Coffee Chat taken', count: 30 },
    { key: 'ai', label: 'AI interview sent', count: 45 },
  ],
  rows: [
    { applicationId: 'a1', name: 'Meera Sample', stage: 'Selected for interview', fit: 82, chatScore: 78, chat: 'Taken', aiScore: 81, ai: 'Taken',
      verdict: 'Dhaval: Select', coding: 'Hire', interview: 'Times given', hr: 'On 22 Dec', step: 'Personal interview · Times given', waitingOn: 'You (book it)',
      lastActivity: '2026-12-18T10:00:00Z' },
    { applicationId: 'a2', name: 'Ravi Sample', stage: 'Applied / Sourced', fit: 70, chatScore: null, chat: 'Sent', aiScore: null, ai: null,
      verdict: null, coding: null, interview: null, hr: null, step: 'Coffee Chat · Sent', waitingOn: 'Candidate', lastActivity: '2026-12-17T10:00:00Z' },
  ],
}

describe('Opening dashboard (PIPE-49)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows the funnel, who is waiting on whom, and links to each candidate’s page', async () => {
    fakeFetch([
      { path: '/jobs/j1/dashboard', body: data },
    ])
    render(
      <MemoryRouter>
        <OpeningDashboard jobId="j1" />
      </MemoryRouter>,
    )
    expect(await screen.findByText('waiting on us')).toBeInTheDocument()
    expect(screen.getAllByText('50% of previous')).toHaveLength(2)
    expect(screen.queryByText('150% of previous')).not.toBeInTheDocument() // steps can be skipped
    expect(screen.getByText('You (book it)')).toBeInTheDocument()
    expect(screen.getByRole('columnheader', { name: 'HR round' })).toBeInTheDocument()
    expect(screen.getByRole('cell', { name: 'On 22 Dec' })).toBeInTheDocument()
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Show' }), 'candidate')
    expect(screen.queryByText('Meera Sample')).not.toBeInTheDocument()
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Show' }), 'all')
    expect(screen.getByRole('link', { name: 'Meera Sample' })).toHaveAttribute('href', '/candidates/a1')
  })
})
