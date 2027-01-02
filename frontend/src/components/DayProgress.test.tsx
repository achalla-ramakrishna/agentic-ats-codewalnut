import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { DayProgress as Progress, Glance, ProgressPerson } from '../api/tracker'
import { fakeFetch } from '../test/fakeFetch'
import { DayProgress } from './DayProgress'

const glance: Glance = {
  steps: [
    { step: 'CALL', state: 'DONE', text: 'done on 29 Dec', link: '/interviews/i9/feedback' }, { step: 'AI_INTERVIEW', state: 'NEXT', text: 'not sent', link: null },
    { step: 'CODING', state: 'NEXT', text: 'not sent', link: null }, { step: 'IN_PERSON', state: 'NEXT', text: 'not yet', link: null }, { step: 'HR', state: 'NEXT', text: 'not yet', link: null },
  ],
  background: null, fits: [], risks: [], joins: null, best: 0, resume: null,
}
const person = (name: string, more: Partial<ProgressPerson> = {}): ProgressPerson => ({
  applicationId: `a-${name}`, name, phone: null, jobTitle: 'Java Developer', status: '15 min call done', tone: 'WAIT', starts: null, what: ['15 min call at 3:00 PM, with ravi'], outcome: null, next: ['You decide: AI interview or reject'],
  step: 'CALL', feedback: null, note: null, jobId: 'j1', actions: [{ label: 'Send AI interview', start: 'AI_INTERVIEW', link: null }], reject: true, turn: 'US',
  late: false, distance: 15, asked: false, score: null, passed: [], since: '2026-12-30T09:30:00Z', glance, ...more,
})
const day: Progress = {
  day: '2026-12-30', calls: 9, aiInterviews: 2, handedIn: 1, assignmentsSent: 4, rejected: 1,
  waiting: {
    total: 2,
    people: [
      person('Asha', { what: ['15 min call at 3:00 PM, with ravi', 'AI interview: 76 out of 100'], step: 'AI_INTERVIEW', note: { text: 'Clear and keen', by: 'meera@codewalnut.test', at: '2026-12-29T10:00:00Z' } }),
      person('Omar', { since: '2026-12-30T10:30:00Z', what: ['In person interview at 4:00 PM'], outcome: 'Nobody joined', step: 'IN_PERSON', feedback: '/interviews/i1/feedback' }),
    ],
  },
  others: { total: 9, people: Array.from({ length: 9 }, (_, i) => person(`Other ${i + 1}`, i ? { status: 'AI interview sent', tone: 'WORK', outcome: 'Passed', turn: 'CANDIDATE', distance: 16 }
    : { status: 'Rejected', tone: 'STOP', outcome: 'Rejected', step: null, next: [], actions: [], reject: false, turn: 'OUT', distance: 2147483647 })) },
  closest: { total: 0, people: [] },
}
const of = (...people: ProgressPerson[]): Progress => ({ ...day, waiting: { total: 0, people: [] }, others: { total: 0, people: [] }, closest: { total: people.length, people } })
const names = () => within(screen.getByRole('list', { name: 'Candidates' })).getAllByRole('listitem').map((l) => within(l).getAllByRole('link')[0].textContent)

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
      'Needs you: 2', 'Calls and interviews held: 9', 'AI interviews taken: 2', 'Assignments sent: 4', 'Assignments handed in: 1', 'Rejected: 1',
    ])
    const [asha, omar] = within(people).getAllByRole('listitem')
    expect(within(asha).getByRole('link', { name: 'Asha' })).toHaveAttribute('href', '/candidates/a-Asha')
    expect(within(asha).getByRole('combobox', { name: 'Change the status of Asha' })).toHaveDisplayValue('Change status')
    expect(asha).toHaveTextContent('Note: Clear and keen (meera, 29 Dec)')
    expect(within(asha).queryByRole('link', { name: /Feedback form/ })).not.toBeInTheDocument()
    expect(within(omar).getByRole('link', { name: 'Feedback form: Omar' })).toHaveAttribute('href', '/interviews/i1/feedback')
  })

  it('PIPE-66: says what comes next and who does it, and "None" once somebody is out', async () => {
    const next = ['You decide: coding assignment or reject', 'Candidate: hand in the coding assignment, emailed on 30 Dec']
    open({ ...day, waiting: { total: 1, people: [person('Asha', { next })] }, others: { total: 1, people: [person('Ravi', { outcome: 'Rejected', next: [], actions: [], turn: 'OUT', distance: 99 })] } })
    const [asha, ravi] = within(await screen.findByRole('list', { name: 'Candidates' })).getAllByRole('listitem')
    expect(within(asha).getByText('Action')).toBeInTheDocument()
    for (const line of next) expect(within(asha).getByText(line)).toBeInTheDocument()
    expect(within(ravi).getByText('None')).toBeInTheDocument()
  })

  it('PIPE-69: is one numbered table with a coloured status, a phone and when they can start', async () => {
    const more = { status: 'In person interview on 31 Dec, 3:00 PM', tone: 'DATE' as const, phone: '+91 90000 00001', glance: { ...glance, joins: '30 days of notice, about 29 Jan' } }
    open({ ...day, waiting: { total: 1, people: [person('Asha')] }, others: { total: 1, people: [person('Omar', { ...more, distance: 20 })] } })
    const [asha, omar] = within(await screen.findByRole('list', { name: 'Candidates' })).getAllByRole('listitem')
    expect(within(asha).getByText('15 min call done').closest('div')).toHaveClass('day-status-wait')
    expect(within(omar).getByText(more.status).closest('div')).toHaveClass('day-status-date')
    expect(within(omar).getByText('2')).toBeInTheDocument()
    expect(within(omar).getByRole('link', { name: more.phone })).toHaveAttribute('href', 'tel:+919000000001')
    expect(omar).toHaveTextContent('Can join: 30 days of notice, about 29 Jan')
    expect(within(screen.getByRole('list', { name: 'What the colours mean' })).getAllByRole('listitem').map((l) => l.textContent)).toEqual([
      'Under way', 'Work received or step passed', 'Interview booked', 'Needs action or in the talent pool', 'Rejected',
    ])
  })

  it('PIPE-69: shows ten people first, and the status of someone who is out doesn’t change here', async () => {
    open()
    const people = await screen.findByRole('list', { name: 'Candidates' })
    expect(within(people).getAllByRole('listitem')).toHaveLength(10)
    fireEvent.click(screen.getByRole('button', { name: 'Show all 11' }))
    expect(within(people).getAllByRole('listitem')).toHaveLength(11)
    expect(within(people).getAllByRole('listitem')[10]).toHaveTextContent('Rejected')
    expect(within(people).queryByRole('combobox', { name: 'Change the status of Other 1' })).not.toBeInTheDocument()
  })

  it('PIPE-72: starts with who is closest to an offer, and can be put in another order', async () => {
    open(
      of(
        person('Called', { distance: 17, since: '2026-12-01T00:00:00Z' }),
        person('Coded 72', { distance: 9, score: 72, since: '2026-12-20T00:00:00Z' }),
        person('Out', { distance: 2147483647, turn: 'OUT', since: '2026-11-01T00:00:00Z' }),
        person('Coded 90', { distance: 9, score: 90, since: '2026-12-25T00:00:00Z' }),
        person('Coded, sent back', { distance: 9, score: 95, turn: 'CANDIDATE', since: '2026-12-22T00:00:00Z' }),
        person('Asked', { distance: 9, asked: true, since: '2026-12-29T00:00:00Z' }),
        person('Met', { distance: 6, since: '2026-12-30T00:00:00Z' }),
      ),
    )
    await screen.findByRole('list', { name: 'Candidates' })
    expect(names()).toEqual(['Met', 'Asked', 'Coded 90', 'Coded 72', 'Coded, sent back', 'Called', 'Out'])
    const order = (to: string) => fireEvent.change(screen.getByRole('combobox', { name: 'Order' }), { target: { value: to } })
    order('wait')
    expect(names()).toEqual(['Called', 'Coded 72', 'Coded, sent back', 'Coded 90', 'Asked', 'Met', 'Out'])
    order('score')
    expect(names().slice(0, 3)).toEqual(['Coded, sent back', 'Coded 90', 'Coded 72'])
    order('name')
    expect(names()[0]).toBe('Asked')
  })

  it('PIPE-75: can start with the best people, by résumé, projects and joining; whoever is out comes last', async () => {
    open(
      of(
        person('Nearest', { distance: 1, glance: { ...glance, best: 40 } }),
        person('Best', { distance: 17, turn: 'CANDIDATE', glance: { ...glance, best: 91 } }),
        person('Good', { distance: 17, glance: { ...glance, best: 70 } }),
        person('Out', { distance: 2147483647, turn: 'OUT', glance: { ...glance, best: 99 } }),
      ),
    )
    await screen.findByRole('list', { name: 'Candidates' })
    fireEvent.change(screen.getByRole('combobox', { name: 'Order' }), { target: { value: 'best' } })
    expect(names()).toEqual(['Best', 'Good', 'Nearest', 'Out'])
  })

  it('PIPE-72: searches, and filters by the opening and by who has to act', async () => {
    open(
      of(
        person('Asha', { phone: '+91 90000 00001', note: { text: 'Keen on Kafka', by: null, at: '2026-12-29T10:00:00Z' } }),
        person('Omar', { jobId: 'j2', jobTitle: 'React Developer' }),
        person('Ravi', { turn: 'CANDIDATE' }),
      ),
    )
    const search = await screen.findByRole('searchbox', { name: 'Search' })
    const find = (text: string) => fireEvent.change(search, { target: { value: text } })
    find('kafka')
    expect(names()).toEqual(['Asha'])
    find('9000000001')
    expect(names()).toEqual(['Asha'])
    find('nobody')
    expect(screen.getByRole('status')).toHaveTextContent('Nobody in this table fits.')
    expect(screen.getByRole('link', { name: 'Search all candidates' })).toHaveAttribute('href', '/candidates?q=nobody')
    find('')
    const turn = screen.getByRole('combobox', { name: 'Who has to act' })
    expect(within(turn).getAllByRole('option').map((o) => o.textContent)).toEqual([
      'Everyone (3)', 'Needs you (2)', 'Waiting for the candidate (1)', 'Interview booked (0)', 'Talent pool or rejected (0)',
    ])
    fireEvent.change(turn, { target: { value: 'CANDIDATE' } })
    expect(names()).toEqual(['Ravi'])
    fireEvent.change(turn, { target: { value: '' } })
    fireEvent.change(screen.getByRole('combobox', { name: 'Opening' }), { target: { value: 'j2' } })
    expect(names()).toEqual(['Omar'])
    expect(within(turn).getByRole('option', { name: 'Needs you (1)' })).toBeInTheDocument()
  })

  it('PIPE-72: every action has its button: a page, the form of a step, going on, or rejecting', async () => {
    const remind = '/candidates/a-Ravi?tab=candidate&template=remind_coding'
    const mock = open(
      of(
        person('Asha', { step: 'AI_INTERVIEW' }),
        person('Ravi', { step: 'AI_INTERVIEW', next: ['You decide: go on or reject'], actions: [{ label: 'Go on', start: null, link: null }, { label: 'Remind', start: null, link: remind }] }),
        person('Booked', { turn: 'BOOKED', actions: [{ label: 'Open interview', start: null, link: '/interviews/i1/feedback' }], reject: false }),
      ),
    )
    expect(await screen.findByRole('button', { name: 'Send AI interview: Asha' })).toHaveClass('btn-primary')
    expect(screen.getByRole('link', { name: 'Remind: Ravi' })).toHaveAttribute('href', remind)
    expect(screen.queryByRole('button', { name: 'Reject: Booked' })).not.toBeInTheDocument()
    // PIPE-73: a booked interview opens from the row.
    expect(screen.getByRole('link', { name: 'Open interview: Booked' })).toHaveAttribute('href', '/interviews/i1/feedback')

    fireEvent.click(screen.getByRole('button', { name: 'Go on: Ravi' }))
    expect(screen.getByText('AI interview passed', { selector: 'form strong' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    fireEvent.click(screen.getByRole('button', { name: 'Reject: Asha' }))
    expect(screen.getByRole('textbox', { name: 'Note about Asha' })).toBeRequired()
    expect(mock.mock.calls).toHaveLength(1)
    write('Not enough depth')
    save()
    expect(await screen.findByText('Asha: Rejected. The candidate isn’t told.')).toBeInTheDocument()
    expect(sent(mock, 'PATCH')).toEqual(['/applications/a-Asha/stage', { stage: 'REJECTED', note: 'Not enough depth' }])
  })

  it('PIPE-72: says so when the form of an action can’t be opened', async () => {
    open(of(person('Nobody')))
    fireEvent.click(await screen.findByRole('button', { name: 'Send AI interview: Nobody' }))
    expect(await screen.findByRole('alert')).toBeInTheDocument()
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
    await choose('AI_INTERVIEW passed')
    write(' Good depth ')
    save()
    expect(await screen.findByRole('status')).toHaveTextContent('Asha: AI interview passed. The candidate isn’t told.')
    expect(onSaved).toHaveBeenCalledTimes(1)
    expect(sent(mock, 'PUT')).toEqual(['/applications/a-Asha/steps/AI_INTERVIEW', { status: 'PASSED', note: 'Good depth' }])
    await waitFor(() => expect(mock.mock.calls.filter(([url]) => String(url).endsWith('/home/progress'))).toHaveLength(2))
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
  })

  it('PIPE-73: the statuses are the hiring steps in order, and a step that was passed can’t be chosen again', async () => {
    open(of(person('Asha', { step: 'IN_PERSON', passed: ['CALL', 'CODING'] })))
    const list = await screen.findByRole('combobox', { name: 'Change the status of Asha' })
    expect(within(list).getAllByRole<HTMLOptionElement>('option').map((o) => [o.textContent, o.disabled])).toEqual([
      ['Change status', false],
      ['AI interview passed', false],
      ['AI interview failed', false],
      ['Coding assignment passed ✓', true],
      ['Coding assignment failed', false],
      ['15 min call passed ✓', true],
      ['15 min call failed', false],
      ['In person interview passed', false],
      ['In person interview failed', false],
      ['HR round passed', false],
      ['HR round failed', false],
      ['Talent pool', false],
      ['Rejected', false],
    ])
  })

  it('INT-60: says who has been at their step for too long', async () => {
    open(of(person('Asha', { late: true }), person('Ravi')))
    expect(await screen.findAllByText('Over the time limit')).toHaveLength(1)
    expect(screen.getByText('Over the time limit').closest('li')).toHaveTextContent('Asha')
  })

  it('PIPE-73: saves the step that was chosen, whatever step they are at, and the button follows', async () => {
    const asha = person('Asha', { step: 'AI_INTERVIEW', next: ['You: send the AI interview'], reject: false })
    const after = { ...asha, step: 'HR' as const, passed: ['IN_PERSON' as const], next: ['HR: book the HR round'], actions: [{ label: 'Book HR round', start: 'HR' as const, link: null }] }
    let saved = false
    const mock = vi.fn(async (_url: string | URL | Request, init?: RequestInit) => {
      if (init?.method === 'PUT') saved = true
      return init?.method === 'PUT' ? new Response(null, { status: 204 }) : new Response(JSON.stringify(of(saved ? after : asha)), { status: 200, headers: { 'Content-Type': 'application/json' } })
    })
    vi.stubGlobal('fetch', mock)
    render(
      <MemoryRouter>
        <DayProgress />
      </MemoryRouter>,
    )
    expect(await screen.findByRole('button', { name: 'Send AI interview: Asha' })).toBeInTheDocument()
    await choose('IN_PERSON passed')
    expect(screen.getByText('In person interview passed', { selector: 'form strong' })).toBeInTheDocument()
    save()
    expect(await screen.findByRole('button', { name: 'Book HR round: Asha' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Send AI interview: Asha' })).not.toBeInTheDocument()
    expect(sent(mock as unknown as ReturnType<typeof open>, 'PUT')).toEqual(['/applications/a-Asha/steps/IN_PERSON', { status: 'PASSED' }])
  })

  it('PIPE-73: a step can be failed too, which needs a reason and rejects them', async () => {
    const mock = open()
    await choose('AI_INTERVIEW failed')
    expect(screen.getByText('AI interview failed', { selector: 'form strong' })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: 'Note about Asha' })).toBeRequired()
    expect(mock.mock.calls).toHaveLength(1)
    write('Read out the answers')
    save()
    expect(await screen.findByRole('status')).toHaveTextContent('Asha: AI interview failed, so they are rejected. The candidate isn’t told.')
    expect(sent(mock, 'PUT')).toEqual(['/applications/a-Asha/steps/AI_INTERVIEW', { status: 'NOT_PASSED', note: 'Read out the answers' }])
  })

  it('PIPE-74: the notes show every hiring step with its score, why they suit, what to know first and how soon they can join', async () => {
    const steps = glance.steps.map((s) => (s.step === 'CODING' ? { ...s, state: 'DONE' as const, text: '82 of 100' } : s.step === 'HR' ? { ...s, state: 'FAILED' as const, text: 'failed' } : s))
    open(of(
      person('Asha', { distance: 1, glance: { steps, background: '5 years · Java Developer · Pune', fits: ['Kafka in production', 'Mentored juniors'], risks: ['AI interview below 60', 'Long notice period'], joins: 'At once', best: 0, resume: null } }),
      person('Omar', { distance: 2 }),
      person('Ravi', { distance: 3, turn: 'OUT', step: null }),
    ))
    const [asha, omar, ravi] = within(await screen.findByRole('list', { name: 'Candidates' })).getAllByRole('listitem')
    expect(within(asha).getAllByRole('term').map((t) => `${t.textContent}: ${t.nextElementSibling!.textContent}`)).toEqual([
      '15 min call: done on 29 Dec', 'AI interview: not sent', 'Coding assignment: 82 of 100', 'In person interview: not yet', 'HR round: failed',
      'Résumé: none yet', 'Notice and salary: show',
    ])
    expect(asha).toHaveTextContent('5 years · Java Developer · Pune')
    expect(asha).toHaveTextContent('Why they suit: Kafka in production. Mentored juniors')
    expect(asha).toHaveTextContent('Know before deciding: AI interview below 60. Long notice period')
    expect(asha).toHaveTextContent('Can join: At once')
    expect(omar).not.toHaveTextContent('Why they suit')
    expect(omar).not.toHaveTextContent('Know before deciding')
    expect(omar).toHaveTextContent('Can join: not known, ask them')
    expect(ravi).not.toHaveTextContent('Can join')
    fireEvent.change(screen.getByRole('searchbox'), { target: { value: 'kafka' } })
    expect(names()).toEqual(['Asha'])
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
    await choose('AI_INTERVIEW passed')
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

describe('What is behind a line of the notes (PIPE-78)', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })
  const steps = glance.steps.map((s) =>
    s.step === 'AI_INTERVIEW' ? { ...s, state: 'DONE' as const, text: '66 of 100', link: '/ai-reviews/v1' } : s.step === 'CODING' ? { ...s, state: 'DONE' as const, text: '82 of 100', link: '/api/v1/take-homes/t1/score-sheet.pdf' } : s,
  )
  const note = { at: '2026-12-29T10:00:00Z', how: 'Email', in: true, who: null, text: 'The code is ready' }
  const step = (key: string, more = {}) => ({ key, label: key, state: 'DONE', result: null, who: null, at: '2026-12-29T10:00:00Z', links: [], mark: null, notes: [], ...more })

  async function row(seesPay = true) {
    const mock = fakeFetch([
      { path: '/home/progress', body: of(person('Asha', { glance: { ...glance, steps, resume: { id: 'd1', made: true } } })) },
      { path: '/applications/a-Asha/journey', body: { steps: [
        step('AI_INTERVIEW', { result: 'Taken, AI score 66', who: 'ravi@codewalnut.test', links: [{ label: 'See the answers', href: '/ai-reviews/v1', external: false }] }),
        step('CODING', { result: 'Handed in', scorecard: 't1', notes: [{ ...note, in: false, text: 'Here is your assignment' }, note], links: [{ label: 'Pull request', href: 'https://github.com/asha/work/pull/1', external: true }] }),
      ] } },
      { path: '/take-homes/t1/scorecard', body: { problem: null, versions: [{ summary: 'Clean layers.', scores: [{ label: 'Backend', points: 21, most: 25 }, { label: 'AI use', points: 0, most: 0 }], strengths: [{ title: 'Good tests' }], gaps: [{ title: 'No paging' }] }] } },
      { path: '/ai-reviews/v1', body: { detail: { review: { summary: 'Knows Spring.', areas: [{ label: 'Subject knowledge', rating: 4 }], strengths: ['Clear answers'], toCheck: ['Kafka'] } }, verdicts: [{ reviewerName: 'Ravi', decisionLabel: 'Select for next round', feedback: null }] } },
      { path: '/applications/a-Asha/insight', body: { fitPercent: 78, headline: 'Java developer', profile: { strengths: ['Kafka in production'], gaps: ['MongoDB'], skills: ['Java', 'React'] } } },
      { path: '/applications/a-Asha/joining', body: { availableFrom: null, noticePeriod: { text: '30 days', from: 'AI interview', at: null }, currentPay: seesPay ? { text: '14 LPA', from: null, at: null } : null, expectedPay: null, otherOffers: null, goodToKnow: null, seesPay, savedBy: null, savedAt: null } },
    ])
    render(
      <MemoryRouter>
        <DayProgress />
      </MemoryRouter>,
    )
    return { asha: within(within(await screen.findByRole('list', { name: 'Candidates' })).getAllByRole('listitem')[0]), asked: () => mock.mock.calls.map(([u]) => String(u).slice('/api/v1'.length)) }
  }

  it('leads to the answers, the scoring sheet, the meeting and the résumé, and asks for nothing before you point', async () => {
    const { asha, asked } = await row()
    expect(asha.getByRole('link', { name: 'AI interview: 66 of 100' })).toHaveAttribute('href', '/ai-reviews/v1')
    expect(asha.getByRole('link', { name: 'Coding assignment: 82 of 100' })).toHaveAttribute('href', '/api/v1/take-homes/t1/score-sheet.pdf')
    expect(asha.getByRole('link', { name: '15 min call: done on 29 Dec' })).toHaveAttribute('href', '/interviews/i9/feedback')
    expect(asha.getByRole('link', { name: 'Résumé: open (ATS Generated)' })).toHaveAttribute('href', '/api/v1/documents/d1?inline=true')
    expect(asha.queryByRole('link', { name: /In person interview/ })).not.toBeInTheDocument()
    expect(asked()).toEqual(['/home/progress'])
  })

  it('shows the scores of the code by area once the mouse rests on it, and closes when it leaves or with Escape', async () => {
    const { asha } = await row()
    const line = asha.getByRole('link', { name: 'Coding assignment: 82 of 100' })
    vi.useFakeTimers({ shouldAdvanceTime: true })
    fireEvent.pointerEnter(line.closest('.peek')!, { pointerType: 'mouse' })
    vi.advanceTimersByTime(100)
    fireEvent.pointerLeave(line.closest('.peek')!, { pointerType: 'mouse' })
    vi.advanceTimersByTime(1000)
    expect(asha.queryByRole('group')).not.toBeInTheDocument() // only passing by

    fireEvent.pointerEnter(line.closest('.peek')!, { pointerType: 'mouse' })
    vi.advanceTimersByTime(400)
    const card = await asha.findByRole('group', { name: 'Coding assignment: Asha' })
    await waitFor(() => expect(card).toHaveTextContent('Backend21/25'))
    for (const text of ['Handed in', 'Clean layers.', 'AI useNot asked', 'Good tests', 'No paging', 'they wrote: The code is ready']) expect(card).toHaveTextContent(text)
    expect(card).not.toHaveTextContent('Here is your assignment') // our own invitation
    expect(within(card).getByRole('link', { name: 'Pull request' })).toHaveAttribute('href', 'https://github.com/asha/work/pull/1')
    expect(within(card).getByRole('link', { name: 'Scoring sheet (PDF)' })).toHaveAttribute('href', '/api/v1/take-homes/t1/score-sheet.pdf')
    fireEvent.pointerLeave(line.closest('.peek')!, { pointerType: 'mouse' })
    await waitFor(() => expect(asha.queryByRole('group')).not.toBeInTheDocument())

    fireEvent.focus(line)
    expect(await asha.findByRole('group')).toBeInTheDocument()
    fireEvent.keyDown(document, { key: 'Escape' })
    expect(asha.queryByRole('group')).not.toBeInTheDocument()
  })

  it('shows the AI interview by area with what our reviewers said, and what the résumé shows', async () => {
    const { asha } = await row()
    fireEvent.focus(asha.getByRole('link', { name: 'AI interview: 66 of 100' }))
    const ai = await asha.findByRole('group', { name: 'AI interview: Asha' })
    await waitFor(() => expect(ai).toHaveTextContent('Subject knowledge4/5'))
    for (const text of ['Taken, AI score 66 · ravi', 'Knows Spring.', 'Clear answers', 'Kafka', 'Ravi: Select for next round']) expect(ai).toHaveTextContent(text)
    fireEvent.focus(asha.getByRole('link', { name: /^Résumé/ }))
    const resume = await asha.findByRole('group', { name: 'Résumé: Asha' })
    await waitFor(() => expect(resume).toHaveTextContent('78% match with the opening'))
    for (const text of ['Kafka in production', 'MongoDB', 'Java, React']) expect(resume).toHaveTextContent(text)
  })

  it.each([[true], [false]])('shows notice and salary with a press; the salaries only to whoever may see them (%s)', async (seesPay) => {
    const { asha } = await row(seesPay)
    const show = asha.getByRole('button', { name: 'Notice and salary: show' })
    fireEvent.click(show)
    const card = await asha.findByRole('group', { name: 'Notice and salary: Asha' })
    await waitFor(() => expect(card).toHaveTextContent('Notice period30 daysFrom the AI interview'))
    if (seesPay) expect(card).toHaveTextContent('Current salary14 LPA')
    else expect(card).not.toHaveTextContent(/salary(?!: Asha)/i)
    fireEvent.click(show)
    expect(asha.queryByRole('group')).not.toBeInTheDocument()
  })

  it('says so when the details can’t be loaded', async () => {
    const { asha } = await row()
    vi.unstubAllGlobals()
    fakeFetch([])
    fireEvent.click(asha.getByRole('button', { name: 'Notice and salary: show' }))
    expect(await asha.findByRole('alert')).toHaveTextContent('No fake for GET')
  })
})
