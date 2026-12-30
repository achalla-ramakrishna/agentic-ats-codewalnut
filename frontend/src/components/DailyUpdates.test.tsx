import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { DailyUpdate, Reader, UpdateRow } from '../api/dailyUpdates'
import { fakeFetch } from '../test/fakeFetch'
import { DailyUpdates } from './DailyUpdates'

const asha: Reader = { id: 'r1', name: 'Asha', email: 'asha@codewalnut.test', cc: [], everyone: true }
const lotus: Reader = { id: 'r2', name: 'Lotus', email: 'lotus@agency.test', cc: ['asha@codewalnut.test'], everyone: false }
const row = (name: string, more: Partial<UpdateRow> = {}): UpdateRow => ({
  applicationId: `a-${name}`, name, phone: null, jobTitle: null, status: 'AI interview sent', next: 'Candidate: take the AI interview by 2 Jan', notes: '', ...more,
})
const update = (recipient: Reader, more: Partial<DailyUpdate> = {}): DailyUpdate => ({
  recipient, subject: `Update for ${recipient.name}`, intro: 'Where they stand.', closing: 'Thank you.', rows: [row('Mira'), row('Omar')],
  revision: 0, savedBy: null, savedAt: null, sentBy: null, sentAt: null, html: null, ...more,
})
const saved = (recipient: Reader, more: Partial<DailyUpdate> = {}) =>
  update(recipient, { revision: 3, savedBy: 'meera@codewalnut.test', savedAt: '2026-12-30T13:10:00Z', html: '<p>Hi Lotus</p>', ...more })

function open(updates: DailyUpdate[], more: { mayManage?: boolean; mailConnected?: boolean; routes?: Parameters<typeof fakeFetch>[0] } = {}) {
  const mock = fakeFetch([
    ...(more.routes ?? []),
    { path: '/daily-updates', body: { day: '2026-12-30', mailConnected: more.mailConnected ?? true, mayManage: more.mayManage ?? true, updates } },
  ])
  const onClose = vi.fn()
  const onSent = vi.fn()
  render(<DailyUpdates onClose={onClose} onSent={onSent} />)
  return { mock, onClose, onSent }
}
const calls = (mock: ReturnType<typeof fakeFetch>, method: string) =>
  mock.mock.calls.filter(([, init]) => (init as RequestInit | undefined)?.method === method) as [string, RequestInit][]
const type = (name: string, value: string) => fireEvent.change(screen.getByRole('textbox', { name }), { target: { value } })

