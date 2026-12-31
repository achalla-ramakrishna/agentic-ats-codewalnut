import { api } from './client'
import type { JoiningPart } from './joining'
import type { InterviewRound } from './interviews'

/** PIPE-40: personal interview requests: profiles to the interviewers, time windows from the candidate, then the Meet. */

export interface IrPerson {
  name: string
  email: string
}

export interface IrWindow {
  date: string
  from: string
  to: string
}

export type IrStatus = 'WAITING' | 'WINDOWS_GIVEN' | 'SCHEDULED' | 'CANCELLED'

export interface InterviewRequest {
  id: string
  applicationId: string
  jobId: string
  jobTitle: string
  candidateName: string
  candidateEmail: string | null
  aiScore: number | null
  aiReviewId: string | null
  status: IrStatus
  statusLabel: string
  interviewers: IrPerson[]
  scheduler: IrPerson | null
  durationMinutes: number
  windows: IrWindow[]
  candidateNote: string | null
  windowsAt: string | null
  scheduledAt: string | null
  meetLink: string | null
  /** Only for the hiring team. */
  candidateLink: string | null
  createdAt: string
  createdBy: string
  canSchedule: boolean
  round?: InterviewRound | null
  /** The booked interview, for its candidate pack. */
  interviewId?: string | null
  /** INT-47: what happened to the interviewers' email, right after booking. */
  notice?: string | null
}

export interface IrCreate {
  applicationIds: string[]
  interviewerEmails: string[]
  schedulerEmail: string | null
  durationMinutes: number
  subject: string
  message: string
  round: InterviewRound | null
}

export interface IrCreateResult {
  created: number
  skipped: string[]
  message: string
}

export interface IrPublic {
  firstName: string
  jobTitle: string
  durationMinutes: number
  status: IrStatus
  windows: IrWindow[]
  note: string | null
  scheduledAt: string | null
  meetLink: string | null
  /** Null when it has no named round. */
  round?: InterviewRound | null
  /** CAND-14: they haven't said yet when they can join and what they expect. */
  asksJoining?: boolean
}

const json = (method: string, body: unknown) => ({ method, body: JSON.stringify(body) })

export const requestInterviews = (input: IrCreate) => api<IrCreateResult>('/interview-requests', json('POST', input))
export const listInterviewRequests = () => api<InterviewRequest[]>('/interview-requests')
/** startsAt: local India time, e.g. 2026-12-18T15:30. */
export const scheduleInterviewRequest = (id: string, startsAt: string) =>
  api<InterviewRequest>(`/interview-requests/${id}/schedule`, json('POST', { startsAt }))
export const cancelInterviewRequest = (id: string) => api<InterviewRequest>(`/interview-requests/${id}/cancel`, { method: 'POST' })
export const remindInterviewRequest = (id: string) => api<{ message: string }>(`/interview-requests/${id}/remind`, { method: 'POST' })
export const openInterviewWindow = (token: string) => api<IrPublic>(`/public/interview-window/${token}`)
export const giveInterviewWindows = (token: string, windows: IrWindow[], note: string) =>
  api<IrPublic>(`/public/interview-window/${token}`, json('POST', { windows, note }))
export const answerJoining = (token: string, answers: Record<JoiningPart, string>) =>
  api<IrPublic>(`/public/interview-window/${token}/joining`, json('POST', answers))

export interface IrTemplate {
  key: string
  label: string
  /** INT-40: which round the interview is; null for one without a named round. */
  round: InterviewRound | null
  minutes: number
  subject: string
  message: string
}

/** The kinds of interview to ask for, in the order they happen; the length, subject and message stay editable. */
export const IR_TEMPLATES: readonly IrTemplate[] = [
  {
    key: 'call',
    label: '15 min call',
    round: 'SCREENING',
    minutes: 15,
    subject: '15 min call: {n} candidate{s} for {job}',
    message:
      'Please have a short first call with the candidates below: what they have done, why they want this role, and whether they should go ' +
      'on. Pick a time from their windows in ATS Grove, then give your answer in the feedback form there.',
  },
  {
    key: 'in-person',
    label: 'In person interview',
    round: 'IN_PERSON',
    minutes: 45,
    subject: 'In person interview: {n} candidate{s} for {job}',
    message:
      'Please interview the candidates below: go deep on design, code quality and how they work with AI tools. Pick a time from ' +
      'their windows in ATS Grove. Afterwards, please fill in the feedback form there: the HR round waits for it.',
  },
  {
    key: 'hr',
    label: 'HR round',
    round: 'HR',
    minutes: 30,
    subject: 'HR round: {n} candidate{s} for {job}',
    message:
      'These candidates cleared the in person interview and are ready for the HR round. Their earlier feedback is in ATS Grove. ' +
      'Please pick a time from their windows there.',
  },
  {
    key: 'personal',
    label: 'Other personal interview',
    round: null,
    minutes: 60,
    subject: 'Personal interview: {n} candidate profile{s} for {job}',
    message:
      'Please review the profiles below before the personal interview. Each candidate is sharing the time windows that suit them; ' +
      'once they have, pick a time in ATS Grove and the Google Meet invite goes out to everyone.',
  },
]

export function fillTemplate(text: string, n: number, job: string) {
  return text.replace('{n}', String(n)).replace('{s}', n === 1 ? '' : 's').replace('{job}', job)
}
