import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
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
  ],
  rows: [
    { applicationId: 'a1', name: 'Meera Sample', stage: 'Selected for interview', fit: 82, chatScore: 78, chat: 'Taken', aiScore: 81, ai: 'Taken',
      verdict: 'Dhaval: Select', coding: 'Hire', interview: 'Times given', step: 'Personal interview · Times given', waitingOn: 'You (book it)',
      lastActivity: '2026-12-18T10:00:00Z' },
    { applicationId: 'a2', name: 'Ravi Sample', stage: 'Applied / Sourced', fit: 70, chatScore: null, chat: 'Sent', aiScore: null, ai: null,
      verdict: null, coding: null, interview: null, step: 'Coffee Chat · Sent', waitingOn: 'Candidate', lastActivity: '2026-12-17T10:00:00Z' },
  ],
}

describe('Opening dashboard (PIPE-49)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows the funnel, who is waiting on whom, and a candidate’s journey', async () => {
    fakeFetch([
      { path: '/jobs/j1/dashboard', body: data },
      { path: '/applications/a1/journey', body: { applicationId: 'a1', jobId: 'j1', name: 'Meera Sample', email: 'm@x', jobTitle: 'Java Developer',
        stage: 'Selected for interview', step: 'Personal interview · Times given', waitingOn: 'You (book it)',
        events: [{ at: '2026-12-10T10:00:00Z', icon: '☕', title: 'AI Coffee Chat sent', detail: null },
          { at: '2026-12-11T10:00:00Z', icon: '✅', title: 'AI Coffee Chat taken: AI score 78', detail: null }] } },
    ])
    render(<OpeningDashboard jobId="j1" />)
    expect(await screen.findByText('waiting on us')).toBeInTheDocument()
    expect(screen.getAllByText('50% of previous')).toHaveLength(2)
    expect(screen.getByText('You (book it)')).toBeInTheDocument()
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Show' }), 'candidate')
    expect(screen.queryByText('Meera Sample')).not.toBeInTheDocument()
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Show' }), 'all')
    await userEvent.click(screen.getByRole('button', { name: 'Meera Sample' }))
    expect(await screen.findByText('AI Coffee Chat taken: AI score 78')).toBeInTheDocument()
  })
})
