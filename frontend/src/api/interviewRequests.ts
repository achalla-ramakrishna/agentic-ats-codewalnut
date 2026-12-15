import { api } from './client'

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
}

export interface IrCreate {
  applicationIds: string[]
  interviewerEmails: string[]
  schedulerEmail: string | null
  durationMinutes: number
  subject: string
  message: string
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

/** Email templates to the interviewers; the subject and message stay editable. */
export const IR_TEMPLATES = [
  {
    key: 'personal',
    label: 'Personal interview',
    subject: 'Personal interview: {n} candidate profile{s} for {job}',
    message:
      'Please review the profiles below before the personal interview. Each candidate is sharing the time windows that suit them; ' +
      'once they have, pick a time in ATS Grove and the Google Meet invite goes out to everyone.',
  },
  {
    key: 'architect',
    label: 'Architect / technical round',
    subject: 'Technical round: {n} candidate{s} for {job}',
    message:
      'These candidates cleared the AI screen and the review. Please take the technical round: go deep on design, code quality ' +
      'and how they work with AI tools. Pick a time from their windows in ATS Grove.',
  },
  {
    key: 'final',
    label: 'Final conversation',
    subject: 'Final conversation: {n} candidate{s} for {job}',
    message:
      'These candidates are ready for the final conversation. Their earlier feedback is in ATS Grove. ' +
      'Please pick a time from their windows there.',
  },
] as const

export function fillTemplate(text: string, n: number, job: string) {
  return text.replace('{n}', String(n)).replace('{s}', n === 1 ? '' : 's').replace('{job}', job)
}
