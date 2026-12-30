import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Me, User } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

const admin: Me = {
  id: 'admin-id',
  email: 'admin@codewalnut.test',
  name: 'Dev Admin',
  roles: ['ADMIN'],
  capabilities: ['MANAGE_USERS'],
  navigation: [{ key: 'users', label: 'Users', path: '/admin/users' }],
}

const users: User[] = [
  { id: 'admin-id', email: 'admin@codewalnut.test', name: 'Dev Admin', roles: ['ADMIN'], active: true, lastLoginAt: null, createdAt: '2026-09-25T00:00:00Z' },
  { id: 'r1', email: 'recruiter@codewalnut.test', name: 'Dev Recruiter', roles: ['RECRUITER'], active: true, lastLoginAt: null, createdAt: '2026-09-25T00:00:00Z' },
]

function renderUsers() {
  return render(
    <MemoryRouter initialEntries={['/admin/users']}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('UsersPage', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('does not offer to deactivate yourself (AUTH-09)', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: admin },
      { path: '/users', body: users },
    ])

    renderUsers()

    const selfRow = (await screen.findByText('admin@codewalnut.test', { selector: 'div' })).closest('tr')!
    const otherRow = screen.getByText('recruiter@codewalnut.test', { selector: 'div' }).closest('tr')!
    expect(within(selfRow).queryByRole('button', { name: 'Deactivate' })).not.toBeInTheDocument()
    expect(within(otherRow).getByRole('button', { name: 'Deactivate' })).toBeInTheDocument()
  })

  it('creates a user with the chosen roles (AUTH-08)', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: admin },
      { path: '/users', body: users },
      { method: 'POST', path: '/users', status: 201, body: users[1] },
    ])
    renderUsers()

    const form = await screen.findByRole('form', { name: 'Add user' })
    await userEvent.type(within(form).getByLabelText('Email'), 'new.person@codewalnut.com')
    await userEvent.click(within(form).getByLabelText('Recruiter'))
    await userEvent.click(within(form).getByLabelText('Interviewer'))
    await userEvent.click(within(form).getByRole('button', { name: 'Add user' }))

    const post = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST')!
    expect(JSON.parse(post[1]!.body as string)).toEqual({
      email: 'new.person@codewalnut.com',
      roles: ['RECRUITER', 'INTERVIEWER'],
    })
  })

  it('copies a chosen person on every email to interviewers (INT-58)', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: admin },
      { path: '/users', body: [{ ...users[0], interviewCopies: true }, users[1]] },
      { method: 'PATCH', path: '/users/r1', body: { ...users[1], interviewCopies: true } },
    ])
    renderUsers()

    const row = (await screen.findByText('recruiter@codewalnut.test', { selector: 'div' })).closest('tr')!
    expect(within(row).queryByText('Copied on interviewers’ emails')).not.toBeInTheDocument()
    expect(within(screen.getByText('admin@codewalnut.test', { selector: 'div' }).closest('tr')!).getByText('Copied on interviewers’ emails')).toBeInTheDocument()
    await userEvent.click(within(row).getByRole('button', { name: 'Edit' }))
    await userEvent.click(within(row).getByLabelText('Copy them on every email to interviewers'))
    await userEvent.click(within(row).getByRole('button', { name: 'Save' }))

    const patch = fetchMock.mock.calls.find(([, init]) => init?.method === 'PATCH')!
    expect(JSON.parse(patch[1]!.body as string)).toEqual({ roles: ['RECRUITER'], interviewCopies: true })
  })

  it('shows the server error when creation is refused', async () => {
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: admin },
      { path: '/users', body: users },
      { method: 'POST', path: '/users', status: 409, body: { error: 'A user with this email already exists' } },
    ])
    renderUsers()

    const form = await screen.findByRole('form', { name: 'Add user' })
    await userEvent.type(within(form).getByLabelText('Email'), 'recruiter@codewalnut.test')
    await userEvent.click(within(form).getByLabelText('Recruiter'))
    await userEvent.click(within(form).getByRole('button', { name: 'Add user' }))

    expect(await within(form).findByRole('alert')).toHaveTextContent('A user with this email already exists')
  })
})

describe('UsersPage role groups (ADR-0033)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('offers no onboarding roles, but can take them away from someone who still has one (AUTH-25)', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: admin },
      { path: '/users', body: [users[0], { ...users[1], roles: ['RECRUITER', 'ONBOARDING_MENTOR'] }] },
      { method: 'PATCH', path: '/users/r1', body: users[1] },
    ])
    renderUsers()
    const form = await screen.findByRole('form', { name: 'Add user' })
    expect(within(within(form).getByRole('group', { name: 'Hiring' })).getByLabelText('Recruiter')).toBeInTheDocument()
    expect(within(form).queryByLabelText(/Onboarding/)).not.toBeInTheDocument()

    const row = (await screen.findByText('recruiter@codewalnut.test', { selector: 'div' })).closest('tr')!
    await userEvent.click(within(row).getByRole('button', { name: 'Edit' }))
    expect(within(row).queryByLabelText('Onboarding coordinator')).not.toBeInTheDocument()
    await userEvent.click(within(row).getByLabelText('Onboarding mentor'))
    await userEvent.click(within(row).getByRole('button', { name: 'Save' }))
    const patch = fetchMock.mock.calls.find(([, init]) => init?.method === 'PATCH')!
    expect(JSON.parse(patch[1]!.body as string)).toEqual({ roles: ['RECRUITER'] })
  })

  it('searches, filters by role and pages through many users', async () => {
    const many: User[] = Array.from({ length: 45 }, (_, i) => ({
      id: `u${i}`,
      email: `person${String(i).padStart(2, '0')}@codewalnut.test`,
      name: `Person ${String(i).padStart(2, '0')}`,
      roles: i % 9 === 0 ? ['HIRING_MANAGER'] : ['INTERVIEWER'],
      active: i !== 44,
      lastLoginAt: null,
      createdAt: '2026-09-25T00:00:00Z',
    }))
    fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: admin },
      { path: '/users', body: [users[0], ...many] },
    ])
    renderUsers()

    expect(await screen.findByText('Showing 1–20 of 46')).toBeInTheDocument()
    expect(screen.getByText('Page 1 of 3')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Next →' }))
    expect(screen.getByText('Showing 21–40 of 46')).toBeInTheDocument()

    await userEvent.type(screen.getByLabelText('Search users'), 'person 07')
    expect(screen.getByText('Showing 1–1 of 1 (of 46 users)')).toBeInTheDocument()
    expect(screen.getByText('person07@codewalnut.test', { selector: 'div' })).toBeInTheDocument()

    await userEvent.clear(screen.getByLabelText('Search users'))
    await userEvent.selectOptions(screen.getByLabelText('Filter by role'), 'HIRING_MANAGER')
    expect(screen.getByText('Showing 1–5 of 5 (of 46 users)')).toBeInTheDocument()
    await userEvent.selectOptions(screen.getByLabelText('Filter by role'), '')
    await userEvent.selectOptions(screen.getByLabelText('Filter by status'), 'inactive')
    expect(screen.getByText('Showing 1–1 of 1 (of 46 users)')).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Search users'), 'nobody-here')
    expect(screen.getByText('No users match.')).toBeInTheDocument()
  })
})
