import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { MyInduction } from '../api/induction'
import { fakeFetch } from '../test/fakeFetch'
import { MyNewHiresPage } from './MyNewHiresPage'

const mine: MyInduction[] = [
  {
    packetId: 'p1',
    newHireName: 'Arjun Test',
    clientName: 'Wordly',
    joiningDate: '2099-01-20',
    mentor: true,
    done: 1,
    total: 3,
    sessions: [
      { id: 's1', title: 'Agentic engineering', status: 'HELD', statusLabel: 'Done', startsAt: null, plannedDate: null, meetLink: null, reviewWaiting: false, done: true },
      { id: 's2', title: 'Great pull requests', status: 'SCHEDULED', statusLabel: 'Scheduled', startsAt: '2099-01-14T05:30:00Z', plannedDate: null, meetLink: 'https://meet.google.com/x', reviewWaiting: true, done: false },
      { id: 's3', title: 'Domain', status: 'PLANNED', statusLabel: 'Not scheduled', startsAt: null, plannedDate: '2099-01-15', meetLink: null, reviewWaiting: false, done: false },
    ],
  },
  // A session they only train: not one of their new hires.
  { packetId: 'p2', newHireName: 'Someone Else', clientName: null, joiningDate: null, mentor: false, done: 0, total: 1, sessions: [] },
]

afterEach(() => vi.unstubAllGlobals())

describe('MyNewHiresPage', () => {
  it('lists the new hires you mentor with progress and what to do next', async () => {
    fakeFetch([{ path: '/onboarding/induction/mine', body: mine }])
    render(
      <MemoryRouter>
        <MyNewHiresPage />
      </MemoryRouter>,
    )
    expect(await screen.findByRole('heading', { name: 'Arjun Test' })).toBeInTheDocument()
    expect(screen.queryByText('Someone Else')).not.toBeInTheDocument()
    expect(screen.getByRole('meter', { name: '1 of 3 sessions done' })).toBeInTheDocument()
    expect(screen.getByText('1 exercise to review')).toBeInTheDocument()
    expect(screen.getByText(/Next: Great pull requests/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Open induction' })).toHaveAttribute('href', '/onboarding/induction/p1?from=mentoring')
  })
})