describe('Daily updates by email (PIPE-68)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('sends only after the email was looked at and approved', async () => {
    const { mock, onSent } = open([update(asha), update(lotus)], {
      routes: [
        { method: 'PUT', path: '/daily-updates/r2', body: saved(lotus) },
        { method: 'POST', path: '/daily-updates/r2/send', body: saved(lotus, { sentAt: '2026-12-30T13:15:00Z', sentBy: 'meera@codewalnut.test' }) },
      ],
    })
    fireEvent.click(await screen.findByRole('button', { name: 'Lotus' }))
    expect(screen.getByText(/lotus@agency.test/)).toHaveTextContent('copy to asha@codewalnut.test')
    expect(screen.getByText('Hears only about the candidates they sent.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /send to/ })).not.toBeInTheDocument()

    type('Status: Mira', 'On hold')
    fireEvent.click(screen.getByRole('button', { name: 'Leave out: Omar' }))
    fireEvent.click(screen.getByRole('button', { name: 'See the email' }))
    const email = await screen.findByTitle('The email to Lotus')
    expect(email).toHaveAttribute('srcdoc', '<p>Hi Lotus</p>')
    expect(email).toHaveAttribute('sandbox', '')
    expect(JSON.parse(calls(mock, 'PUT')[0][1].body as string)).toEqual({
      subject: 'Update for Lotus', intro: 'Where they stand.', closing: 'Thank you.',
      rows: [{ applicationId: 'a-Mira', status: 'On hold', next: 'Candidate: take the AI interview by 2 Jan', notes: '' }],
    })
    expect(calls(mock, 'POST')).toHaveLength(0)

    fireEvent.click(screen.getByRole('button', { name: 'Approve and send to Lotus' }))
    expect(await screen.findByText('Sent at 6:45 PM by meera.')).toBeInTheDocument()
    expect(JSON.parse(calls(mock, 'POST')[0][1].body as string)).toEqual({ revision: 3 })
    expect(onSent).toHaveBeenCalledWith('The update went to Lotus.')
    expect(screen.queryByRole('button', { name: /send to/ })).not.toBeInTheDocument()
  })

  it('says why it was refused and keeps what was written', async () => {
    open([update(lotus)], { routes: [{ method: 'PUT', path: '/daily-updates/r2', status: 400, body: { error: 'This says something about pay. Take it out.' } }] })
    await screen.findByRole('textbox', { name: 'Notes: Mira' })
    type('Notes: Mira', 'Expects 20 LPA')
    fireEvent.click(screen.getByRole('button', { name: 'See the email' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('about pay')
    expect(screen.getByRole('textbox', { name: 'Notes: Mira' })).toHaveValue('Expects 20 LPA')
  })

  it('needs Gmail to send', async () => {
    open([update(lotus)], { mailConnected: false, routes: [{ method: 'PUT', path: '/daily-updates/r2', body: saved(lotus) }] })
    fireEvent.click(await screen.findByRole('button', { name: 'See the email' }))
    expect(await screen.findByRole('link', { name: 'Connect Google' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Approve and send to Lotus' })).toBeDisabled()
    fireEvent.click(screen.getByRole('button', { name: 'Change it' }))
    expect(screen.getByRole('textbox', { name: 'Subject' })).toBeInTheDocument()
  })

  it('adds a candidate the agency sent, and says when one is not theirs', async () => {
    const { mock } = open([update(lotus, { rows: [] })], {
      routes: [
        { path: '/candidates?', body: { rows: [{ applicationId: 'a-Lena', name: 'Lena', jobTitle: 'Java Developer' }], total: 1, page: 0, pages: 1, others: 0 } },
        { method: 'PUT', path: '/daily-updates/r2/candidates/a-Lena', body: row('Lena') },
        { method: 'DELETE', path: '/daily-updates/r2/candidates/a-Lena', status: 204, body: null },
      ],
    })
    expect(await screen.findByText(/No candidate is marked as sent by Lotus/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'See the email' })).toBeDisabled()
    type('Find a candidate to add', 'len')
    fireEvent.keyDown(screen.getByRole('textbox', { name: 'Find a candidate to add' }), { key: 'Enter' })
    fireEvent.click(await screen.findByRole('button', { name: 'Add Lena, Java Developer' }))
    const list = await screen.findByRole('list', { name: 'Candidates in this update' })
    expect(within(list).getByText('1. Lena')).toBeInTheDocument()
    fireEvent.click(within(list).getByRole('button', { name: 'Not theirs: Lena' }))
    await waitFor(() => expect(screen.queryByText('1. Lena')).not.toBeInTheDocument())
    expect(calls(mock, 'DELETE')).toHaveLength(1)
  })

  it('asks before what was changed is lost', async () => {
    const { mock, onClose } = open([update(asha)], { routes: [{ method: 'PUT', path: '/daily-updates/r1', body: saved(asha) }] })
    await screen.findByRole('textbox', { name: 'Closing' })
    type('Closing', 'See you tomorrow.')
    fireEvent.click(screen.getByRole('button', { name: 'Close' }))
    expect(onClose).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Save and close' }))
    await waitFor(() => expect(onClose).toHaveBeenCalled())
    expect(JSON.parse(calls(mock, 'PUT')[0][1].body as string).closing).toBe('See you tomorrow.')
  })

  it('lets an admin say who gets one, and nobody else', async () => {
    const { mock } = open([], { routes: [{ method: 'POST', path: '/daily-update-readers', status: 201, body: lotus }] })
    const form = await screen.findByRole('form', { name: 'Add someone who gets an update' })
    type('Name', 'Lotus')
    type('Email', 'lotus@agency.test')
    type('Copy to (optional, with a comma between them)', 'asha@codewalnut.test, ravi@codewalnut.test')
    fireEvent.click(within(form).getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(calls(mock, 'POST')).toHaveLength(1))
    expect(JSON.parse(calls(mock, 'POST')[0][1].body as string)).toEqual({
      name: 'Lotus', email: 'lotus@agency.test', cc: ['asha@codewalnut.test', 'ravi@codewalnut.test'], everyone: false,
    })
  })

  it('has nothing to set up for someone who is no admin', async () => {
    open([], { mayManage: false })
    expect(await screen.findByText('Nobody gets an update yet. Ask an admin to add someone.')).toBeInTheDocument()
    expect(screen.queryByRole('form')).not.toBeInTheDocument()
  })
})
