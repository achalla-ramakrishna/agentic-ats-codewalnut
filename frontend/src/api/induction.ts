import { api } from './client'
import type { Person, TaskFile } from './onboarding'

/** The Induction Program (ONB-29..33): sessions run by trainers, with Meet, materials, recordings, quizzes, exercises. */

export type SessionStatus = 'PLANNED' | 'SCHEDULED' | 'HELD'
export type ExerciseStatus = 'SUBMITTED' | 'ACCEPTED' | 'SENT_BACK'

export interface Question {
  id: string
  question: string
  options: string[]
  /** The right option; null where you may not see it. */
  answer: number | null
}

export interface Check {
  check: string
  passed: boolean
  reason: string
}

export interface EarlierRecording {
  clientName: string | null
  heldAt: string | null
  recordingUrl: string
  summary: string | null
}

export interface Session {
  id: string
  position: number
  title: string
  description: string | null
  trainer: Person | null
  plannedDate: string | null
  durationMinutes: number
  status: SessionStatus
  statusLabel: string
  startsAt: string | null
  meetLink: string | null
  calendarLink: string | null
  scheduledBy: string | null
  heldAt: string | null
  materials: TaskFile[]
  recordingUrl: string | null
  hasTranscript: boolean
  recordingSummary: string | null
  earlier: EarlierRecording[]
  quiz: Question[]
  passMark: number
  quizScore: number | null
  quizAttempts: number
  quizPassedAt: string | null
  exercisePrompt: string | null
  exerciseGood: string | null
  exerciseStatus: ExerciseStatus | null
  exerciseAnswer: string | null
  exerciseLink: string | null
  exerciseSubmittedAt: string | null
  exerciseReview: { checks: Check[]; verdict: string; ai: boolean } | null
  exerciseReviewedBy: Person | null
  exerciseReviewedAt: string | null
  exerciseComment: string | null
  done: boolean
  canEdit: boolean
  /** ONB-34: only for those who run the session. */
  reminders: Reminders | null
  /** ONB-39: the times HR proposed and the trainer's answer. */
  proposal: Proposal | null
  /** ONB-47: colleagues also invited to the Meet. */
  guests: Person[]
}

/**
 * ONB-39: HR proposes up to three times (India time, "2026-12-18T10:00:00"); the trainer picks one or says none work.
 * waitingForInvite: accepted, but the Meet invite hasn't gone yet (HR sends it).
 */
export interface Proposal {
  slots: string[]
  proposedBy: string | null
  proposedAt: string | null
  accepted: string | null
  reply: string | null
  waitingForInvite: boolean
  canPropose: boolean
  canAnswer: boolean
}

export interface PlanResult {
  session: Session
  message: string
}

/** A proposed time ("2026-12-18T10:00:00", India time) as people read it. */
export function slotLabel(slot: string): string {
  const [d, t] = slot.split('T')
  const [y, m, day] = d.split('-').map(Number)
  const [h, min] = t.split(':').map(Number)
  const date = new Date(Date.UTC(y, m - 1, day))
  const weekday = date.toLocaleDateString('en-IN', { weekday: 'short', timeZone: 'UTC' })
  const month = date.toLocaleDateString('en-IN', { month: 'short', timeZone: 'UTC' })
  const hour = h % 12 === 0 ? 12 : h % 12
  return `${weekday} ${day} ${month}, ${hour}:${String(min).padStart(2, '0')} ${h < 12 ? 'AM' : 'PM'}`
}

/**
 * Induction session reminders (ONB-34): automatic WhatsApp to the new hire a day and an hour before, and the last
 * reminder sent with "Send reminder".
 */
export interface Reminders {
  autoWhatsApp: boolean
  autoProblem: string | null
  dayAt: string | null
  hourAt: string | null
  lastAt: string | null
  lastBy: Person | null
  lastNote: string | null
  whatsAppLink: string | null
}

