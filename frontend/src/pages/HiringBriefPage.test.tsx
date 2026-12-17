import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { HiringBrief } from '../api/hiringBrief'
import { fakeFetch } from '../test/fakeFetch'
import { HiringBriefPage } from './HiringBriefPage'

const brief: HiringBrief = {
  date: '2026-12-15',
  headline: '3 candidates are selected for interview, with 2 interviews booked in the next three days.',
  totals: { applications: 429, coffeeChatsSent: 120, aiSubmissions: 28, selectedForInterview: 3 },
  openings: [
    { id: 'j1', title: 'Java Full Stack', seats: 3, applications: 285, resumes: 111, coffeeChatsSent: 60, coffeeChatsTaken: 30,
      aiSent: 60, aiSubmitted: 19, reviewed: 12, selectedForInterview: 2, interviewed: 0, shortlisted: 0, offers: 0, codingSent: 2, codingSubmitted: 1 },
    { id: 'j2', title: 'Senior Java', seats: null, applications: 144, resumes: 55, coffeeChatsSent: 60, coffeeChatsTaken: 32,
      aiSent: 47, aiSubmitted: 9, reviewed: 8, selectedForInterview: 1, interviewed: 0, shortlisted: 0, offers: 0, codingSent: 0, codingSubmitted: 0 },
  ],
  days: [
    { date: '2026-12-15', label: 'Today · Tue 15 Dec', interviews: [], byOpening: [] },
    { date: '2026-12-16', label: 'Tomorrow · Wed 16 Dec', byOpening: [{ opening: 'Java Full Stack', count: 1 }],
      interviews: [{ startAt: '2026-12-16T04:30:00Z', endAt: '2026-12-16T05:00:00Z', candidate: 'Test Person', interviewers: 'Dhaval',
        opening: 'Java Full Stack', title: 'Personal interview' }] },
    { date: '2026-12-17', label: 'Thu 17 Dec', interviews: [], byOpening: [] },
  ],
  decisions: [{ kind: 'WINDOWS_GIVEN', title: 'Pick an interview time', detail: 'Ravi has sent their free times.', link: '/interview-requests' }],
  generatedAt: '2026-12-15T10:00:00Z',
}

describe('Hiring brief (PIPE-42)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('shows the numbers, the pipeline, the next three days and what needs a decision', async () => {
    fakeFetch([{ path: '/hiring-brief', body: brief }])
    render(
      <MemoryRouter>
        <HiringBriefPage />
      </MemoryRouter>,
    )
    expect(await screen.findByText('429')).toBeInTheDocument()
    expect(screen.getByText(/3 candidates are selected for interview/)).toBeInTheDocument()
    expect(screen.getByText('30/60 · 50%')).toBeInTheDocument()
    expect(screen.getByText('19/60 · 32%')).toBeInTheDocument()
    expect(screen.getByText('285 / 3')).toBeInTheDocument()
    expect(screen.getByText('144 / n.s.')).toBeInTheDocument()
    expect(screen.getByText('10:00 am–10:30 am')).toBeInTheDocument()
    expect(screen.getByText(/Test Person · Dhaval · Java Full Stack/)).toBeInTheDocument()
    expect(screen.getByText(/Ravi has sent their free times/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '🖨 Print / save as PDF' })).toBeInTheDocument()
  })
})
