import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch, type FakeRoute } from '../test/fakeFetch'

const candidate: FakeRoute[] = [
  { path: '/auth/session', body: { type: 'CANDIDATE' } },
  { path: '/candidate/me', body: { email: 'asha@example.com', name: 'Asha Rao' } },
  {
    path: '/candidate/applications/a1/messages',
    body: [{ fromMe: false, authorName: 'Dev Recruiter, CodeWalnut', subject: null, body: 'Can you join in March?', createdAt: '2026-12-30T05:00:00Z' }],
  },
  {
    path: '/candidate/applications',
    body: [{ id: 'a1', jobTitle: 'React Developer', slug: null, appliedAt: '2026-12-01T00:00:00Z', status: 'In review', newMessages: 1 }],
  },
  { path: '/candidate/interviews', body: [] },
  { path: '/candidate/tests', body: [] },
]

const open = (path: string, routes: FakeRoute[]) => {
  fakeFetch(routes)
  render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('The chat of a candidate (MSG-27)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    window.sessionStorage.clear()
  })

  it('opens the chat the link in the email is about', async () => {
    open('/?chat=a1', candidate)
    expect(await screen.findByText('Can you join in March?')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Messages about React Developer' })).toBeInTheDocument()
  })

  it('opens no chat without the link, until they ask for it', async () => {
    open('/', candidate)
    await userEvent.click(await screen.findByRole('button', { name: '1 new' }))
    expect(await screen.findByText('Can you join in March?')).toBeInTheDocument()
  })

  it('says so when they are signed in with another address', async () => {
    open('/?chat=somebody-elses', candidate)
    expect(await screen.findByRole('status')).toHaveTextContent('This chat belongs to another email address. You are signed in as asha@example.com')
  })

  it('asks to sign in first, and remembers the chat', async () => {
    open('/?chat=a1', [
      { path: '/auth/session', body: { type: null } },
      { path: '/auth/config', body: { googleEnabled: false, googleRedirectUri: null, devLoginEnabled: true, accessCodeRequired: false, devUsers: [] } },
    ])
    await screen.findByRole('button', { name: 'Sign in as this user' })
    expect(window.sessionStorage.getItem('ats.returnTo')).toBe('/?chat=a1')
  })

  it('goes back to the chat after signing in', async () => {
    window.sessionStorage.setItem('ats.returnTo', '/?chat=a1')
    open('/', candidate)
    expect(await screen.findByText('Can you join in March?')).toBeInTheDocument()
  })
})

describe('The chat of a colleague (MSG-29)', () => {
  afterEach(() => vi.unstubAllGlobals())
  const me = {
    id: 'u1', email: 'panel@codewalnut.test', name: 'Omar Panel', roles: ['INTERVIEWER'], capabilities: ['VIEW_INTERVIEWS'],
    navigation: [{ key: 'interviews', label: 'Interviews', path: '/interviews' }],
  }
  const staff: FakeRoute[] = [{ path: '/auth/session', body: { type: 'STAFF' } }, { path: '/me', body: me }]

  it('opens from the link in the email, with nothing else about the candidate', async () => {
    open('/chat/a1', [
      ...staff,
      { path: '/applications/a1/team-chat', body: { candidateName: 'Asha Rao', jobTitle: 'React Developer', people: [{ email: 'dina@codewalnut.test', name: 'Dina Lead', inChat: true }] } },
      { path: '/applications/a1/messages', body: [] },
    ])
    expect(await screen.findByRole('heading', { name: 'Chat about Asha Rao' })).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: "Don't email Dina Lead" })).toBeInTheDocument()
  })

  it('says when they do not take part in it', async () => {
    open('/chat/a1', [...staff, { path: '/applications/a1/team-chat', status: 403, body: { error: "You don't have access to this" } }])
    expect(await screen.findByRole('alert')).toBeInTheDocument()
  })
})
