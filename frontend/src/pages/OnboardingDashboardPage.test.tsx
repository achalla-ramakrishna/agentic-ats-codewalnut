import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

const hr: Me = {
  id: 'hr',
  email: 'hr@codewalnut.test',
  name: 'Dev HR',
  roles: ['ONBOARDING_COORDINATOR'],
  capabilities: ['MANAGE_ONBOARDING', 'WORK_ONBOARDING_TASKS'],
  navigation: [{ key: 'onboarding-dashboard', label: 'Onboarding dashboard', path: '/onboarding/dashboard', module: 'ONBOARDING' }],
}

const asha = {
  packetId: 'p1', newHireName: 'Asha Test', jobTitle: 'Java Developer', clientName: 'Sabre', joiningDate: '2027-01-05',
  daysToJoin: 3, percentComplete: 25, openTasks: 3, overdueTasks: 1, behind: true, reason: '1 task is overdue; joins in 3 days at 25%',
}

const dashboard = {
  overall: { activePackets: 2, tasks: 8, finishedTasks: 1, percentComplete: 12, overdueTasks: 1, unassignedTasks: 7, completedLast30Days: 0 },
  joiningSoon: [asha],
  atRisk: [asha],
  timeToOnboard: { completedPackets: 0, medianDays: null, fastestDays: null, slowestDays: null },
  byCategory: [{ category: 'PAYROLL', label: 'Payroll', openTasks: 2, overdueTasks: 1, averageDaysToFinish: null }],
  byOwner: [],
  byClient: [{ clientName: 'Sabre', activePackets: 1, percentComplete: 25, overdueTasks: 1 }],
}

describe('OnboardingDashboardPage (ONB-15)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows completion, who is at risk and why, and links to the packet', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: hr },
      { path: '/onboarding/dashboard', body: dashboard },
    ])
    render(
      <MemoryRouter initialEntries={['/onboarding/dashboard']}>
        <AuthProvider>
          <App />
        </AuthProvider>
      </MemoryRouter>,
    )
    expect(await screen.findByText('12%')).toBeInTheDocument()
    expect(screen.getByText('1 of 8 tasks across 2 active packets')).toBeInTheDocument()
    const risk = screen.getByRole('heading', { name: 'At risk' }).closest('.card') as HTMLElement
    expect(within(risk).getByText('1 task is overdue; joins in 3 days at 25%')).toBeInTheDocument()
    expect(within(risk).getByRole('link', { name: 'Asha Test' })).toHaveAttribute('href', '/onboarding/packets/p1')
    expect(screen.getByText('No packet completed in the last 90 days')).toBeInTheDocument()
  })
})
