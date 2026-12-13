import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { HireInduction, Induction, Session } from '../api/induction'
import { fakeFetch } from '../test/fakeFetch'
import { HireInductionCard } from './HireInduction'
import { InductionPanel } from './InductionPanel'

const session = (over: Partial<Session> = {}): Session => ({
  id: 's1',
  position: 1,
  title: 'Agentic engineering',
  description: 'Coding agents at CodeWalnut',
  trainer: null,
  plannedDate: '2030-01-14',
  durationMinutes: 60,
  status: 'PLANNED',
  statusLabel: 'Not scheduled',
  startsAt: null,
  meetLink: null,
  calendarLink: null,
  scheduledBy: null,
  heldAt: null,
  materials: [],
  recordingUrl: null,
  hasTranscript: false,
  recordingSummary: null,
  earlier: [],
  quiz: [{ id: 'q1', question: 'Who owns the agent’s code?', options: ['The agent', 'You'], answer: 1 }],
  passMark: 70,
  quizScore: null,
  quizAttempts: 0,
  quizPassedAt: null,
  exercisePrompt: 'Raise a practice PR',
  exerciseGood: 'Links to a PR',
  exerciseStatus: null,
  exerciseAnswer: null,
  exerciseLink: null,
  exerciseSubmittedAt: null,
  exerciseReview: null,
  exerciseReviewedBy: null,
  exerciseReviewedAt: null,
  exerciseComment: null,
  done: false,
  canEdit: true,
  reminders: null,
  ...over,
})

const induction = (sessions: Session[]): Induction => ({
  packetId: 'p1',
  taskId: 't1',
  newHireName: 'Ravi Test',
  newHireEmail: 'ravi@example.com',
  clientName: 'Sabre',
  joiningDate: '2030-01-20',
  mentor: null,
  sessions,
  done: sessions.filter((s) => s.done).length,
  total: sessions.length,
  percent: 0,
  canManage: true,
  canSetMentor: true,
  usesAi: false,
})

const people = [{ id: 'u1', name: 'Priya Trainer', email: 'priya@codewalnut.test' }]

afterEach(() => vi.unstubAllGlobals())

describe('InductionPanel', () => {
  it('sends a Meet invite for a session and reviews the exercise', async () => {
    const scheduled = session({
      status: 'SCHEDULED',
      statusLabel: 'Scheduled',
      startsAt: '2030-01-14T04:30:00Z',
      meetLink: 'https://meet.google.com/abc',
      exerciseStatus: 'SUBMITTED',
      exerciseAnswer: 'Here is my PR',
      exerciseReview: { checks: [{ check: 'Links to a PR', passed: false, reason: 'No link' }], verdict: '0 of 1', ai: false },
    })
    const fetch = fakeFetch([
      { path: '/onboarding/packets/p1/induction/sessions/s1/schedule', method: 'POST', body: scheduled },
      { path: '/onboarding/packets/p1/induction/sessions/s1/exercise/review', method: 'POST', body: scheduled },
      { path: '/onboarding/packets/p1/induction', body: induction([session()]) },
    ])
    const user = userEvent.setup()
    render(<InductionPanel packetId="p1" people={people} mentors={people} />)

    await user.click(await screen.findByRole('button', { name: /Agentic engineering/ }))
    expect(screen.getByLabelText('Time for Agentic engineering')).toHaveValue('2030-01-14T10:00')
    await user.click(screen.getByRole('button', { name: 'Send Meet invite' }))
    await waitFor(() =>
      expect(fetch).toHaveBeenCalledWith(
        '/api/v1/onboarding/packets/p1/induction/sessions/s1/schedule',
        expect.objectContaining({ body: JSON.stringify({ startsAt: '2030-01-14T10:00:00', durationMinutes: 60 }) }),
      ),
    )
    expect(screen.getByLabelText('Mentor')).toBeInTheDocument()
    expect(screen.getByLabelText('Question 1 text')).toHaveValue('Who owns the agent’s code?')
  })
})

