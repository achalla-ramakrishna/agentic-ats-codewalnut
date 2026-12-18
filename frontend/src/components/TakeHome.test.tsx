import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { TakeHome } from '../api/takeHome'
import { TakeHomeCandidatePage } from '../pages/TakeHomeCandidatePage'
import { fakeFetch } from '../test/fakeFetch'
import { SendTakeHome } from './SendTakeHome'
import { TakeHomeList } from './TakeHomeList'

const templates = [
  { key: 'GREENFIELD', title: 'Greenfield: build from a spec', repoUrl: 'https://github.com/CW-Codewalnut/codewalnut-catalog-greenfield', summary: 'Build it.', rubric: ['A'], stack: 'Java', timebox: '4–8 hours', handIn: ['PR'], defaultHours: 6 },
  { key: 'REPAIR', title: 'Repair: fix an existing app', repoUrl: 'https://github.com/CW-Codewalnut/codewalnut-catalog-repair', summary: 'Fix it.', rubric: ['B'], stack: 'Java', timebox: '4–8 hours', handIn: ['PR'], defaultHours: 6 },
]

const row = (over: Partial<TakeHome> = {}): TakeHome => ({
  id: 't1', applicationId: 'a1', jobId: 'j1', jobTitle: 'Senior Java', candidateName: 'Ravi Sample', template: 'REPAIR',
  templateTitle: 'Repair: fix an existing app', repoUrl: templates[1].repoUrl, revision: 'v1.0', effortHours: 4, dueAt: '2026-12-20T18:29:00Z',
  reviewerName: 'Dhaval', reviewerEmail: 'dhaval@x', status: 'SUBMITTED', statusLabel: 'Pull request handed in · to review',
  sentAt: '2026-12-15T10:00:00Z', openedAt: '2026-12-15T11:00:00Z', submittedAt: '2026-12-16T10:00:00Z',
  prUrl: 'https://github.com/ravi/repair/pull/1', candidateNotes: null, rubric: ['Diagnosis: real root causes', 'Regression tests'],
  scores: {}, reviewNotes: null, verdict: null, reviewedBy: null, reviewedAt: null, link: 'http://x/assignment/tok', canReview: true, ...over,
})

describe('Take-home coding assignments (ASMT-52)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('sends the Repair assignment with an effort cap, a deadline and a reviewer', async () => {
    const fetchMock = fakeFetch([
      { path: '/take-homes/templates', body: templates },
      { path: '/hands-on/interviewers', body: [{ name: 'Dhaval', email: 'dhaval@x' }] },
      { path: '/take-homes', method: 'POST', body: { sent: 2, skipped: [], message: 'Sent to 2 candidates.' } },
    ])
    const onDone = vi.fn()
    render(<SendTakeHome applicationIds={['a1', 'a2']} onDone={onDone} />)
    await screen.findByText('Repair: fix an existing app')
    await userEvent.clear(screen.getByRole('textbox', { name: 'Start from' }))
    await userEvent.type(screen.getByRole('textbox', { name: 'Start from' }), 'v1.0')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Reviewer' }), 'dhaval@x')
    await userEvent.type(screen.getByRole('textbox', { name: "Reviewer's GitHub usernames" }), 'dhaval-cw')
    await userEvent.click(screen.getByRole('button', { name: '💻 Send to 2 candidates' }))
    expect(onDone).toHaveBeenCalledWith('Sent to 2 candidates.')
    const call = fetchMock.mock.calls.find(([u, i]) => String(u).endsWith('/take-homes') && i?.method === 'POST')
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({
      applicationIds: ['a1', 'a2'], template: 'REPAIR', revision: 'v1.0', effortHours: 6, dueDays: 5,
      reviewerEmail: 'dhaval@x', reviewerGithub: 'dhaval-cw', email: true,
    })
  })

  it('lets the reviewer score the pull request', async () => {
    const fetchMock = fakeFetch([
      { path: '/take-homes/t1/review', method: 'POST', body: row({ status: 'REVIEWED' }) },
      { path: '/take-homes', body: [row()] },
    ])
    render(
      <MemoryRouter>
        <TakeHomeList />
      </MemoryRouter>,
    )
    expect(await screen.findByText('ravi/repair/pull/1')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '✅ Review' }))
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Score: Diagnosis' }), '4')
    await userEvent.click(screen.getByRole('button', { name: 'Hire' }))
    await userEvent.click(screen.getByRole('button', { name: 'Save review' }))
    expect(await screen.findByText(/Saved your review of Ravi Sample/)).toBeInTheDocument()
    const call = fetchMock.mock.calls.find(([u]) => String(u).endsWith('/take-homes/t1/review'))
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({ scores: { 'Diagnosis: real root causes': 4 }, notes: '', verdict: 'HIRE' })
  })

  it('shows the candidate the steps and takes their pull-request link', async () => {
    const page = { firstName: 'Ravi', jobTitle: 'Senior Java', title: 'Repair: fix an existing app', brief: 'Ten seeded issues.',
      repoUrl: templates[1].repoUrl, revision: 'v1.0', effortHours: 4, dueAt: '2026-12-20T18:29:00Z', reviewerGithub: 'dhaval-cw',
      status: 'OPENED', prUrl: null, notes: null, late: false }
    const fetchMock = fakeFetch([
      { path: '/public/assignment/tok', method: 'POST', body: { ...page, status: 'SUBMITTED', prUrl: 'https://github.com/ravi/repair/pull/1' } },
      { path: '/public/assignment/tok', body: page },
    ])
    render(
      <MemoryRouter initialEntries={['/assignment/tok']}>
        <Routes>
          <Route path="/assignment/:token" element={<TakeHomeCandidatePage />} />
        </Routes>
      </MemoryRouter>,
    )
    expect(await screen.findByText(/no more than 4 hours/)).toBeInTheDocument()
    expect(screen.getByText('dhaval-cw')).toBeInTheDocument()
    await userEvent.type(screen.getByRole('textbox', { name: 'Your pull request link' }), 'https://github.com/ravi/repair/pull/1')
    await userEvent.click(screen.getByRole('button', { name: 'Hand in' }))
    expect(await screen.findByText(/You can update it until it's reviewed/)).toBeInTheDocument()
    const call = fetchMock.mock.calls.find(([, i]) => i?.method === 'POST')
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({ prUrl: 'https://github.com/ravi/repair/pull/1', notes: '' })
  })
})
