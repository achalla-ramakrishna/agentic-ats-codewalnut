import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { InterviewRequest } from '../api/interviewRequests'
import { InterviewRequestCard } from './InterviewRequestCard'
import { InterviewWindowPage } from '../pages/InterviewWindowPage'
import { fakeFetch } from '../test/fakeFetch'
import { RequestInterview } from './RequestInterview'

const request = (over: Partial<InterviewRequest> = {}): InterviewRequest => ({
  id: 'r1', applicationId: 'a1', jobId: 'j1', jobTitle: 'Java Developer', candidateName: 'Asha Sample', candidateEmail: 'asha@x',
  aiScore: 78, aiReviewId: 'i1', status: 'WINDOWS_GIVEN', statusLabel: 'Candidate gave times · pick one',
  interviewers: [{ name: 'Kaiser', email: 'kaiser@x' }], scheduler: { name: 'Angel', email: 'angel@x' }, durationMinutes: 60,
  windows: [{ date: '2026-12-18', from: '15:00:00', to: '17:00:00' }], candidateNote: 'After 3 pm is best', windowsAt: '2026-12-15T10:00:00Z',
  scheduledAt: null, meetLink: null, candidateLink: 'http://x/interview-window/t1', createdAt: '2026-12-15T09:00:00Z',
  createdBy: 'me@x', canSchedule: true, ...over,
})

describe('Personal interview requests (PIPE-40)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('sends the ticked candidates to the chosen interviewers with a template and a scheduler', async () => {
    const fetchMock = fakeFetch([
      { path: '/hands-on/interviewers', body: [{ name: 'Angel', email: 'angel@x' }, { name: 'Kaiser', email: 'kaiser@x' }] },
      { path: '/interviewers', body: [{ name: 'Kaiser', email: 'kaiser@x', skills: ['Java'], matches: [], upcoming: 0 }] },
      { path: '/interview-requests', method: 'POST', body: { created: 2, skipped: [], message: 'Asked 2 candidates for their time windows.' } },
    ])
    const onDone = vi.fn()
    render(<RequestInterview applicationIds={['a1', 'a2']} jobTitle="Java Developer" onDone={onDone} />)
    expect(screen.getByRole('textbox', { name: 'Subject' })).toHaveValue('In person interview: 2 candidates for Java Developer')
    expect(screen.getByRole('combobox', { name: 'Length' })).toHaveValue('45')
    await screen.findAllByRole('option', { name: /Kaiser/ })
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Interviewer 1' }), 'kaiser@x')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Scheduler' }), 'angel@x')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Round' }), 'hr')
    await userEvent.click(screen.getByRole('button', { name: '🤝 Send to 1 interviewer' }))
    expect(onDone).toHaveBeenCalledWith('Asked 2 candidates for their time windows.')
    const sent = fetchMock.mock.calls.find(([u, i]) => String(u).endsWith('/interview-requests') && i?.method === 'POST')
    expect(JSON.parse(String(sent?.[1]?.body))).toMatchObject({
      applicationIds: ['a1', 'a2'], interviewerEmails: ['kaiser@x'], schedulerEmail: 'angel@x', durationMinutes: 30, round: 'HR',
      subject: 'HR round: 2 candidates for Java Developer',
    })
  })

  it('lets an interviewer schedule the Meet inside the candidate’s window', async () => {
    const fetchMock = fakeFetch([
      { path: '/interview-requests/r1/schedule', method: 'POST', body: request({ status: 'SCHEDULED' }) },
    ])
    const onChange = vi.fn()
    render(
      <MemoryRouter>
        <InterviewRequestCard r={request()} onChange={onChange} />
      </MemoryRouter>,
    )
    expect(screen.getByText(/After 3 pm is best/)).toBeInTheDocument()
    expect(screen.getByLabelText('Interview time for Asha Sample')).toHaveValue('2026-12-18T15:00')
    await userEvent.click(screen.getByRole('button', { name: '📅 Schedule Google Meet' }))
    await vi.waitFor(() => expect(onChange).toHaveBeenCalledWith(expect.stringContaining('Scheduled Asha Sample')))
    const call = fetchMock.mock.calls.find(([u]) => String(u).endsWith('/interview-requests/r1/schedule'))
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({ startsAt: '2026-12-18T15:00' })
  })

  it('takes the candidate’s time windows from their link', async () => {
    const page = { firstName: 'Asha', jobTitle: 'Java Developer', durationMinutes: 60, status: 'WAITING', windows: [], note: null,
      scheduledAt: null, meetLink: null }
    const fetchMock = fakeFetch([
      { path: '/public/interview-window/t1', method: 'POST', body: { ...page, status: 'WINDOWS_GIVEN', windows: [{ date: '2030-01-02', from: '10:00:00', to: '13:00:00' }] } },
      { path: '/public/interview-window/t1', body: page },
    ])
    render(
      <MemoryRouter initialEntries={['/interview-window/t1']}>
        <Routes>
          <Route path="/interview-window/:token" element={<InterviewWindowPage />} />
        </Routes>
      </MemoryRouter>,
    )
    expect(await screen.findByText(/Hi Asha/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Send my times' })).toBeDisabled()
    await userEvent.type(screen.getByLabelText('Day 1'), '2030-01-02')
    await userEvent.click(screen.getByRole('button', { name: 'Send my times' }))
    expect(await screen.findByText(/We have your times/)).toBeInTheDocument()
    const call = fetchMock.mock.calls.find(([, i]) => i?.method === 'POST')
    expect(JSON.parse(String(call?.[1]?.body))).toEqual({ windows: [{ date: '2030-01-02', from: '10:00', to: '13:00' }], note: '' })
  })
})