export interface Induction {
  packetId: string
  taskId: string
  newHireName: string
  newHireEmail: string | null
  clientName: string | null
  joiningDate: string | null
  mentor: Person | null
  sessions: Session[]
  done: number
  total: number
  percent: number
  canManage: boolean
  canSetMentor: boolean
  usesAi: boolean
  /** What was just sent, e.g. after naming a mentor. */
  notice?: string | null
}

export interface QuestionInput {
  question: string
  options: string[]
  answer: number
}

export interface SessionUpdate {
  title?: string
  description?: string
  trainerId?: string
  clearTrainer?: boolean
  plannedDate?: string
  durationMinutes?: number
  recordingUrl?: string
  transcript?: string
  quiz?: QuestionInput[]
  passMark?: number
  exercisePrompt?: string
  exerciseGood?: string
  guestIds?: string[]
}

export interface MySession {
  id: string
  title: string
  status: SessionStatus
  statusLabel: string
  startsAt: string | null
  plannedDate: string | null
  meetLink: string | null
  reviewWaiting: boolean
  done: boolean
}

export interface MyInduction {
  packetId: string
  newHireName: string
  clientName: string | null
  joiningDate: string | null
  mentor: boolean
  done: number
  total: number
  sessions: MySession[]
}

const json = (body: unknown) => JSON.stringify(body)
const base = (packetId: string) => `/onboarding/packets/${packetId}/induction`

export const getInduction = (packetId: string) => api<Induction>(base(packetId))
export const myInduction = () => api<MyInduction[]>('/onboarding/induction/mine')
export const addInduction = (packetId: string, sessions?: string[]) =>
  api<Induction>(base(packetId), { method: 'POST', body: json({ sessions: sessions ?? null }) })
export const setMentor = (packetId: string, mentorId: string | null) =>
  api<Induction>(`${base(packetId)}/mentor`, { method: 'PUT', body: json({ mentorId }) })
export const addSession = (packetId: string, title: string) =>
  api<Induction>(`${base(packetId)}/sessions`, { method: 'POST', body: json({ title }) })
export const removeSession = (packetId: string, sessionId: string) =>
  api<Induction>(`${base(packetId)}/sessions/${sessionId}`, { method: 'DELETE' })
export const updateSession = (packetId: string, sessionId: string, update: SessionUpdate) =>
  api<Session>(`${base(packetId)}/sessions/${sessionId}`, { method: 'PATCH', body: json(update) })
/** startsAt: local date and time, e.g. 2026-12-16T10:00 (India). */
export const proposeTimes = (packetId: string, sessionId: string, slots: string[], durationMinutes?: number) =>
  api<PlanResult>(`${base(packetId)}/sessions/${sessionId}/propose`, {
    method: 'POST',
    body: JSON.stringify({ slots: slots.map((s) => (s.length === 16 ? `${s}:00` : s)), durationMinutes }),
  })
export const acceptTime = (packetId: string, sessionId: string, slot: string) =>
  api<PlanResult>(`${base(packetId)}/sessions/${sessionId}/accept`, { method: 'POST', body: JSON.stringify({ slot }) })
export const declineTimes = (packetId: string, sessionId: string, note: string) =>
  api<PlanResult>(`${base(packetId)}/sessions/${sessionId}/decline`, { method: 'POST', body: JSON.stringify({ note }) })
export const sendAcceptedInvites = (packetId: string) =>
  api<{ sent: number; message: string }>(`${base(packetId)}/send-accepted`, { method: 'POST' })

export const scheduleSession = (packetId: string, sessionId: string, startsAt: string, durationMinutes?: number) =>
  api<Session>(`${base(packetId)}/sessions/${sessionId}/schedule`, {
    method: 'POST',
    body: json({ startsAt: startsAt.length === 16 ? `${startsAt}:00` : startsAt, durationMinutes }),
  })
