import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

function renderAs(me: Me, path = '/onboarding/my-tasks') {
  fakeFetch([
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: me },
    { path: '/onboarding/my-tasks', body: [] },
    { path: '/dashboard', body: {} },
    { path: '/candidates', body: { rows: [], total: 0, page: 0, pages: 0 } },
  ])
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

const BOTH: Me = {
  id: 'u1',
  email: 'recruiter@codewalnut.test',
  name: 'Dev Recruiter',
  roles: ['RECRUITER', 'ONBOARDING_COORDINATOR', 'ADMIN'],
  capabilities: ['VIEW_CANDIDATES', 'MANAGE_ONBOARDING', 'WORK_ONBOARDING_TASKS'],
  navigation: [
    { key: 'candidates', label: 'Candidates', path: '/candidates', module: 'HIRING' },
    { key: 'onboarding', label: 'Onboarding', path: '/onboarding', module: 'ONBOARDING' },
    { key: 'my-onboarding-tasks', label: 'My onboarding tasks', path: '/onboarding/my-tasks', module: 'ONBOARDING' },
    { key: 'users', label: 'Users', path: '/users', module: 'ADMIN' },
  ],
}

describe('AppShell (ADR-0038)', () => {
  beforeEach(() => window.sessionStorage.clear())
  afterEach(() => vi.unstubAllGlobals())

  it('asks someone with both workspaces to choose one, with no sidebar', async () => {
    renderAs(BOTH, '/')
    expect(await screen.findByRole('heading', { name: 'Hi Dev, where do you want to work?' })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Main' })).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: /Onboarding Grove/ }))
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    expect(within(nav).getByRole('link', { name: 'Packets' })).toBeInTheDocument()
    expect(within(nav).getByRole('link', { name: 'My tasks' })).toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: 'Candidates' })).not.toBeInTheDocument()
    expect(within(nav).getByRole('link', { name: 'Users' })).toBeInTheDocument()
    expect(screen.getByText('Onboarding Grove', { selector: '.brand span' })).toBeInTheDocument()
    expect(window.sessionStorage.getItem('grove.workspace')).toBe('ONBOARDING')
  })

  it('switches to the other workspace without mixing them', async () => {
    renderAs(BOTH)
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    expect(within(nav).queryByRole('link', { name: 'Candidates' })).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Switch to ATS Grove' }))
    expect(await within(nav).findByRole('link', { name: 'Candidates' })).toBeInTheDocument()
    expect(within(nav).queryByRole('link', { name: 'Packets' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Switch to Onboarding Grove' })).toBeInTheDocument()
  })

  it('opens the right workspace straight from a link', async () => {
    renderAs(BOTH, '/candidates')
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    expect(within(nav).getByRole('link', { name: 'Candidates' })).toBeInTheDocument()
    expect(screen.getByText('ATS Grove', { selector: '.brand span' })).toBeInTheDocument()
  })

  it('shows no chooser and no switch to someone with one workspace', async () => {
    renderAs(
      {
        id: 'u2',
        email: 'it@codewalnut.test',
        name: 'Dev IT',
        roles: ['ONBOARDING_TASK_OWNER'],
        capabilities: ['WORK_ONBOARDING_TASKS'],
        navigation: [{ key: 'my-onboarding-tasks', label: 'My onboarding tasks', path: '/onboarding/my-tasks', module: 'ONBOARDING' }],
      },
      '/',
    )
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    expect(within(nav).getByRole('link', { name: 'My tasks' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Switch to/ })).not.toBeInTheDocument()
    expect(nav.querySelectorAll('.nav-section')).toHaveLength(0)
  })
})
