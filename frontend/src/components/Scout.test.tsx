import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Link, MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Me } from '../api/types'
import type { ProgressPerson } from '../api/tracker'
import { App } from '../App'
import { AuthProvider } from '../auth/AuthContext'
import { fakeFetch, type FakeRoute } from '../test/fakeFetch'

const asha: ProgressPerson = {
  applicationId: 'a1', name: 'Asha Rao', phone: null, jobTitle: 'Java Developer', status: '15 min call done', tone: 'WAIT', starts: null, what: [], outcome: null,
  next: ['You: book the in person interview'], step: 'IN_PERSON', feedback: null, note: null, jobId: 'j1', actions: [], reject: true, turn: 'US', late: false, distance: 2, asked: false, score: 88,
  passed: [], since: '2026-12-30T09:30:00Z', glance: { steps: [], background: null, fits: [], risks: [], joins: null, best: 0, resume: null },
}
const progress = (...people: ProgressPerson[]) => ({
  day: '2026-12-31', calls: 0, aiInterviews: 0, handedIn: 0, assignmentsSent: 0, rejected: 0,
  waiting: { total: 0, people: [] }, others: { total: 0, people: [] }, closest: { total: people.length, people },
})
const card = { id: 'x1', type: 'SEND_ASSIGNMENT', applicationId: 'a1', jobId: 'j1', candidateName: 'Asha Rao', jobTitle: 'Java Developer', params: {},
  summary: 'Email Asha Rao the coding assignment', status: 'PENDING', result: null, doneBy: null, doneAt: null }
const chat = (action: object = card) => ({
  id: 'c1', title: 't', updatedAt: '', messages: [{ role: 'user', text: 'send Asha the assignment', at: '' }, { role: 'assistant', text: 'I prepared the assignment.', at: '', actions: [action] }],
})
const recruiter: Me = {
  id: 'u1', email: 'recruiter@codewalnut.test', name: 'Priya Nair', roles: ['RECRUITER'], capabilities: ['VIEW_DASHBOARD', 'VIEW_CANDIDATES', 'MANAGE_JOBS'],
  navigation: [
    { key: 'dashboard', label: 'Home', path: '/', module: 'HIRING' },
    { key: 'candidates', label: 'Candidates', path: '/candidates', module: 'HIRING' },
  ],
}

function open(more: FakeRoute[] = [], { me = recruiter, path = '/', available = true, people = [{ ...asha, applicationId: 'a2', name: 'Omar', distance: 5 }, asha] } = {}) {
  const mock = fakeFetch([
    ...more,
    { path: '/auth/session', body: { type: 'STAFF' } },
    { path: '/me', body: me },
    { path: '/ask/status', body: { available, suggestions: [] } },
    { path: '/ask/conversations', body: [] },
    { path: '/home/progress', body: progress(...people) },
    { path: '/home/start-of-day', body: { closest: { total: 0, people: [] }, fresh: { total: 0, people: [] }, contacted: 0 } },
    { path: '/home', body: { groups: [] } },
    { path: '/dashboard', body: { openJobs: [] } },
    { path: '/jobs', body: [] },
    { path: '/candidates', body: { rows: [], total: 0, page: 0, pages: 0, others: 0 } },
  ])
  render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <App />
      </AuthProvider>
      <Routes>
        <Route path="*" element={<Link to="/ask">Go to all chats</Link>} />
      </Routes>
    </MemoryRouter>,
  )
  return mock
}
const scout = () => screen.getByRole('region', { name: 'Scout' })
const openScout = async () => userEvent.click(await screen.findByRole('button', { name: 'Scout' }))
const box = async () => {
  const input = within(scout()).getByRole('textbox', { name: 'Tell Scout' })
  await waitFor(() => expect(within(scout()).getByRole('button', { name: 'Who should I call first?' })).toBeInTheDocument())
  return input
}
const posts = (mock: ReturnType<typeof open>) => mock.mock.calls.filter(([url, init]) => init?.method === 'POST' && String(url).includes('/ask')).map(([url]) => String(url))

