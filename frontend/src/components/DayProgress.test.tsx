import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { DayProgress as Progress, ProgressPerson } from '../api/tracker'
import { fakeFetch } from '../test/fakeFetch'
import { DayProgress } from './DayProgress'

const person = (name: string, more: Partial<ProgressPerson> = {}): ProgressPerson => ({
  applicationId: `a-${name}`, name, jobTitle: 'Java Developer', what: ['15 min call at 3:00 PM, with ravi'], outcome: null, step: null, action: null, link: null, ...more,
})
const day: Progress = {
  day: '2026-12-30', calls: 9, aiInterviews: 2, handedIn: 1, assignmentsSent: 4, rejected: 1,
  waiting: {
    total: 2,
    people: [
      person('Asha', { what: ['15 min call at 3:00 PM, with ravi', 'AI interview: 76 out of 100'], step: 'AI_INTERVIEW', action: 'Say how it went' }),
      person('Omar', { what: ['In person interview at 4:00 PM'], outcome: 'Nobody joined', action: 'Open', link: '/candidates/a-Omar' }),
    ],
  },
  others: { total: 7, people: Array.from({ length: 7 }, (_, i) => person(`Other ${i + 1}`, { outcome: i ? 'Passed' : 'Rejected' })) },
}

function open(body: unknown = day, onSaved?: () => void) {
  const mock = fakeFetch([
    { method: 'PUT', path: '/applications/a-Asha/steps/AI_INTERVIEW', status: 204, body: null },
    { path: '/home/progress', body },
  ])
  render(
    <MemoryRouter>
      <DayProgress onSaved={onSaved} />
    </MemoryRouter>,
  )
  return mock
}

describe('Progress of the day (PIPE-65)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('counts the day and names who waits for a decision, each with one button', async () => {
    open()
    const waiting = await screen.findByRole('list', { name: 'Waiting for your decision' })
    expect(screen.getByText('Wednesday 30 December')).toBeInTheDocument()
    expect(within(screen.getByRole('list', { name: 'Today in numbers' })).getAllByRole('listitem').map((l) => l.textContent)).toEqual([
      'Calls and interviews held: 9', 'AI interviews taken: 2', 'Assignments sent: 4', 'Assignments handed in: 1', 'Rejected: 1',
    ])
    const [asha, omar] = within(waiting).getAllByRole('listitem')
    expect(within(asha).getByRole('link', { name: 'Asha' })).toHaveAttribute('href', '/candidates/a-Asha')
    expect(asha).toHaveTextContent('15 min call at 3:00 PM, with ravi')
    expect(asha).toHaveTextContent('AI interview: 76 out of 100')
    expect(within(asha).getByRole('button', { name: 'Say how it went: Asha' })).toBeInTheDocument()
    expect(omar).toHaveTextContent('Nobody joined')
    expect(within(omar).getByRole('link', { name: 'Open: Omar' })).toHaveAttribute('href', '/candidates/a-Omar')
  })

  it('shows five of the others first, with their result and nothing to press', async () => {
    open()
    const others = await screen.findByRole('list', { name: 'Also today' })
    expect(within(others).getAllByRole('listitem')).toHaveLength(5)
    expect(within(others).getAllByRole('listitem')[0]).toHaveTextContent('Rejected')
    expect(within(others).queryByRole('button')).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Show more: Also today' }))
    expect(within(others).getAllByRole('listitem')).toHaveLength(7)
  })

  it('saves how it went, says so, and loads the day again', async () => {
    const onSaved = vi.fn()
    const mock = open(day, onSaved)
    fireEvent.click(await screen.findByRole('button', { name: 'Say how it went: Asha' }))
    const form = await screen.findByRole('dialog', { name: 'AI interview: Asha' })
    fireEvent.click(within(form).getByRole('radio', { name: /Not passed/ }))
    fireEvent.click(within(form).getByRole('button', { name: 'Save' }))
    expect(await screen.findByRole('status')).toHaveTextContent('Asha: AI interview: not passed.')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(onSaved).toHaveBeenCalledTimes(1)
    const put = mock.mock.calls.find(([, init]) => init?.method === 'PUT')!
    expect(JSON.parse(String(put[1]!.body))).toMatchObject({ status: 'NOT_PASSED' })
    await waitFor(() => expect(mock.mock.calls.filter(([url]) => String(url).endsWith('/home/progress'))).toHaveLength(2))
  })

  it('says so when nobody waits, and when it can’t load', async () => {
    open({ ...day, waiting: { total: 0, people: [] }, others: { total: 0, people: [] } })
    expect(await screen.findByText('Nobody from today waits for a decision.')).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: /Also today/ })).not.toBeInTheDocument()
    vi.unstubAllGlobals()
    fakeFetch([{ path: '/home/progress', status: 500, body: { detail: 'Something went wrong' } }])
    render(
      <MemoryRouter>
        <DayProgress />
      </MemoryRouter>,
    )
    expect(await screen.findByRole('alert')).toBeInTheDocument()
  })
})
