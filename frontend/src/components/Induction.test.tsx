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
  proposal: null,
  guests: [],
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
      { path: '/onboarding/packets/p1/induction', body: induction([session({ trainer: people[0] })]) },
    ])
    const user = userEvent.setup()
    render(<InductionPanel packetId="p1" people={people} mentors={people} />)

    await user.click(await screen.findByRole('button', { name: /Agentic engineering/ }))
    expect(screen.getByLabelText('Time for Agentic engineering')).toHaveValue('2030-01-14T10:00')
    expect(screen.getByText(/goes from your Google calendar\s+to Ravi Test and Priya Trainer\./)).toBeInTheDocument()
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

  it('holds the Meet invite until the new hire’s email and a trainer are there (ONB-45)', async () => {
    const accepted = { slots: ['2030-01-14T10:00:00'], proposedBy: null, proposedAt: null, accepted: '2030-01-14T10:00:00', reply: null, waitingForInvite: true, canPropose: true, canAnswer: false }
    const noEmail = { ...induction([session({ trainer: people[0], proposal: accepted })]), newHireEmail: null }
    fakeFetch([{ path: '/onboarding/packets/p1/induction', body: noEmail }])
    const user = userEvent.setup()
    const { unmount } = render(<InductionPanel packetId="p1" people={people} mentors={people} />)

    await user.click(await screen.findByRole('button', { name: /Agentic engineering/ }))
    expect(screen.getAllByText(/Add Ravi Test’s email first/)).toHaveLength(2)
    expect(screen.getByRole('button', { name: 'Send Meet invite' })).toBeDisabled()
    expect(screen.getByRole('button', { name: /Send Meet invites for accepted times/ })).toBeDisabled()
    unmount()

    fakeFetch([{ path: '/onboarding/packets/p1/induction', body: induction([session()]) }])
    render(<InductionPanel packetId="p1" people={people} mentors={people} />)
    await user.click(await screen.findByRole('button', { name: /Agentic engineering/ }))
    expect(screen.getByText(/Choose the trainer first/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Send Meet invite' })).toBeDisabled()
  })

  it('adds colleagues to the Meet invite, on one session or all of them (ONB-47)', async () => {
    const staff = [people[0], { id: 'u2', name: 'Nadia Test', email: 'nadia@codewalnut.test' }, { id: 'u3', name: 'Dev Test', email: 'dev@codewalnut.test' }]
    const path = '/onboarding/packets/p1/induction'
    const fetch = fakeFetch([
      { path: `${path}/sessions/`, method: 'PATCH', body: session() },
      { path, body: induction([
        session({ trainer: staff[0], guests: [staff[1]] }),
        session({ id: 's2', position: 2, title: 'Great PRs' }),
        session({ id: 's3', position: 3, title: 'Domain', status: 'HELD' }),
      ]) },
    ])
    const user = userEvent.setup()
    render(<InductionPanel packetId="p1" people={staff} mentors={staff} />)
    await user.click(await screen.findByRole('button', { name: /Agentic engineering/ }))

    expect(screen.getByText(/to Ravi Test, Priya Trainer and Nadia Test/)).toBeInTheDocument()
    const add = screen.getByLabelText('Also invite to Agentic engineering')
    // The trainer and those already added aren't offered again.
    expect([...add.querySelectorAll('option')].map((o) => o.textContent)).toEqual(['Add a colleague', 'Dev Test'])
    const saved = (id: string, guestIds: string[]) =>
      expect(fetch).toHaveBeenCalledWith(`/api/v1${path}/sessions/${id}`, expect.objectContaining({ method: 'PATCH', body: JSON.stringify({ guestIds }) }))
    await user.selectOptions(add, 'u3')
    await waitFor(() => saved('s1', ['u2', 'u3']))
    await user.click(screen.getByRole('button', { name: 'Don’t invite Nadia Test' }))
    await waitFor(() => saved('s1', []))
    await user.click(screen.getByRole('button', { name: 'Use for all sessions' }))
    await waitFor(() => saved('s2', ['u2']))
    expect(fetch).not.toHaveBeenCalledWith(`/api/v1${path}/sessions/s3`, expect.anything())
  })

  it('says to connect Google next to the button when the invite can’t go (ONB-47)', async () => {
    fakeFetch([
      { path: '/google/status', body: { available: true, calendarConnected: false, mailConnected: false, redirectUri: 'x' } },
      { path: '/onboarding/packets/p1/induction', body: induction([session({ trainer: people[0] })]) },
    ])
    const user = userEvent.setup()
    render(<InductionPanel packetId="p1" people={people} mentors={people} />)
    await user.click(await screen.findByRole('button', { name: /Agentic engineering/ }))

    expect(await screen.findByText(/Google Calendar isn’t connected for this sign-in/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Connect Google' })).toHaveAttribute('href', expect.stringContaining('/google/connect?returnTo='))
    expect(screen.getByRole('button', { name: 'Send Meet invite' })).toBeDisabled()
  })

  it('lets HR propose times, the trainer pick one, and HR send the accepted invites (ONB-39)', async () => {
    const trainer = people[0]
    const proposal = { slots: [], proposedBy: null, proposedAt: null, accepted: null, reply: null, waitingForInvite: false, canPropose: true, canAnswer: false }
    const fetch = fakeFetch([
      { path: '/onboarding/packets/p1/induction/sessions/s1/propose', method: 'POST', body: { session: session(), message: `Emailed ${trainer.name} to pick a time.` } },
      { path: '/onboarding/packets/p1/induction/send-accepted', method: 'POST', body: { sent: 1, message: 'Sent 1 Google Meet invite.' } },
      { path: '/onboarding/packets/p1/induction', body: induction([
        session({ trainer, proposal }),
        session({ id: 's2', position: 2, title: 'Great PRs', trainer,
          proposal: { ...proposal, slots: ['2030-01-14T10:00:00'], accepted: '2030-01-14T10:00:00', waitingForInvite: true } }),
      ]) },
    ])
    const user = userEvent.setup()
    render(<InductionPanel packetId="p1" people={people} mentors={people} />)

    expect(await screen.findByText('Time accepted · invite to send')).toBeInTheDocument()
    await user.click(screen.getAllByRole('button', { name: /Agentic engineering/ })[0])
    await user.type(screen.getByLabelText('Proposed time 1 for Agentic engineering'), '2030-01-14T10:00')
    await user.click(screen.getByRole('button', { name: /Ask .* to pick/ }))
    expect(await screen.findByText(`Emailed ${trainer.name} to pick a time.`)).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith(
      '/api/v1/onboarding/packets/p1/induction/sessions/s1/propose',
      expect.objectContaining({ body: JSON.stringify({ slots: ['2030-01-14T10:00:00'], durationMinutes: 60 }) }),
    )
    await user.click(screen.getByRole('button', { name: /Send Meet invites for accepted times \(1\)/ }))
    expect(await screen.findByText('Sent 1 Google Meet invite.')).toBeInTheDocument()
  })

  it('shows the trainer the proposed times to pick from', async () => {
    const fetch = fakeFetch([
      { path: '/onboarding/packets/p1/induction/sessions/s1/accept', method: 'POST', body: { session: session(), message: 'Accepted Mon 14 Jan, 10:00 AM.' } },
      { path: '/onboarding/packets/p1/induction', body: { ...induction([session({ trainer: people[0], proposal: {
        slots: ['2030-01-14T10:00:00', '2030-01-15T15:30:00'], proposedBy: 'hr@x', proposedAt: null, accepted: null, reply: null,
        waitingForInvite: false, canPropose: false, canAnswer: true } })]), canManage: false } },
    ])
    const user = userEvent.setup()
    render(<InductionPanel packetId="p1" />)
    expect(await screen.findByText('Pick a time')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: /Agentic engineering/ }))
    expect(screen.getByRole('button', { name: '✓ Tue 15 Jan, 3:30 PM' })).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: '✓ Mon 14 Jan, 10:00 AM' }))
    expect(await screen.findByText('Accepted Mon 14 Jan, 10:00 AM.')).toBeInTheDocument()
    expect(fetch).toHaveBeenCalledWith(
      '/api/v1/onboarding/packets/p1/induction/sessions/s1/accept',
      expect.objectContaining({ body: JSON.stringify({ slot: '2030-01-14T10:00:00' }) }),
    )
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
