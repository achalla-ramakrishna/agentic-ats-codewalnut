import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { App } from './App'
import type { Me } from './api/types'
import { AuthProvider } from './auth/AuthContext'
import { fakeFetch } from './test/fakeFetch'

const interviewer: Me = {
  id: 'u1',
  email: 'interviewer@codewalnut.test',
  name: 'Dev Interviewer',
  roles: ['INTERVIEWER'],
  capabilities: ['VIEW_DASHBOARD', 'VIEW_INTERVIEWS'],
  navigation: [
    { key: 'dashboard', label: 'Dashboard', path: '/' },
    { key: 'interviews', label: 'Interviews', path: '/interviews' },
  ],
}

const STAFF_SESSION = { path: '/auth/session', body: { type: 'STAFF' } }

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('App', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows the login page with dev users when signed out', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: null } },
      {
        path: '/auth/config',
        body: { googleEnabled: false, googleRedirectUri: null, devLoginEnabled: true, accessCodeRequired: false, devUsers: [{ email: 'admin@codewalnut.test', label: 'Admin' }] },
      },
    ])

    renderAt('/')

    expect(await screen.findByRole('button', { name: 'Sign in as this user' })).toBeInTheDocument()
    expect(screen.getByRole('option', { name: /admin@codewalnut.test/ })).toBeInTheDocument()
    expect(screen.queryByText('Continue with Google')).not.toBeInTheDocument()
  })

  describe('onboarding has its own app (AUTH-24)', () => {
    const config = { googleEnabled: true, googleRedirectUri: null, devLoginEnabled: false, accessCodeRequired: false, devUsers: [], onboardingUrl: 'https://onboarding.example' }

    it.each([
      ['signed out', { type: null }],
      ['a candidate', { type: 'CANDIDATE' }],
      ['staff', { type: 'STAFF' }],
    ])('leads an old link to the same page there: %s', async (_who, session) => {
      fakeFetch([
        { path: '/auth/session', body: session },
        { path: '/auth/config', body: config },
        { path: '/me', body: interviewer },
        { path: '/candidate/me', body: { email: 'asha@example.com', name: 'Asha' } },
      ])
      const { unmount } = renderAt('/onboarding/my-tasks?task=t1')
      expect(await screen.findByRole('link', { name: 'Open Onboarding Grove' })).toHaveAttribute('href', 'https://onboarding.example/onboarding/my-tasks?task=t1')
      expect(screen.queryByText('Continue with Google')).not.toBeInTheDocument()
      unmount()
      renderAt('/welcome')
      expect(await screen.findByRole('link', { name: 'Open Onboarding Grove' })).toHaveAttribute('href', 'https://onboarding.example/welcome')
    })

    it('tells someone who only had onboarding work here where it is now', async () => {
      fakeFetch([
        STAFF_SESSION,
        { path: '/me', body: { ...interviewer, roles: ['ONBOARDING_TASK_OWNER', 'ONBOARDING_MENTOR'], capabilities: [], navigation: [] } },
        { path: '/auth/config', body: config },
      ])
      renderAt('/')
      expect(await screen.findByRole('link', { name: 'Open Onboarding Grove' })).toHaveAttribute('href', 'https://onboarding.example')
      expect(screen.getByRole('button', { name: 'Sign out' })).toBeInTheDocument()
    })

    it('says so without a link when the server does not know the address', async () => {
      fakeFetch([
        { path: '/auth/session', body: { type: null } },
        { path: '/auth/config', body: { ...config, onboardingUrl: null } },
      ])
      renderAt('/onboarding')
      expect(await screen.findByText('Ask your HR contact for the link.')).toBeInTheDocument()
      expect(screen.queryByRole('link', { name: 'Open Onboarding Grove' })).not.toBeInTheDocument()
    })
  })

  it('opens the feedback form from the email after signing in (INT-41)', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: null } },
      { path: '/auth/config', body: { googleEnabled: true, googleRedirectUri: null, devLoginEnabled: false, accessCodeRequired: false, devUsers: [] } },
    ])
    const { unmount } = renderAt('/interviews/i1/feedback')
    expect(await screen.findByText('Continue with Google')).toBeInTheDocument()
    unmount()

    const fetch = fakeFetch([STAFF_SESSION, { path: '/me', body: interviewer }])
    renderAt('/')
    await waitFor(() => expect(fetch.mock.calls.some(([url]) => String(url).endsWith('/interviews/i1/feedback'))).toBe(true))
  })

  it('renders only the navigation the server returns (AUTH-07)', async () => {
    fakeFetch([STAFF_SESSION, { path: '/me', body: interviewer }])

    renderAt('/')

    const nav = await screen.findByRole('navigation', { name: 'Main' })
    const links = Array.from(nav.querySelectorAll('a:not(.nav-whats-new)')).map((a) => a.textContent)
    expect(links).toEqual(['Dashboard', 'Interviews'])
    // "What's new" is for everyone, not a permission-gated page.
    expect(nav.querySelector('a.nav-whats-new')).toHaveAttribute('href', '/whats-new')
    expect(screen.getByText('Interviewer')).toBeInTheDocument()
  })

  it('shows "Not available" for a page outside the role', async () => {
    fakeFetch([STAFF_SESSION, { path: '/me', body: interviewer }])

    renderAt('/admin/users')

    expect(await screen.findByRole('heading', { name: 'Not available' })).toBeInTheDocument()
  })

  it('signs out and returns to the login page', async () => {
    const fetchMock = fakeFetch([
      STAFF_SESSION,
      { path: '/me', body: interviewer },
      { method: 'POST', path: '/auth/logout', status: 204 },
      { path: '/auth/config', body: { googleEnabled: true, googleRedirectUri: 'https://ats.example/login/oauth2/code/google', devLoginEnabled: false, accessCodeRequired: false, devUsers: [] } },
    ])

    renderAt('/')
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }))

    expect(await screen.findByRole('link', { name: 'Continue with Google' })).toHaveAttribute(
      'href',
      '/oauth2/authorization/google',
    )
    expect(fetchMock.mock.calls.some(([url, init]) => url === '/api/v1/auth/logout' && init?.method === 'POST')).toBe(true)
  })

  it('shows candidates their own area, not the staff app (AUTH-18)', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'CANDIDATE' } },
      { path: '/candidate/me', body: { id: 'c1', email: 'asha.rao@gmail.com', name: 'Asha Rao' } },
    ])

    renderAt('/admin/users')

    expect(await screen.findByRole('heading', { name: 'Hi Asha' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'My applications' })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Main' })).not.toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([url]) => url === '/api/v1/me')).toBe(false)
  })

  it('asks for the access code in the demo preview and sends it (AUTH-21)', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: null } },
      {
        path: '/auth/config',
        body: {
          googleEnabled: false,
          devLoginEnabled: true,
          accessCodeRequired: true,
          devUsers: [{ email: 'admin@codewalnut.test', label: 'Admin' }],
        },
      },
      { method: 'POST', path: '/auth/dev-login', status: 401, body: { error: 'Wrong access code' } },
    ])
    renderAt('/')

    const submit = await screen.findByRole('button', { name: 'Sign in as this user' })
    expect(submit).toBeDisabled()
    await userEvent.type(screen.getByLabelText('Access code'), 'preview-code-1234')
    await userEvent.click(submit)

    const post = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!
    expect(JSON.parse(post[1]!.body as string)).toEqual({ email: 'admin@codewalnut.test', accessCode: 'preview-code-1234' })
    expect(await screen.findByRole('alert')).toHaveTextContent('Wrong access code')
  })

  it('after a failed Google sign-in shows the redirect URI to register', async () => {
    window.history.pushState({}, '', '/login?error')
    fakeFetch([
      { path: '/auth/session', body: { type: null } },
      {
        path: '/auth/config',
        body: {
          googleEnabled: true,
          googleRedirectUri: 'https://ats.example/login/oauth2/code/google',
          devLoginEnabled: false,
          accessCodeRequired: false,
          devUsers: [],
        },
      },
    ])
    renderAt('/login')

    expect(await screen.findByText('https://ats.example/login/oauth2/code/google')).toBeInTheDocument()
    expect(screen.getByRole('alert')).toHaveTextContent('Sign-in was refused')
    window.history.pushState({}, '', '/')
  })
})
