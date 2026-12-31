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
    { path: '/ask/status', body: { available: true, suggestions: [] } },
    { path: '/home/start-of-day', body: { closest: { total: 0, people: [] }, fresh: { total: 0, people: [] }, contacted: 0 } },
    { path: '/home/progress', body: { day: '2026-12-30', calls: 0, aiInterviews: 0, handedIn: 0, assignmentsSent: 0, rejected: 0,
      waiting: { total: 0, people: [] }, others: { total: 0, people: [] }, closest: { total: 0, people: [] } } },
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
    const mock = open({ ...interviewer, roles: ['HIRING_MANAGER'], capabilities: ['VIEW_DASHBOARD', 'VIEW_JOBS', 'VIEW_CANDIDATES'] }, [])
    expect(await screen.findByText('Nothing is waiting for you.')).toBeInTheDocument()
    const openings = await screen.findByRole('list', { name: 'Open openings' })
    expect(within(openings).getByRole('link', { name: 'React Developer' })).toHaveAttribute('href', '/jobs/j1')
    expect(openings).toHaveTextContent('12 candidates · 2 needed')
    // PIPE-59: only the hiring team starts the steps.
    expect(screen.queryByRole('heading', { name: /New people to call first/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Scout' })).not.toBeInTheDocument()
    expect(mock.mock.calls.some(([url]) => /\/home\/(start-of-day|progress)/.test(String(url)))).toBe(false)
  })

  it('starts the hiring team’s day with today’s interviews, the progress of the day (PIPE-65), then the new people to call (PIPE-59, PIPE-72)', async () => {
    const todo = [{ title: 'Asha Example', detail: 'Today, 3:00 PM', link: '/x', action: 'Open' }]
    open({ ...interviewer, roles: ['RECRUITER'], capabilities: ['VIEW_DASHBOARD', 'VIEW_JOBS', 'MANAGE_JOBS'] }, [
      { kind: 'REPLIES', title: 'Waiting for a reply', total: 1, more: '/messages', items: todo },
      { kind: 'INTERVIEWS', title: 'Interviews today and tomorrow', total: 1, more: '/interviews', items: todo },
    ])
    await screen.findByRole('list', { name: 'Waiting for a reply' })
    await screen.findByText('Nobody new with a good match.')
    await screen.findByText('Nobody is under way yet.')
    expect(screen.getAllByRole('heading', { level: 2 }).map((h) => h.textContent)).toEqual([
      'Interviews today and tomorrow', 'Progress of the day', 'New people to call first', 'Waiting for a reply', 'Open openings',
    ])
  })
})
