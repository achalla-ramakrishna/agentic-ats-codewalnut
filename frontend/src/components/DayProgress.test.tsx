import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { DayProgress as Progress, ProgressPerson } from '../api/tracker'
import { fakeFetch } from '../test/fakeFetch'
import { DayProgress } from './DayProgress'

const person = (name: string, more: Partial<ProgressPerson> = {}): ProgressPerson => ({
  applicationId: `a-${name}`, name, phone: null, jobTitle: 'Java Developer', status: '15 min call done', tone: 'WAIT', starts: null, what: ['15 min call at 3:00 PM, with ravi'], outcome: null, next: ['You decide: AI interview or reject'],
  step: 'CALL', feedback: null, note: null, ...more,
})
const day: Progress = {
  day: '2026-12-30', calls: 9, aiInterviews: 2, handedIn: 1, assignmentsSent: 4, rejected: 1,
  waiting: {
    total: 2,
    people: [
      person('Asha', { what: ['15 min call at 3:00 PM, with ravi', 'AI interview: 76 out of 100'], step: 'AI_INTERVIEW', note: { text: 'Clear and keen', by: 'meera@codewalnut.test', at: '2026-12-29T10:00:00Z' } }),
      person('Omar', { what: ['In person interview at 4:00 PM'], outcome: 'Nobody joined', step: 'IN_PERSON', feedback: '/interviews/i1/feedback' }),
    ],
  },
  others: { total: 9, people: Array.from({ length: 9 }, (_, i) => person(`Other ${i + 1}`, i ? { status: 'AI interview sent', tone: 'WORK', outcome: 'Passed' } : { status: 'Rejected', tone: 'STOP', outcome: 'Rejected', step: null, next: [] })) },
}