export const unscheduleSession = (packetId: string, sessionId: string) =>
  api<Session>(`${base(packetId)}/sessions/${sessionId}/schedule`, { method: 'DELETE' })
/** Emails the new hire, trainer and mentor from your Gmail, and WhatsApps the new hire. */
export const sendReminder = (packetId: string, sessionId: string) =>
  api<Session>(`${base(packetId)}/sessions/${sessionId}/remind`, { method: 'POST' })
export const markHeld = (packetId: string, sessionId: string, held: boolean) =>
  api<Session>(`${base(packetId)}/sessions/${sessionId}/held`, { method: 'PUT', body: json({ held }) })
export const addMaterials = (packetId: string, sessionId: string, fileIds: string[]) =>
  api<Session>(`${base(packetId)}/sessions/${sessionId}/materials`, { method: 'POST', body: json({ fileIds }) })
export const removeMaterial = (packetId: string, sessionId: string, fileId: string) =>
  api<Session>(`${base(packetId)}/sessions/${sessionId}/materials/${fileId}`, { method: 'DELETE' })
export const materialUrl = (packetId: string, sessionId: string, fileId: string) =>
  `/api/v1${base(packetId)}/sessions/${sessionId}/materials/${fileId}?inline=true`
export const draftQuiz = (packetId: string, sessionId: string) =>
  api<{ questions: Question[]; ai: boolean }>(`${base(packetId)}/sessions/${sessionId}/quiz/draft`, { method: 'POST' })
export const reviewExercise = (packetId: string, sessionId: string, accept: boolean, comment?: string) =>
  api<Session>(`${base(packetId)}/sessions/${sessionId}/exercise/review`, {
    method: 'POST',
    body: json({ accept, comment: comment ?? null }),
  })

// ---- The new hire (portal)

export interface HireQuiz {
  questions: { id: string; question: string; options: string[] }[]
  passMark: number
  score: number | null
  attempts: number
  passed: boolean
}

export interface HireExercise {
  prompt: string
  status: ExerciseStatus | null
  statusLabel: string
  answer: string | null
  link: string | null
  comment: string | null
  verdict: string | null
}

export interface HireSession {
  id: string
  title: string
  description: string | null
  trainer: string | null
  plannedDate: string | null
  startsAt: string | null
  durationMinutes: number
  meetLink: string | null
  status: SessionStatus
  statusLabel: string
  done: boolean
  materials: TaskFile[]
  recordingUrl: string | null
  recordingSummary: string | null
  earlier: EarlierRecording[]
  quiz: HireQuiz | null
  exercise: HireExercise | null
}

export interface HireInduction {
  mentorName: string | null
  mentorEmail: string | null
  sessions: HireSession[]
  done: number
  total: number
}

export interface QuizResult {
  score: number
  passed: boolean
  passMark: number
  wrong: string[]
  session: HireSession
}

export const takeQuiz = (sessionId: string, answers: number[]) =>
  api<QuizResult>(`/portal/onboarding/induction/${sessionId}/quiz`, { method: 'POST', body: json({ answers }) })
export const submitExercise = (sessionId: string, answer: string, link: string) =>
  api<HireSession>(`/portal/onboarding/induction/${sessionId}/exercise`, {
    method: 'POST',
    body: json({ answer, link }),
  })
export const hireMaterialUrl = (sessionId: string, fileId: string) =>
  `/api/v1/portal/onboarding/induction/${sessionId}/materials/${fileId}?inline=true`

/** "Tue 16 Dec, 10:00" in India time. */
export function sessionTime(iso: string): string {
  return new Date(iso).toLocaleString('en-IN', {
    weekday: 'short',
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
    timeZone: 'Asia/Kolkata',
  })
}

/** The local date and time of an instant in India, for a datetime-local input. */
export function localInput(iso: string): string {
  const d = new Date(new Date(iso).getTime() + 330 * 60_000)
  return d.toISOString().slice(0, 16)
}
