import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

const interviewer: Me = {
  id: 'u1', email: 'interviewer@codewalnut.test', name: 'Dev Interviewer', roles: ['INTERVIEWER'], capabilities: ['VIEW_DASHBOARD', 'VIEW_INTERVIEWS'],
  navigation: [{ key: 'dashboard', label: 'Home', path: '/' }, { key: 'interviews', label: 'My interviews', path: '/interviews' }],
}

function open(me: Me, groups: unknown[]) {
  const mock = fakeFetch([
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: me },
    { path: '/home', body: { groups } },
    { path: '/dashboard', body: { recentActivity: [], openJobs: [{ id: 'j1', title: 'React Developer', client: null, hiringTypeLabel: 'Internal', status: 'OPEN',
      openings: 2, total: 12, stageCounts: {} }] } },
  ])
  render(
    <MemoryRouter>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
  return mock
}

describe('Home (PIPE-56)', () => {
  beforeEach(() => window.localStorage.clear())
  afterEach(() => vi.unstubAllGlobals())

  it('shows an interviewer only what waits for them', async () => {
    const mock = open(interviewer, [
      { kind: 'FEEDBACK', title: 'Your feedback is due', total: 7, more: '/interviews',
        items: [{ title: 'Asha Example', detail: 'In person interview · React Developer', link: '/interviews/i1/feedback', action: 'Give feedback' }] },
    ])
    const list = await screen.findByRole('list', { name: 'Your feedback is due' })
    expect(within(list).getByRole('link', { name: 'Give feedback: Asha Example' })).toHaveAttribute('href', '/interviews/i1/feedback')
    expect(screen.getByRole('link', { name: 'See all 7' })).toHaveAttribute('href', '/interviews')
    expect(screen.queryByRole('list', { name: 'Open openings' })).not.toBeInTheDocument()
    expect(mock.mock.calls.some(([url]) => String(url).endsWith('/dashboard'))).toBe(false)
  })

  it('says when nothing waits, and lists the open openings for those who hire', async () => {
    open({ ...interviewer, roles: ['RECRUITER'], capabilities: ['VIEW_DASHBOARD', 'VIEW_JOBS', 'MANAGE_JOBS'] }, [])
    expect(await screen.findByText('Nothing is waiting for you.')).toBeInTheDocument()
    const openings = await screen.findByRole('list', { name: 'Open openings' })
    expect(within(openings).getByRole('link', { name: 'React Developer' })).toHaveAttribute('href', '/jobs/j1')
    expect(openings).toHaveTextContent('12 candidates · 2 needed')
  })
})