function open(body: unknown = day, onSaved?: () => void) {
  const mock = fakeFetch([
    { method: 'PUT', path: '/applications/a-Asha/steps/AI_INTERVIEW', status: 204, body: null },
    { method: 'PATCH', path: '/applications/a-Asha/stage', body: {} },
    { method: 'POST', path: '/applications/a-Asha/notes', status: 201, body: {} },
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

  it('counts the day and lists who waits for a decision first, with what happened', async () => {
    open()
    const people = await screen.findByRole('list', { name: 'Candidates' })
    expect(screen.getByText('Wednesday 30 December')).toBeInTheDocument()
    expect(within(screen.getByRole('list', { name: 'Today in numbers' })).getAllByRole('listitem').map((l) => l.textContent)).toEqual([
      'Waiting for your decision: 2', 'Calls and interviews held: 9', 'AI interviews taken: 2', 'Assignments sent: 4', 'Assignments handed in: 1', 'Rejected: 1',
    ])
    const [asha, omar] = within(people).getAllByRole('listitem')
    expect(within(asha).getByRole('link', { name: 'Asha' })).toHaveAttribute('href', '/candidates/a-Asha')
    expect(asha).toHaveTextContent('15 min call at 3:00 PM, with ravi')
    expect(asha).toHaveTextContent('AI interview: 76 out of 100')
    expect(within(asha).getByRole('combobox', { name: 'Change the status of Asha' })).toHaveDisplayValue('Change status')
    expect(asha).not.toHaveTextContent('Result:')
    expect(asha).toHaveTextContent('Note: Clear and keen (meera, 29 Dec)')
    expect(within(asha).queryByRole('link', { name: /Feedback form/ })).not.toBeInTheDocument()
    expect(omar).toHaveTextContent('Result: Nobody joined')
    expect(within(omar).getByRole('link', { name: 'Feedback form: Omar' })).toHaveAttribute('href', '/interviews/i1/feedback')
  })

  it('PIPE-66: says what comes next and who does it, and "None" once somebody is out', async () => {
    const next = ['You decide: coding assignment or reject', 'Candidate: hand in the coding assignment, emailed on 30 Dec']
    open({ ...day, waiting: { total: 1, people: [person('Asha', { next })] }, others: { total: 1, people: [person('Ravi', { outcome: 'Rejected', next: [] })] } })
    const [asha, ravi] = within(await screen.findByRole('list', { name: 'Candidates' })).getAllByRole('listitem')
    expect(within(asha).getByText('What next')).toBeInTheDocument()
    for (const line of next) expect(within(asha).getByText(line)).toBeInTheDocument()
    expect(within(ravi).getByText('None')).toBeInTheDocument()
  })

  it('PIPE-69: is one numbered table with a coloured status, a phone and when they can start', async () => {
    const more = { status: 'In person interview on 31 Dec, 3:00 PM', tone: 'DATE' as const, phone: '+91 90000 00001', starts: 'Notice period: 30 days', what: [] }
    open({ ...day, waiting: { total: 1, people: [person('Asha')] }, others: { total: 1, people: [person('Omar', more)] } })
    const [asha, omar] = within(await screen.findByRole('list', { name: 'Candidates' })).getAllByRole('listitem')
    expect(within(asha).getByText('15 min call done').closest('div')).toHaveClass('day-status-wait')
    expect(within(omar).getByText(more.status).closest('div')).toHaveClass('day-status-date')
    expect(within(omar).getByText('2')).toBeInTheDocument()
    expect(within(omar).getByRole('link', { name: more.phone })).toHaveAttribute('href', 'tel:+919000000001')
    expect(omar).toHaveTextContent('Notice period: 30 days')
    expect(within(screen.getByRole('list', { name: 'What the colours mean' })).getAllByRole('listitem').map((l) => l.textContent)).toEqual([
      'Under way', 'Work received or step passed', 'Interview booked', 'Needs action or on hold', 'Not passed or rejected',
    ])
  })

  it('PIPE-69: shows ten people first, and the status of someone who is out doesn’t change here', async () => {
    open()
    const people = await screen.findByRole('list', { name: 'Candidates' })
    expect(within(people).getAllByRole('listitem')).toHaveLength(10)
    expect(within(people).getAllByRole('listitem')[2]).toHaveTextContent('Rejected')
    expect(within(people).queryByRole('combobox', { name: 'Change the status of Other 1' })).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Show all 11' }))
    expect(within(people).getAllByRole('listitem')).toHaveLength(11)
  })

  const sent = (mock: ReturnType<typeof open>, method: string) => {
    const [url, init] = mock.mock.calls.find(([, i]) => i?.method === method)!
    return [String(url).replace(/^.*\/applications/, '/applications'), JSON.parse(String(init!.body))]
  }
  const choose = async (status: string) =>
    fireEvent.change(await screen.findByRole('combobox', { name: 'Change the status of Asha' }), { target: { value: status } })
  const write = (text: string) => fireEvent.change(screen.getByRole('textbox', { name: 'Note about Asha' }), { target: { value: text } })
  const save = () => fireEvent.click(screen.getByRole('button', { name: 'Save: Asha' }))

  it('PIPE-67: saves a status with a note from the row, says so, and loads the day again', async () => {
    const onSaved = vi.fn()
    const mock = open(day, onSaved)
    await choose('PASSED')
    write(' Good depth ')
    save()
    expect(await screen.findByRole('status')).toHaveTextContent('Asha: AI interview passed. The candidate isn’t told.')
    expect(onSaved).toHaveBeenCalledTimes(1)
    expect(sent(mock, 'PUT')).toEqual(['/applications/a-Asha/steps/AI_INTERVIEW', { status: 'PASSED', note: 'Good depth' }])
    await waitFor(() => expect(mock.mock.calls.filter(([url]) => String(url).endsWith('/home/progress'))).toHaveLength(2))
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
  })

  it('PIPE-67: rejecting needs a reason, and nothing is saved before Save', async () => {
    const mock = open()
    await choose('REJECTED')
    const why = screen.getByRole('textbox', { name: 'Note about Asha' })
    expect(why).toBeRequired()
    expect(mock.mock.calls).toHaveLength(1)
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(screen.getByRole('combobox', { name: 'Change the status of Asha' })).toHaveDisplayValue('Change status')
    await choose('REJECTED')
    write('Not enough depth')
    save()
    expect(await screen.findByRole('status')).toHaveTextContent('Asha: Rejected.')
    expect(sent(mock, 'PATCH')).toEqual(['/applications/a-Asha/stage', { stage: 'REJECTED', note: 'Not enough depth' }])
  })

  it('PIPE-67: adds a note without changing the status', async () => {
    const mock = open()
    fireEvent.click(await screen.findByRole('button', { name: 'Add a note: Asha' }))
    write('Call again on Friday')
    save()
    expect(await screen.findByRole('status')).toHaveTextContent('Asha: note saved.')
    expect(sent(mock, 'POST')).toEqual(['/applications/a-Asha/notes', { text: 'Call again on Friday', step: 'AI_INTERVIEW' }])
  })

  it('PIPE-67: keeps what was written when it can’t be saved', async () => {
    vi.unstubAllGlobals()
    fakeFetch([
      { method: 'PUT', path: '/applications/a-Asha/steps/AI_INTERVIEW', status: 409, body: { error: 'Asha already has an offer' } },
      { path: '/home/progress', body: day },
    ])
    render(
      <MemoryRouter>
        <DayProgress />
      </MemoryRouter>,
    )
    await choose('PASSED')
    write('Good depth')
    save()
    expect(await screen.findByRole('alert')).toHaveTextContent('Asha already has an offer')
    expect(screen.getByRole('textbox', { name: 'Note about Asha' })).toHaveValue('Good depth')
  })

  it('says so when nobody waits, and when it can’t load', async () => {
    open({ ...day, waiting: { total: 0, people: [] }, others: { total: 0, people: [] } })
    expect(await screen.findByText('Nobody is under way yet.')).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: 'Candidates' })).not.toBeInTheDocument()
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
