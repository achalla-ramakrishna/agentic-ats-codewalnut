import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fakeFetch } from '../test/fakeFetch'
import { HiringFlowList } from './HiringFlowList'

const counts = { CALL: 40, AI_INTERVIEW: 6, CODING: 2, IN_PERSON: 1, HR: 0 }
const asha = {
  applicationId: 'a1', name: 'Asha Sample', jobId: 'j1', jobTitle: 'Java Developer', fit: 82, step: 'AI interview · Taken (50)',
  waitingOn: 'You', next: 'IN_PERSON', lastActivity: null,
}
const ravi = { ...asha, applicationId: 'a2', name: 'Ravi Sample', fit: null, step: 'Coffee Chat · Sent', waitingOn: 'Candidate', next: null }
const row = { id: 'a1', jobId: 'j1', jobTitle: 'Java Developer', name: 'Asha Sample', email: 'asha@example.com', stage: 'SELECTED_FOR_INTERVIEW' }
const steps = [
  { key: 'CALL', label: '15 min call', state: 'SKIPPED', result: null, who: null, at: null, links: [] },
  { key: 'AI_INTERVIEW', label: 'AI interview', state: 'DONE', result: 'Taken', who: null, at: null, links: [] },
  { key: 'CODING', label: 'Coding assignment', state: 'NEXT', result: null, who: null, at: null, links: [] },
  { key: 'IN_PERSON', label: 'In person interview', state: 'NEXT', result: null, who: null, at: null, links: [] },
  { key: 'HR', label: 'HR round', state: 'NEXT', result: null, who: null, at: null, links: [] },
  { key: 'OFFER', label: 'Offer', state: 'NEXT', result: null, who: null, at: null, links: [] },
]

const list = (over: object) => ({ counts, coding: { sent: 719, handedIn: 53, toReview: 45 }, need: 'IN_PERSON', rows: [asha], total: 1, page: 0, pages: 1, ...over })

function show(onStarted = vi.fn()) {
  const fetch = fakeFetch([
    { path: '/hiring-flow?q=ravi', body: list({ need: null, rows: [ravi], counts: { CALL: 0, AI_INTERVIEW: 0, CODING: 0, IN_PERSON: 0, HR: 0 } }) },
    { path: '/hiring-flow?need=HR', body: list({ need: 'HR', rows: [], total: 0 }) },
    { path: '/hiring-flow', body: list({}) },
    { path: '/jobs', body: [{ id: 'j1', title: 'Java Developer', status: 'OPEN' }, { id: 'j2', title: 'Old opening', status: 'CLOSED' }] },
    { path: '/applications/a1/journey', body: { steps } },
    { method: 'POST', path: '/applications/a1/interviews', status: 201, body: {
      id: 'i1', startAt: '2027-01-15T05:30:00Z', endAt: '2027-01-15T06:15:00Z', timeZone: 'Asia/Kolkata', interviewers: [], status: 'SCHEDULED' } },
    { path: '/applications/a1', body: row },
    { path: '/google/status', body: { available: true, calendarConnected: true, mailConnected: true, redirectUri: 'x' } },
  ])
  render(
    <MemoryRouter>
      <HiringFlowList canMessage onStarted={onStarted} />
    </MemoryRouter>,
  )
  return fetch
}

describe('HiringFlowList (INT-54)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows who is ready for each step and books the next one in place', async () => {
    const started = vi.fn()
    const fetch = show(started)
    const people = await screen.findByRole('list', { name: 'Start the next step' })
    expect(await within(people).findByRole('link', { name: 'Asha Sample' })).toHaveAttribute('href', '/candidates/a1')
    expect(screen.getByRole('button', { name: '15 min call 40' })).toHaveAttribute('aria-pressed', 'false')
    expect(screen.getByRole('button', { name: 'In person interview 1' })).toHaveAttribute('aria-pressed', 'true')
    // ASMT-56: how the coding assignments stand, those sent by email included.
    expect(screen.getByText(/Coding assignments:/)).toHaveTextContent('Coding assignments: 719 sent · 53 handed in · 45 to review Review them')
    expect(screen.getByRole('link', { name: 'Review them' })).toHaveAttribute('href', '/coding-assignments')

    await userEvent.click(screen.getByRole('button', { name: 'Book interview: Asha Sample' }))
    const window = await screen.findByRole('dialog')
    await userEvent.type(await within(window).findByLabelText(/Interviewers/), 'priya@codewalnut.test')
    expect(fetch.mock.calls.some(([, init]) => init?.method === 'POST')).toBe(false) // nothing sent yet
    await userEvent.click(within(window).getByRole('button', { name: 'Schedule & send invite' }))
    expect(await screen.findByText(/Asha Sample: Booked for/)).toBeInTheDocument()
    expect(started).toHaveBeenCalled()
  })

  it('switches step, finds anyone, and offers no button while someone else has to act', async () => {
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'HR round 0' }))
    expect(await screen.findByText('Nobody is ready for this step yet.')).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Find a candidate'), 'ravi')
    // The chosen step stays in the question; the server ignores it for a search.
    await waitFor(() => expect(vi.mocked(fetch).mock.calls.some(([url]) => String(url).includes('q=ravi'))).toBe(true))
  })

  it('opens the whole flow for one candidate', async () => {
    show()
    await userEvent.click(await screen.findByRole('button', { name: 'All steps for Asha Sample' }))
    const all = await screen.findByRole('list', { name: 'Hiring steps' })
    expect(within(all).getByRole('button', { name: 'Send assignment' })).toBeInTheDocument()
    expect(within(all).getByRole('button', { name: 'Arrange the call' })).toBeInTheDocument()
    expect(within(all).getByText('HR makes it once the HR round is accepted; Finance approves it.')).toBeInTheDocument()
  })

  it('says who has to act when a search finds someone who is waiting', async () => {
    show()
    await screen.findByRole('link', { name: 'Asha Sample' })
    await userEvent.type(screen.getByLabelText('Find a candidate'), 'ravi')
    expect(await screen.findByText(/waiting on Candidate/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /: Ravi Sample$/ })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: '15 min call 40' })).toBeInTheDocument() // still everyone, not just whom it found
  })
})
