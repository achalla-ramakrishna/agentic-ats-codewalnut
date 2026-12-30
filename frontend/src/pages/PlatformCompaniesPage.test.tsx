import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Me } from '../api/types'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch } from '../test/fakeFetch'

const platformAdmin: Me = {
  id: 'admin-id',
  email: 'admin@codewalnut.test',
  name: 'Dev Admin',
  roles: ['ADMIN'],
  capabilities: ['MANAGE_USERS', 'MANAGE_PLATFORM'],
  navigation: [
    { key: 'users', label: 'Users', path: '/admin/users', module: 'ADMIN' },
    { key: 'platform-companies', label: 'Companies', path: '/platform/companies', module: 'PLATFORM' },
  ],
  company: { id: 'cw', name: 'CodeWalnut', slug: 'codewalnut', modules: ['HIRE', 'ONBOARD'] },
  companies: [{ id: 'cw', name: 'CodeWalnut' }],
}

const companies = [
  {
    id: 'cw', name: 'CodeWalnut', slug: 'codewalnut', status: 'ACTIVE', modules: ['HIRE', 'ONBOARD'],
    domains: ['codewalnut.com'], activeMembers: 12, createdAt: '2026-12-12T00:00:00Z',
  },
]

describe('PlatformCompaniesPage (ADR-0034)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('creates a company with its modules, first admin and the domain from the admin email', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me', body: platformAdmin },
      { path: '/platform/companies', method: 'POST', body: { ...companies[0], id: 'acme', name: 'Acme Software' } },
      { path: '/platform/companies', body: companies },
    ])
    render(
      <MemoryRouter initialEntries={['/platform/companies']}>
        <AuthProvider>
          <App />
        </AuthProvider>
      </MemoryRouter>,
    )
    expect(await screen.findByText('codewalnut')).toBeInTheDocument()
    const form = screen.getByRole('form', { name: 'Add a company' })
    await userEvent.type(within(form).getByLabelText('Company name'), 'Acme Software')
    expect(within(form).getByLabelText('Short name')).toHaveValue('acme-software')
    await userEvent.type(within(form).getByLabelText(/First admin.s email/), 'ravi@acme.test')
    expect(within(form).queryByLabelText('Onboard')).not.toBeInTheDocument()
    await userEvent.click(within(form).getByRole('button', { name: 'Add company' }))
    await vi.waitFor(() => {
      const call = fetchMock.mock.calls.find(([url, init]) => String(url).endsWith('/platform/companies') && init?.method === 'POST')
      expect(call).toBeDefined()
      expect(JSON.parse(String(call![1]!.body))).toEqual({
        name: 'Acme Software',
        slug: 'acme-software',
        modules: ['HIRE'],
        domains: ['acme.test'],
        adminEmail: 'ravi@acme.test',
      })
    })
  })

  it('lets someone in two companies switch between them', async () => {
    const fetchMock = fakeFetch([
      { path: '/auth/session', body: { type: 'STAFF' } },
      { path: '/me/company', method: 'POST', body: { id: 'acme', name: 'Acme' } },
      { path: '/me', body: { ...platformAdmin, companies: [{ id: 'acme', name: 'Acme' }, ...platformAdmin.companies!] } },
      { path: '/platform/companies', body: companies },
    ])
    render(
      <MemoryRouter initialEntries={['/platform/companies']}>
        <AuthProvider>
          <App />
        </AuthProvider>
      </MemoryRouter>,
    )
    const switcher = await screen.findByLabelText('Company')
    expect(switcher).toHaveValue('cw')
    await userEvent.selectOptions(switcher, 'acme')
    await vi.waitFor(() =>
      expect(fetchMock.mock.calls.some(([url, init]) => String(url).endsWith('/me/company') && init?.method === 'POST')).toBe(true),
    )
  })
})
