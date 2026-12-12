import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

function renderAs(me: Me) {
  fakeFetch([
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: me },
    { path: '/onboarding/my-tasks', body: [] },
    { path: '/dashboard', body: {} },
  ])
  return render(
    <MemoryRouter initialEntries={['/onboarding/my-tasks']}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('AppShell (ADR-0033)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows hiring and onboarding sections to someone who works in both modules', async () => {
    renderAs({
      id: 'u1',
      email: 'recruiter@codewalnut.test',
      name: 'Dev Recruiter',
      roles: ['RECRUITER', 'ONBOARDING_COORDINATOR'],
      capabilities: ['VIEW_CANDIDATES', 'MANAGE_ONBOARDING', 'WORK_ONBOARDING_TASKS'],
      navigation: [
        { key: 'candidates', label: 'Candidates', path: '/candidates', module: 'HIRING' },
        { key: 'onboarding', label: 'Onboarding', path: '/onboarding', module: 'ONBOARDING' },
        { key: 'my-onboarding-tasks', label: 'My onboarding tasks', path: '/onboarding/my-tasks', module: 'ONBOARDING' },
      ],
    })
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    expect(within(nav).getByText('Hiring')).toHaveClass('nav-section')
    expect(within(nav).getByRole('link', { name: 'Candidates' })).toBeInTheDocument()
    expect(within(nav).getByRole('link', { name: 'My onboarding tasks' })).toBeInTheDocument()
    expect(nav.querySelectorAll('.nav-section')).toHaveLength(2)
  })

  it('shows no section headings when only one module is visible', async () => {
    renderAs({
      id: 'u2',
      email: 'it@codewalnut.test',
      name: 'Dev IT',
      roles: ['ONBOARDING_TASK_OWNER'],
      capabilities: ['WORK_ONBOARDING_TASKS'],
      navigation: [{ key: 'my-onboarding-tasks', label: 'My onboarding tasks', path: '/onboarding/my-tasks', module: 'ONBOARDING' }],
    })
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    expect(nav.querySelectorAll('.nav-section')).toHaveLength(0)
  })
})
