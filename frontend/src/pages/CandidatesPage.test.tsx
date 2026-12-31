import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch, type FakeRoute } from '../test/fakeFetch'

const team = (capabilities: string[]) => ({
  id: 'u1', email: 'recruiter@codewalnut.test', name: 'Dev Recruiter', roles: ['RECRUITER'], capabilities,
  navigation: [{ key: 'candidates', label: 'Candidates', path: '/candidates', module: 'HIRING', parent: null }],
})
const recruiter = team(['VIEW_DASHBOARD', 'VIEW_CANDIDATES', 'MANAGE_JOBS'])
const asha = {
  applicationId: 'a1', name: 'Asha Example', jobId: 'j1', jobTitle: 'React Developer', clientName: 'Acme',
  happening: 'Step 3 - Coding assignment: handed in, waiting for review', waitingOn: 'Reviewer', turn: 'US', score: 88, scoreOf: 100, lastContact: null,
}
const list = (rows: object[], more = {}) => ({ rows, total: rows.length, page: 0, pages: 1, others: 0, ...more })
const chat = {
  id: 'c1', title: 'Who is waiting?', updatedAt: '2026-12-29T10:00:00Z',
  messages: [
    { role: 'user', text: 'Who is waiting?', at: '2026-12-29T10:00:00Z' },
    { role: 'assistant', text: '**One** is waiting: [Asha](/candidates/a1)', at: '2026-12-29T10:00:05Z' },
  ],
}

function open(routes: FakeRoute[], at = '/candidates', me: object = recruiter) {
  const mock = fakeFetch([
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: me },
    { path: '/jobs', body: [{ id: 'j2', title: 'Old Role', status: 'CLOSED' }, { id: 'j1', title: 'React Developer', status: 'OPEN' }] },
    ...routes,
    { path: '/ask/status', body: { available: true, suggestions: [] } },
    { path: '/candidates?', body: list([asha]) },
  ])
  render(
    <MemoryRouter initialEntries={[at]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  )
  return mock
}
const asked = (mock: ReturnType<typeof fakeFetch>) =>
  mock.mock.calls.map(([url]) => String(url)).filter((u) => u.includes('/candidates?')).map((u) => Object.fromEntries(new URLSearchParams(u.split('?')[1])))
const sent = (mock: ReturnType<typeof fakeFetch>, path: string) =>
  mock.mock.calls.filter(([url, init]) => String(url).endsWith(path) && init?.method === 'POST').map(([, init]) => JSON.parse(String(init?.body)))

describe('CandidatesPage (PIPE-55, PIPE-62)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('says what is happening with each person and links to their page', async () => {
    open([])
    const row = (await screen.findByRole('link', { name: 'Asha Example' })).closest('tr')!
    expect(within(row).getByRole('link', { name: 'Asha Example' })).toHaveAttribute('href', '/candidates/a1')
    expect(within(row).getByText('Step 3 - Coding assignment: handed in, waiting for review')).toBeInTheDocument()
    expect(within(row).getByRole('cell', { name: '88' })).toBeInTheDocument()
    expect(within(row).getByRole('cell', { name: 'Not yet' })).toBeInTheDocument()
    expect(screen.getByText('1 candidate')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Clear filters' })).not.toBeInTheDocument()
  })

  it('filters add up, stay in the address and can be cleared', async () => {
    const mock = open([], '/candidates?waitingOn=US')
    await userEvent.selectOptions(await screen.findByLabelText('Step'), 'Step 3 - Coding assignment')
    await userEvent.selectOptions(screen.getByLabelText('Coding score'), '80 or more')
    await waitFor(() => expect(asked(mock).at(-1)).toEqual({ step: 'CODING', waitingOn: 'US', status: 'ACTIVE', minScore: '80', page: '0' }))
    expect(within(screen.getByLabelText('Opening')).getAllByRole('option').map((o) => o.textContent)).toEqual(['All openings', 'React Developer', 'Old Role (closed)'])
    await userEvent.click(screen.getByRole('button', { name: 'Clear filters' }))
    await waitFor(() => expect(asked(mock).at(-1)).toEqual({ status: 'ACTIVE', page: '0' }))
  })

  it('goes through the pages, and starts at the first again after a search', async () => {
    const mock = open([{ path: '/candidates?', body: list([asha], { total: 73, pages: 2 }) }])
    expect(await screen.findByText('73 candidates')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Next ›' }))
    await waitFor(() => expect(asked(mock).at(-1)?.page).toBe('1'))
    await userEvent.type(screen.getByLabelText('Search or ask'), 'asha')
    await waitFor(() => expect(asked(mock).at(-1)).toEqual({ q: 'asha', status: 'ACTIVE', page: '0' }))
  })

  it('says when the filters leave someone out, and shows them', async () => {
    const mock = open([{ path: '/candidates?', body: list([], { others: 1 }) }], '/candidates?q=ravi')
    await userEvent.click(await screen.findByRole('button', { name: 'Show it' }))
    await waitFor(() => expect(asked(mock).at(-1)).toEqual({ q: 'ravi', status: 'ANY', page: '0' }))
  })

  it('hides scores from people who may not see them', async () => {
    open([{ path: '/candidates?', body: list([{ ...asha, score: null, scoreOf: null }]) }], '/candidates', team(['VIEW_CANDIDATES']))
    await screen.findByRole('link', { name: 'Asha Example' })
    expect(screen.queryByLabelText('Coding score')).not.toBeInTheDocument()
    expect(screen.queryByRole('columnheader', { name: 'Coding score' })).not.toBeInTheDocument()
  })
})

