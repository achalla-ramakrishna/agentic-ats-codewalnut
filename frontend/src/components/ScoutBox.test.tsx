import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { ProgressPerson } from '../api/tracker'
import { fakeFetch, type FakeRoute } from '../test/fakeFetch'
import { ScoutBox } from './ScoutBox'

const asha: ProgressPerson = {
  applicationId: 'a1', name: 'Asha Rao', phone: null, jobTitle: 'Java Developer', status: '15 min call done', tone: 'WAIT', starts: null, what: [], outcome: null,
  next: ['You: book the in person interview'], step: 'IN_PERSON', feedback: null, note: null, jobId: 'j1', actions: [], reject: true, turn: 'US', distance: 2, asked: false, score: 88,
  since: '2026-12-30T09:30:00Z',
}
const card = { id: 'x1', type: 'SEND_ASSIGNMENT', applicationId: 'a1', jobId: 'j1', candidateName: 'Asha Rao', jobTitle: 'Java Developer', params: {},
  summary: 'Email Asha Rao the coding assignment', status: 'PENDING', result: null, doneBy: null, doneAt: null }
const chat = (action: object = card, text = 'I prepared the assignment.') => ({
  id: 'c1', title: 't', updatedAt: '', messages: [{ role: 'user', text: 'send Asha the assignment', at: '' }, { role: 'assistant', text, at: '', actions: [action] }],
})

function open(more: FakeRoute[] = [], needs: ProgressPerson[] | null = [asha, { ...asha, applicationId: 'a2', name: 'Omar' }], available = true, path = '/') {
  const mock = fakeFetch([...more, { path: '/ask/status', body: { available, suggestions: [] } }])
  const onDone = vi.fn()
  render(
    <MemoryRouter initialEntries={[path]}>
      <ScoutBox name="Priya Nair" needs={needs} onDone={onDone} />
    </MemoryRouter>,
  )
  return { mock, onDone }
}

describe('Scout on Home (ASK-11)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('says who to start with, without asking the AI', async () => {
    const { mock } = open()
    const box = screen.getByRole('region', { name: 'Scout' })
    expect(box).toHaveTextContent(/Good (morning|afternoon|evening), Priya\. 2 people need you\. Start with Asha Rao, the closest to an offer\. Book the in person interview\./)
    expect(screen.getByRole('link', { name: 'Asha Rao' })).toHaveAttribute('href', '/candidates/a1')
    await waitFor(() => expect(screen.getByRole('button', { name: 'Who should I call first?' })).toBeEnabled())
    expect(mock.mock.calls.every(([, init]) => (init?.method ?? 'GET') === 'GET')).toBe(true)
  })

  it('prepares what it is told and does it only after the click, then the rest of Home catches up', async () => {
    const { mock, onDone } = open([
      { method: 'POST', path: '/ask/conversations/c1/actions/x1', body: { conversation: chat({ ...card, status: 'DONE', result: 'Sent' }), whatsappLink: null } },
      { method: 'POST', path: '/ask', body: chat() },
    ])
    await waitFor(() => expect(screen.getByRole('button', { name: 'Who should I call first?' })).toBeEnabled())
    await userEvent.type(screen.getByRole('textbox', { name: 'Tell Scout' }), 'send Asha the assignment{Enter}')
    expect(await screen.findByText('Email Asha Rao the coding assignment')).toBeInTheDocument()
    expect(onDone).not.toHaveBeenCalled()
    await userEvent.click(screen.getByRole('button', { name: 'Do it' }))
    await waitFor(() => expect(onDone).toHaveBeenCalledTimes(1))
    expect(mock.mock.calls.filter(([, init]) => init?.method === 'POST').map(([url]) => String(url))).toEqual(['/api/v1/ask', '/api/v1/ask/conversations/c1/actions/x1'])
  })

  it('opens the same answer again after connecting Google, and keeps the words when it fails', async () => {
    open([{ path: '/ask/conversations/c1', body: chat() }, { method: 'POST', path: '/ask', status: 502, body: { error: 'Scout is busy right now.' } }], [], true, '/?scout=c1')
    expect(await screen.findByText('I prepared the assignment.')).toBeInTheDocument()
    expect(screen.getByText(/Nobody waits for you right now/)).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('textbox', { name: 'Tell Scout' })).toBeEnabled())
    await userEvent.type(screen.getByRole('textbox', { name: 'Tell Scout' }), 'and Omar')
    await userEvent.click(screen.getByRole('button', { name: 'Tell Scout' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Scout is busy right now.')
    expect(screen.getByRole('textbox', { name: 'Tell Scout' })).toHaveValue('and Omar')
  })

  it('still says who to start with when the AI is off', async () => {
    open([], [asha], false)
    expect(await screen.findByText(/the AI key needs to be set up/)).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Scout' })).toHaveTextContent('1 person needs you. Start with Asha Rao')
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
  })
})
