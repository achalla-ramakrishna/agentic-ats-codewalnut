import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { Joining } from '../api/joining'
import { fakeFetch } from '../test/fakeFetch'
import { WillTheyJoin } from './WillTheyJoin'

const nothing: Joining = {
  availableFrom: null, noticePeriod: null, currentPay: null, expectedPay: null, otherOffers: null, goodToKnow: null, seesPay: true, savedBy: null, savedAt: null,
}
const said: Joining = {
  ...nothing,
  noticePeriod: { text: '30 days', from: 'AI interview', at: '2026-12-18T09:00:00Z' },
  currentPay: { text: '12 LPA', from: null, at: '2026-12-29T09:00:00Z' },
  savedBy: 'meera@codewalnut.test',
  savedAt: '2026-12-29T09:00:00Z',
}
const path = '/applications/a1/joining'
const sent = (mock: ReturnType<typeof fakeFetch>) =>
  mock.mock.calls.filter(([, init]) => (init as RequestInit | undefined)?.method === 'PUT').map(([, init]) => JSON.parse((init as RequestInit).body as string))
const part = (label: string) => within(screen.getByText(label).closest('div')!)

describe('Will they join? (CAND-13)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows what is known, where it was said, and what is still to ask', async () => {
    fakeFetch([{ path, body: said }])
    render(<WillTheyJoin applicationId="a1" canEdit />)
    expect(await screen.findByRole('region', { name: 'Will they join?' })).toBeInTheDocument()
    expect(await screen.findByText('30 days')).toBeInTheDocument()
    expect(part('Notice period').getByText('From the AI interview, 18 Dec')).toBeInTheDocument()
    expect(part('Current salary').getByText('12 LPA')).toBeInTheDocument()
    expect(part('Expected salary').getByText('Not known yet')).toBeInTheDocument()
    expect(screen.getByText('Written down by meera, 29 Dec')).toBeInTheDocument()
  })

  it('saves only what somebody typed; what was said elsewhere stays a hint', async () => {
    const mock = fakeFetch([
      { method: 'PUT', path, body: { ...said, expectedPay: { text: '18 LPA', from: null, at: '2026-12-30T09:00:00Z' } } },
      { path, body: said },
    ])
    render(<WillTheyJoin applicationId="a1" canEdit />)
    fireEvent.click(await screen.findByRole('button', { name: 'Change' }))
    const notice = await screen.findByRole('textbox', { name: 'Notice period' })
    expect(notice).toHaveValue('')
    expect(notice).toHaveAttribute('placeholder', '30 days (AI interview)')
    expect(screen.getByRole('textbox', { name: 'Current salary' })).toHaveValue('12 LPA')
    fireEvent.change(screen.getByRole('textbox', { name: 'Expected salary' }), { target: { value: '18 LPA' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('18 LPA')).toBeInTheDocument()
    expect(sent(mock)).toEqual([{ availableFrom: '', noticePeriod: '', currentPay: '12 LPA', expectedPay: '18 LPA', otherOffers: '', goodToKnow: '' }])
  })

  it('keeps what was typed when saving fails', async () => {
    fakeFetch([{ method: 'PUT', path, status: 400, body: { error: 'That is too long' } }, { path, body: nothing }])
    render(<WillTheyJoin applicationId="a1" canEdit />)
    fireEvent.click(await screen.findByRole('button', { name: 'Fill in' }))
    fireEvent.change(await screen.findByRole('textbox', { name: 'Other offers' }), { target: { value: 'One, until Friday' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('That is too long')
    expect(screen.getByRole('textbox', { name: 'Other offers' })).toHaveValue('One, until Friday')
  })

  it('has no salaries and nothing to change for someone who may not see pay', async () => {
    fakeFetch([{ path, body: { ...said, currentPay: null, seesPay: false } }])
    render(<WillTheyJoin applicationId="a1" canEdit={false} />)
    await waitFor(() => expect(screen.getByText('30 days')).toBeInTheDocument())
    expect(screen.queryByText(/salary/i)).not.toBeInTheDocument()
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })
})