describe('Ask Scout on Candidates (ASK-10, ASK-14)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('asks only when told to, never searches for a question, and Scout answers in its own chat', async () => {
    const mock = open([{ method: 'POST', path: '/ask', body: chat }])
    await userEvent.type(await screen.findByLabelText('Search or ask'), 'Who is waiting?')
    await new Promise((r) => setTimeout(r, 400))
    expect(asked(mock).every((a) => !('q' in a))).toBe(true)
    expect(sent(mock, '/ask')).toEqual([])
    await userEvent.click(screen.getByRole('button', { name: '🧭 Ask Scout' }))
    const scout = screen.getByRole('region', { name: 'Scout' })
    expect(await within(scout).findByRole('link', { name: 'Asha' })).toHaveAttribute('href', '/candidates/a1')
    expect(sent(mock, '/ask')).toEqual([{ question: 'Who is waiting?', conversationId: null }])
    expect(screen.getByLabelText('Search or ask')).toHaveValue('')
    expect(screen.getByRole('link', { name: 'Asha Example' })).toBeInTheDocument()

    // The next question goes on from this answer.
    await userEvent.type(screen.getByLabelText('Search or ask'), 'And since when?{Enter}')
    await waitFor(() => expect(sent(mock, '/ask').at(-1)).toEqual({ question: 'And since when?', conversationId: 'c1' }))
  })

  it('opens an answer from an older link in the same chat', async () => {
    open([{ path: '/ask/conversations/c1', body: chat }], '/candidates?chat=c1')
    expect(await within(await screen.findByRole('region', { name: 'Scout' })).findByRole('link', { name: 'Asha' })).toBeInTheDocument()
  })

  it('still searches when Scout is off', async () => {
    const mock = open([{ path: '/ask/status', body: { available: false, suggestions: [] } }])
    await userEvent.type(await screen.findByLabelText('Search or ask'), 'Who is waiting?{Enter}')
    expect(screen.getByText(/Scout isn't switched on yet/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '🧭 Ask Scout' })).toBeDisabled()
    expect(sent(mock, '/ask')).toEqual([])
  })

  it('opens an answer a colleague shared', async () => {
    open([{ path: '/shared-answers/s1', body: { id: 's1', question: 'Who is ready?', answer: 'Asha is.', sharedBy: 'Dev Admin', sharedAt: '2026-12-29T10:00:00Z' } }], '/candidates?answer=s1')
    const card = await screen.findByRole('region', { name: 'Shared answer' })
    expect(card).toHaveTextContent('Shared by Dev Admin')
    await userEvent.click(within(card).getByRole('button', { name: 'Close' }))
    expect(screen.queryByRole('region', { name: 'Shared answer' })).not.toBeInTheDocument()
  })
})

describe('PDF and sharing (PIPE-63, PIPE-64)', () => {
  afterEach(() => vi.unstubAllGlobals())
  const people = { people: [{ email: 'admin@codewalnut.test', name: 'Dev Admin' }, { email: 'lead@codewalnut.test', name: 'Dev Lead' }], mailConnected: true }

  it('shares the list as searched with the colleagues who are ticked', async () => {
    const mock = open(
      [
        { path: '/candidates/colleagues', body: people },
        { method: 'POST', path: '/candidates/share', body: { sent: ['admin@codewalnut.test'], notSent: [] } },
      ],
      '/candidates?step=CODING',
    )
    await userEvent.click(await screen.findByRole('button', { name: 'Share' }))
    const dialog = await screen.findByRole('dialog', { name: 'Share this list' })
    expect(await within(dialog).findByLabelText('Dev Lead')).not.toBeChecked()
    expect(within(dialog).getByRole('button', { name: 'Send' })).toBeDisabled()
    await userEvent.click(within(dialog).getByLabelText('Dev Admin'))
    await userEvent.click(within(dialog).getByRole('button', { name: 'Send' }))
    expect(await within(dialog).findByText('Sent to Dev Admin.')).toBeInTheDocument()
    expect(sent(mock, '/candidates/share')).toEqual([{ view: { kind: 'LIST', search: { step: 'CODING', status: 'ACTIVE' } }, to: ['admin@codewalnut.test'] }])
  })

  it('asks to connect Google first when the email cannot go', async () => {
    open([{ path: '/candidates/colleagues', body: { ...people, mailConnected: false } }])
    await userEvent.click(await screen.findByRole('button', { name: 'Share' }))
    const dialog = await screen.findByRole('dialog')
    expect(await within(dialog).findByRole('link', { name: 'Connect Google' })).toHaveAttribute('href', '/api/v1/google/connect?returnTo=%2F')
    await userEvent.click(within(dialog).getByLabelText('Dev Admin'))
    expect(within(dialog).getByRole('button', { name: 'Send' })).toBeDisabled()
  })

  it('says why a PDF could not be made', async () => {
    open([{ method: 'POST', path: '/candidates/pdf', status: 500, body: { error: 'Something went wrong' } }])
    await userEvent.click(await screen.findByRole('button', { name: 'Download PDF' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong')
  })
})
