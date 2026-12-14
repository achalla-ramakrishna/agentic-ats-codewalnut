import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { SendCoffeeChat } from './SendCoffeeChat'

describe('☕ Send Coffee Chat (AINT-34)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('lists who hasn’t taken an AI interview, ticks the first N with an email and sends', async () => {
    const people = [
      { applicationId: 'a1', candidateName: 'Arjun', stage: 'SOURCED', hasEmail: true, note: 'Never sent an AI interview' },
      { applicationId: 'a2', candidateName: 'Bina', stage: 'SOURCED', hasEmail: false, note: 'Never sent an AI interview' },
      { applicationId: 'a3', candidateName: 'Chitra', stage: 'SOURCED', hasEmail: true, note: 'AI interview expired without being taken' },
      { applicationId: 'a4', candidateName: 'Dev', stage: 'SOURCED', hasEmail: true, note: 'AI interview sent, not taken yet' },
    ]
    const fetchMock = fakeFetch([
      { path: '/jobs/j1/ai-interviews/not-taken', body: people },
      { path: '/jobs', body: [{ id: 'j1', title: 'Java Full Stack Developer', status: 'OPEN' }, { id: 'j2', title: 'Old role', status: 'CLOSED' }] },
      { path: '/ai-interviews/coffee-chats', method: 'POST', body: { sent: ['i1', 'i3'], skipped: [] } },
    ])
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    const onSent = vi.fn()
    render(<SendCoffeeChat initialJob="j1" onSent={onSent} onClose={() => {}} />)
    expect(await screen.findByText(/4 haven’t taken one \(3 with an email\)/)).toBeInTheDocument()
    expect(screen.queryByRole('option', { name: 'Old role' })).not.toBeInTheDocument()
    expect(screen.getByRole('checkbox', { name: 'Tick Bina' })).toBeDisabled()

    const howMany = screen.getByRole('spinbutton', { name: 'How many' })
    await userEvent.clear(howMany)
    await userEvent.type(howMany, '2')
    await userEvent.click(screen.getByRole('button', { name: 'Tick' }))
    expect(screen.getByRole('checkbox', { name: 'Tick Arjun' })).toBeChecked()
    expect(screen.getByRole('checkbox', { name: 'Tick Chitra' })).toBeChecked()
    expect(screen.getByRole('checkbox', { name: 'Tick Dev' })).not.toBeChecked()

    await userEvent.click(screen.getByRole('button', { name: '☕ Send Coffee Chat (2)' }))
    expect(await screen.findByText('Sent the AI Coffee Chat to 2.')).toBeInTheDocument()
    const post = fetchMock.mock.calls.find(([u, i]) => String(u).includes('/coffee-chats') && i?.method === 'POST')
    expect(JSON.parse(String(post?.[1]?.body))).toEqual({ applicationIds: ['a1', 'a3'], dueDays: 2, sendEmail: true })
    expect(onSent).toHaveBeenCalled()
  })
})
