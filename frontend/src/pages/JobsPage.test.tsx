import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Me } from '../api/types'
import { AuthProvider } from '../auth/AuthContext'
import { App } from '../App'
import { fakeFetch } from '../test/fakeFetch'

const recruiter: Me = {
  id: 'r1',
  email: 'recruiter@codewalnut.test',
  name: 'Dev Recruiter',
  roles: ['RECRUITER'],
  capabilities: ['VIEW_JOBS', 'MANAGE_JOBS', 'VIEW_CANDIDATES'],
  navigation: [{ key: 'jobs', label: 'Openings', path: '/jobs' }],
}

function job(id: string, title: string, status: string, stageCounts: Record<string, number> = {}) {
  return {
    id,
    title,
    client: { id: 'c1', name: 'Acme', notes: null },
    hiringType: 'CLIENT_DIRECT',
    hiringTypeLabel: 'Client – direct placement',
    openings: 3,
    status,
    description: null,
    location: null,
    createdAt: '2026-09-28T00:00:00Z',
    stageCounts,
    total: Object.values(stageCounts).reduce((a, b) => a + b, 0),
  }
}

const jobs = [
  job('j1', 'Java Developer', 'OPEN', { SOURCED: 7, INTERVIEWED: 2, REJECTED: 4 }),
  job('j2', 'UX Engineer', 'CLOSED'),
  job('j3', 'Data Engineer', 'ON_HOLD'),
]

function open(list: unknown[] = jobs) {
  fakeFetch([
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: recruiter },
    { path: '/jobs', body: list },
    { path: '/hiring-flow/openings', body: { j1: { CALL: 7, CODING: 2 } } },
  ])
  render(
    <MemoryRouter initialEntries={['/jobs']}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('Openings page (JOB-13)', () => {
  beforeEach(() => window.localStorage.clear())
  afterEach(() => vi.unstubAllGlobals())

  it('shows only open positions as cards, with how far their candidates are', async () => {
    open()
    const cards = await screen.findByRole('list', { name: 'Openings' })
    expect(within(cards).getByRole('link', { name: 'Java Developer' })).toHaveAttribute('href', '/jobs/j1')
    expect(within(cards).queryByText('UX Engineer')).not.toBeInTheDocument()
    expect(within(cards).queryByText('Data Engineer')).not.toBeInTheDocument()
    const reached = await within(cards).findByRole('list', { name: 'Where they are' })
    expect(within(reached).getAllByRole('listitem').map((li) => li.textContent)).toEqual([
      'Step 1 - Résumé check 0', 'Step 2 - AI interview 0', 'Step 3 - Coding assignment 2', 'Step 4 - 15 min call 7', 'Step 5 - In person interview 0', 'Step 6 - HR round 0',
      'Step 7 - Offer 0',
    ])
    expect(cards).toHaveTextContent('13 candidates · 3 needed')
  })

  it('shows the closed ones when asked', async () => {
    open()
    expect(await screen.findByRole('button', { name: 'Open positions (1)' })).toHaveAttribute('aria-pressed', 'true')
    await userEvent.click(screen.getByRole('button', { name: 'All, with closed (3)' }))
    expect(screen.getByRole('link', { name: 'UX Engineer' })).toBeInTheDocument()
    expect(screen.getByText('on hold')).toBeInTheDocument()
  })

  it('switches to a list and remembers it', async () => {
    open()
    await userEvent.click(await screen.findByRole('button', { name: 'List' }))
    const table = screen.getByRole('table')
    expect(within(table).getAllByRole('row')).toHaveLength(2)
    expect(table).toHaveTextContent('Step 3 - Coding assignment 2')
    expect(screen.queryByRole('list', { name: 'Openings' })).not.toBeInTheDocument()
    expect(window.localStorage.getItem('openings.view')).toBe('list')
  })

  it('starts with the list for someone who chose it before', async () => {
    window.localStorage.setItem('openings.view', 'list')
    open()
    expect(await screen.findByRole('table')).toBeInTheDocument()
  })

  it('says so when nothing is open', async () => {
    open([jobs[1]])
    expect(await screen.findByText(/No open positions right now/)).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'Openings' })).not.toBeInTheDocument()
  })
})