describe('Scout at the bottom right (ASK-14)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    sessionStorage.clear()
  })

  it('starts small, opens, says who to start with without asking the AI, and gets small again', async () => {
    const mock = open()
    await openScout()
    await waitFor(() => expect(scout()).toHaveTextContent(/Good (morning|afternoon|evening), Priya\. 2 people need you\. Start with Asha Rao, the closest to an offer\. Book the in person interview\./))
    expect(within(scout()).getByRole('link', { name: 'Asha Rao' })).toHaveAttribute('href', '/candidates/a1')
    expect(screen.queryByRole('button', { name: 'Scout' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Make Scout small' }))
    expect(screen.queryByRole('region', { name: 'Scout' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Scout' })).toBeInTheDocument()
    expect(posts(mock)).toEqual([])
  })

  it('is on every page and keeps the chat when another page opens', async () => {
    open([{ method: 'POST', path: '/ask', body: chat() }])
    await openScout()
    await userEvent.type(await box(), 'send Asha the assignment{Enter}')
    expect(await within(scout()).findByText('I prepared the assignment.')).toBeInTheDocument()
    await userEvent.click(within(screen.getByRole('navigation', { name: 'Main' })).getByRole('link', { name: 'Candidates' }))
    expect(await screen.findByRole('heading', { name: 'Candidates' })).toBeInTheDocument()
    expect(within(scout()).getByText('I prepared the assignment.')).toBeInTheDocument()
    // The page with all chats is the same chat, larger.
    await userEvent.click(screen.getByRole('link', { name: 'Go to all chats' }))
    await waitFor(() => expect(document.querySelector('.scout-panel')).toBeNull())
  })

  it('does what it prepared only after the click, then the lists on the page load again', async () => {
    const mock = open([
      { method: 'POST', path: '/ask/conversations/c1/actions/x1', body: { conversation: chat({ ...card, status: 'DONE', result: 'Sent' }), whatsappLink: null } },
      { method: 'POST', path: '/ask', body: chat() },
    ])
    const loads = () => mock.mock.calls.filter(([url]) => String(url).endsWith('/home/progress')).length
    await openScout()
    await userEvent.type(await box(), 'send Asha the assignment{Enter}')
    expect(await within(scout()).findByText('Email Asha Rao the coding assignment')).toBeInTheDocument()
    expect(posts(mock)).toEqual(['/api/v1/ask'])
    const before = loads()
    await userEvent.click(within(scout()).getByRole('button', { name: 'Do it' }))
    await waitFor(() => expect(loads()).toBeGreaterThan(before))
    expect(posts(mock)).toEqual(['/api/v1/ask', '/api/v1/ask/conversations/c1/actions/x1'])
  })

  it('is as it was after a reload, such as after connecting Google', async () => {
    sessionStorage.setItem('ats.scout', JSON.stringify({ open: true, chatId: 'c1' }))
    open([{ path: '/ask/conversations/c1', body: chat() }])
    expect(await screen.findByText('I prepared the assignment.')).toBeInTheDocument()
    await userEvent.click(within(scout()).getByRole('button', { name: 'New chat' }))
    expect(screen.queryByText('I prepared the assignment.')).not.toBeInTheDocument()
    expect(JSON.parse(sessionStorage.getItem('ats.scout')!)).toEqual({ open: true, chatId: null })
  })

  it('goes on working while it is small, and says when it has answered', async () => {
    let answer: (r: Response) => void = () => undefined
    const mock = open()
    const others = mock.getMockImplementation()!
    mock.mockImplementation((url, init) => (init?.method === 'POST' ? new Promise<Response>((r) => (answer = r)) : others(url, init)))
    await openScout()
    await userEvent.type(await box(), 'who first?{Enter}')
    await userEvent.click(screen.getByRole('button', { name: 'Make Scout small' }))
    expect(screen.getByRole('button', { name: 'Scout is working…' })).toBeInTheDocument()
    answer(new Response(JSON.stringify(chat()), { status: 200, headers: { 'Content-Type': 'application/json' } }))
    await userEvent.click(await screen.findByRole('button', { name: 'Scout has answered' }))
    expect(within(scout()).getByText('I prepared the assignment.')).toBeInTheDocument()
  })

  it('keeps the words when it can’t answer', async () => {
    open([{ method: 'POST', path: '/ask', status: 502, body: { error: 'Scout is busy right now.' } }])
    await openScout()
    await userEvent.type(await box(), 'and Omar{Enter}')
    expect(await within(scout()).findByRole('alert')).toHaveTextContent('Scout is busy right now.')
    expect(within(scout()).getByRole('textbox', { name: 'Tell Scout' })).toHaveValue('and Omar')
  })

  it('still says who to start with when the AI is off', async () => {
    open([], { available: false, people: [asha] })
    await openScout()
    expect(await within(scout()).findByText(/the AI key needs to be set up/)).toBeInTheDocument()
    await waitFor(() => expect(scout()).toHaveTextContent('1 person needs you. Start with Asha Rao'))
    expect(within(scout()).queryByRole('textbox')).not.toBeInTheDocument()
  })

  it('isn’t there for someone who can’t ask', async () => {
    open([], { me: { ...recruiter, capabilities: ['VIEW_CANDIDATES'] }, path: '/candidates' })
    expect(await screen.findByRole('heading', { name: 'Candidates' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Scout' })).not.toBeInTheDocument()
  })
})
