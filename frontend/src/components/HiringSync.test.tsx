import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { SyncState } from '../api/hiringSync'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch, type FakeRoute } from '../test/fakeFetch'

const recruiter: Me = {
  id: 'u1',
  email: 'recruiter@codewalnut.test',
  name: 'Dev Recruiter',
  roles: ['RECRUITER'],
  capabilities: ['MANAGE_JOBS', 'VIEW_INTERVIEWS'],
  navigation: [{ key: 'dashboard', label: 'Home', path: '/' }],
}

const state: SyncState = {
  available: true,
  connected: true,
  account: 'hiring@codewalnut.test',
  readsMail: true,
  seesMeets: true,
  running: false,
  checkedAt: new Date(Date.now() - 3 * 3_600_000).toISOString(),
  problem: null,
  changes: [],
  totalChanges: 0,
}
const change = (text: string, applicationId: string | null = null) => ({ kind: 'REPLY', text, applicationId, at: new Date().toISOString() })

function open(me: Me, before: SyncState, after: SyncState, routes: FakeRoute[] = []) {
  const mock = fakeFetch([
    ...routes,
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: me },
    { path: '/hiring-sync', body: before },
    { method: 'POST', path: '/hiring-sync', body: after },
    { path: '/home/start-of-day', body: { closest: { total: 0, people: [] }, fresh: { total: 0, people: [] }, contacted: 0 } },
    { path: '/home/progress', body: { day: '2026-12-30', calls: 0, aiInterviews: 0, handedIn: 0, assignmentsSent: 0, rejected: 0,
      waiting: { total: 0, people: [] }, others: { total: 0, people: [] }, closest: { total: 0, people: [] } } },
    { path: '/home', body: { groups: [] } },
  ])
  render(
    <MemoryRouter initialEntries={['/']}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
  const calls = (method: string, path: string) =>
    mock.mock.calls.filter(([url, init]) => String(url) === `/api/v1${path}` && (init?.method ?? 'GET') === method).length
  return { calls, mock }
}

describe('HiringSync (PIPE-60)', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it('fetches by itself on opening and loads the page again when something changed', async () => {
    const { calls } = open(recruiter, state, {
      ...state,
      checkedAt: new Date().toISOString(),
      changes: [change('Asha handed in the coding assignment by email.', 'a1'), change('someone@example.com sent their coding assignment, but no candidate has this email address.')],
      totalChanges: 2,
    })
    await userEvent.click(await screen.findByText('2 updates in the last day'))
    expect(screen.getByText('Emails and meetings checked just now.')).toBeInTheDocument()
    const list = screen.getByRole('list', { name: 'Updates from emails and meetings' })
    expect(within(list).getAllByRole('listitem')).toHaveLength(2)
    expect(within(list).getAllByRole('link')).toHaveLength(1)
    expect(within(list).getByRole('link', { name: 'Open' })).toHaveAttribute('href', '/candidates/a1')
    expect(calls('POST', '/hiring-sync')).toBe(1)
    await waitFor(() => expect(calls('GET', '/home')).toBe(2))
  })

  it('INT-61: says what Scout did today, and nothing while it did nothing', async () => {
    open(recruiter, state, state, [{ path: '/autopilot/today', body: [
      { kind: 'SEND_AI_INTERVIEW', label: 'AI interview sent', count: 12, names: ['Asha'] }, { kind: 'HOLD', label: 'Put on hold', count: 3, names: ['Ravi'] }] }])
    expect(await screen.findByText(/AI interview sent: 12 · Put on hold: 3/)).toHaveTextContent('Scout today:')
  })

  it('leaves the page alone when nothing is new, and checks again when asked', async () => {
    const { calls } = open(recruiter, state, state)
    expect(await screen.findByText('Emails and meetings checked 3 hours ago. Nothing new in the last day.')).toBeInTheDocument()
    await waitFor(() => expect(calls('POST', '/hiring-sync')).toBe(1))
    expect(calls('GET', '/home')).toBe(1)
    await userEvent.click(screen.getByRole('button', { name: 'Check now' }))
    expect(calls('POST', '/hiring-sync?now=true')).toBe(1)
  })

  it('says it is checking and follows the check to its end', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const answers = [state, { ...state, checkedAt: new Date().toISOString(), changes: [change('Ravi wrote: thanks')], totalChanges: 1 }]
    const route = { path: '/hiring-sync', get body() { return answers.length > 1 ? answers.shift() : answers[0] } }
    open(recruiter, state, { ...state, running: true }, [route])
    expect(await screen.findByText('Checking emails and meetings…')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Check now' })).toBeDisabled()
    await act(() => vi.advanceTimersByTimeAsync(3100))
    expect(await screen.findByText('1 update in the last day')).toBeInTheDocument()
  })

  it('says what Google still has to allow and what could not be read', async () => {
    const less = { ...state, readsMail: false, seesMeets: false, problem: 'Meetings: Google doesn’t allow it any more. Connect the account again.' }
    open(recruiter, less, less)
    expect(await screen.findByText(/Emails aren’t read yet.*hiring@codewalnut\.test/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Allow Gmail' })).toHaveAttribute('href', expect.stringContaining('read=true'))
    expect(screen.getByRole('alert')).toHaveTextContent('Connect the account again')
  })

  it('offers to connect an account, and starts no check without one', async () => {
    const none = { ...state, connected: false, account: null, readsMail: false, seesMeets: false, checkedAt: null }
    const { calls } = open(recruiter, none, none)
    expect(await screen.findByRole('link', { name: 'Connect Google' })).toBeInTheDocument()
    expect(calls('POST', '/hiring-sync')).toBe(0)
  })

  it('is not asked for or shown to anyone else', async () => {
    const { mock } = open({ ...recruiter, roles: ['INTERVIEWER'], capabilities: ['VIEW_INTERVIEWS'] }, state, state)
    expect(await screen.findByText('What needs you today.')).toBeInTheDocument()
    expect(mock.mock.calls.some(([url]) => String(url).includes('hiring-sync'))).toBe(false)
    expect(screen.queryByText(/Emails and meetings/)).not.toBeInTheDocument()
  })
})
