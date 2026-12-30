import { render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

function renderAs(me: Me, path: string) {
  fakeFetch([
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: me },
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

/** Someone who also had onboarding work here keeps the hiring screens, and only those. */
const recruiter: Me = {
  id: 'u1',
  email: 'recruiter@codewalnut.test',
  name: 'Dev Recruiter',
  roles: ['RECRUITER', 'ONBOARDING_COORDINATOR', 'ADMIN'],
  capabilities: ['VIEW_CANDIDATES'],
  navigation: [
    { key: 'candidates', label: 'Candidates', path: '/candidates', module: 'HIRING' },
    { key: 'users', label: 'Users', path: '/admin/users', module: 'ADMIN' },
  ],
}

describe('AppShell (ADR-0059)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('opens the first screen straight away, with nothing to choose', async () => {
    renderAs(recruiter, '/')
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    await waitFor(() => expect(within(nav).getByRole('link', { name: 'Candidates' })).toHaveAttribute('aria-current', 'page'))
    expect(within(nav).getByRole('link', { name: 'Users' })).toBeInTheDocument()
    expect(screen.getByText('ATS Grove', { selector: '.brand span' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Switch to/ })).not.toBeInTheDocument()
    expect(screen.queryByText(/Onboarding Grove/)).not.toBeInTheDocument()
  })

  it('heads the admin screens only when there are several', async () => {
    renderAs(recruiter, '/candidates')
    const nav = await screen.findByRole('navigation', { name: 'Main' })
    expect(nav.querySelectorAll('.nav-section')).toHaveLength(0)
  })
})