describe('Session reminders', () => {
  it('shows the automatic WhatsApp reminders and sends one now', async () => {
    const reminders = {
      autoWhatsApp: true,
      autoProblem: null,
      dayAt: '2099-01-13T05:00:00Z',
      hourAt: null,
      lastAt: null,
      lastBy: null,
      lastNote: null,
      whatsAppLink: 'https://wa.me/919000011111?text=Hi',
    }
    const scheduled = session({
      status: 'SCHEDULED',
      statusLabel: 'Scheduled',
      startsAt: '2099-01-14T04:30:00Z',
      meetLink: 'https://meet.google.com/abc',
      reminders,
    })
    const sent = {
      ...scheduled,
      reminders: { ...reminders, lastAt: '2099-01-13T06:00:00Z', lastBy: people[0], lastNote: 'Sent email to 3 people and WhatsApp to Ravi' },
    }
    const fetch = fakeFetch([
      { path: '/onboarding/packets/p1/induction/sessions/s1/remind', method: 'POST', body: sent },
      { path: '/onboarding/packets/p1/induction', body: induction([scheduled]) },
    ])
    const user = userEvent.setup()
    render(<InductionPanel packetId="p1" people={people} />)

    await user.click(await screen.findByRole('button', { name: /Agentic engineering/ }))
    expect(screen.getByText(/day-before WhatsApp sent/)).toBeInTheDocument()
    expect(screen.getByText(/WhatsApp an hour before/)).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Remind on WhatsApp' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Send reminder now' }))
    await waitFor(() =>
      expect(fetch).toHaveBeenCalledWith(
        '/api/v1/onboarding/packets/p1/induction/sessions/s1/remind',
        expect.objectContaining({ method: 'POST' }),
      ),
    )
  })

  it('offers a WhatsApp link when reminders cannot go automatically', async () => {
    const scheduled = session({
      status: 'SCHEDULED',
      statusLabel: 'Scheduled',
      startsAt: '2099-01-14T04:30:00Z',
      meetLink: 'https://meet.google.com/abc',
      reminders: {
        autoWhatsApp: false,
        autoProblem: "WhatsApp Business isn't set up, so reminders can't go automatically. Send one from your WhatsApp.",
        dayAt: null,
        hourAt: null,
        lastAt: null,
        lastBy: null,
        lastNote: null,
        whatsAppLink: 'https://wa.me/919000011111?text=Hi',
      },
    })
    fakeFetch([{ path: '/onboarding/packets/p1/induction', body: induction([scheduled]) }])
    const user = userEvent.setup()
    render(<InductionPanel packetId="p1" people={people} />)

    await user.click(await screen.findByRole('button', { name: /Agentic engineering/ }))
    expect(screen.getByText(/WhatsApp Business isn't set up/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Remind on WhatsApp' })).toHaveAttribute(
      'href',
      'https://wa.me/919000011111?text=Hi',
    )
  })
})

describe('HireInductionCard', () => {
  const hire: HireInduction = {
    mentorName: 'Priya Trainer',
    mentorEmail: 'priya@codewalnut.test',
    done: 0,
    total: 1,
    sessions: [
      {
        id: 's1',
        title: 'Agentic engineering',
        description: 'Coding agents at CodeWalnut',
        trainer: 'Priya Trainer',
        plannedDate: '2030-01-14',
        startsAt: '2030-01-14T04:30:00Z',
        durationMinutes: 60,
        meetLink: 'https://meet.google.com/abc',
        status: 'SCHEDULED',
        statusLabel: 'Scheduled',
        done: false,
        materials: [],
        recordingUrl: null,
        recordingSummary: null,
        earlier: [],
        quiz: {
          questions: [{ id: 'q1', question: 'Who owns the agent’s code?', options: ['The agent', 'You'] }],
          passMark: 70,
          score: null,
          attempts: 0,
          passed: false,
        },
        exercise: { prompt: 'Raise a practice PR', status: null, statusLabel: 'Not submitted', answer: null, link: null, comment: null, verdict: null },
      },
    ],
  }

  it('shows the Meet link, takes the quiz and hands in the exercise', async () => {
    const after = { ...hire.sessions[0], quiz: { ...hire.sessions[0].quiz!, score: 0, attempts: 1 } }
    const fetch = fakeFetch([
      { path: '/portal/onboarding/induction/s1/quiz', method: 'POST', body: { score: 0, passed: false, passMark: 70, wrong: ['q1'], session: after } },
      {
        path: '/portal/onboarding/induction/s1/exercise',
        method: 'POST',
        body: { ...after, exercise: { ...after.exercise!, status: 'SUBMITTED', statusLabel: 'Submitted · being reviewed', link: 'https://github.com/x/pull/1' } },
      },
    ])
    const user = userEvent.setup()
    render(<HireInductionCard initial={hire} />)

    expect(screen.getByText(/Your mentor is/)).toHaveTextContent('Priya Trainer')
    expect(screen.getByRole('link', { name: 'Join on Google Meet' })).toHaveAttribute('href', 'https://meet.google.com/abc')
    await user.click(screen.getByRole('radio', { name: 'The agent' }))
    await user.click(screen.getByRole('button', { name: 'Check my answers' }))
    expect(await screen.findByText(/You scored 0%/)).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith('/api/v1/portal/onboarding/induction/s1/quiz', expect.objectContaining({ body: JSON.stringify({ answers: [0] }) }))

    await user.type(screen.getByLabelText(/Link \(optional\)/), 'https://github.com/x/pull/1')
    await user.click(screen.getByRole('button', { name: 'Hand it in' }))
    expect(await screen.findByText('Submitted · being reviewed')).toBeInTheDocument()
  })
})
