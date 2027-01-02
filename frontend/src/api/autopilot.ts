import { api } from './client'

/** PIPE-43: the hiring Autopilot on an opening. */

export interface AutopilotRules {
  enabled: boolean
  /** INT-61: Scout runs the fixed hiring process up to the 15 min call; none of the other rules count then. */
  fixedProcess: boolean
  resumeMin: number
  chatMin: number
  interviewMin: number
  rejectBelow: number
  coffeeChat: boolean
  aiInterview: boolean
  needReviewer: boolean
  /** Who reviews the AI interviews; each is assigned to the least busy. */
  reviewers: string[]
  codingTemplate: string | null
  codingRevision: string | null
  codingReviewer: string | null
  interviewers: string[]
  /** Who interviews for which skill (e.g. Java → Dhaval). */
  skillMap: { skill: string; email: string }[]
  /** Who interviews when no skill in the table matches. */
  fallbackInterviewer: string | null
  schedulerEmail: string | null
  interviewMinutes: number
  interviewersPerInterview: number
  pickBySkill: boolean
  /** Remind candidates who haven't started this many days after it was sent (0 = only the day before it's due). */
  remindAfterDays: number
  rejectEnabled: boolean
  rejectAsk: boolean
  notifyEmails: string[]
  /** Who gets each candidate's evaluation sheet after the personal interview. */
  evaluationTo: string[]
  /** Who also gets it when the interviewers recommend hiring. */
  hireTo: string[]
}

export interface AutopilotAction {
  id: string
  applicationId: string
  candidateName: string
  kind: string
  label: string
  status: 'DONE' | 'PROPOSED' | 'FAILED' | 'DISMISSED'
  detail: string | null
  createdAt: string
}

export interface AutopilotView {
  jobId: string
  rules: AutopilotRules
  ownerEmail: string
  /** The Google account it sends from; null until one is connected. */
  accountEmail: string | null
  canConnect: boolean
  proposals: AutopilotAction[]
  activity: AutopilotAction[]
  lastRun: string | null
}

/** INT-61: what Scout did today; names: a few of them. */
export interface ScoutDoing {
  kind: string
  label: string
  count: number
  names: string[]
}
/** What Scout would do now, with everyone it is for; why: what decides it. */
export interface ScoutPlanned {
  kind: string
  label: string
  who: { applicationId: string; name: string; why: string | null }[]
}
export interface ScoutPreview {
  doing: ScoutPlanned[]
  /** How many of it send an email, and how many a day at most. */
  emails: number
  perDay: number
  /** INT-60: what passes each step and how long it may take, in order. */
  rules: { step: string; text: string }[]
}

const json = (method: string, body: unknown) => ({ method, body: JSON.stringify(body) })

export const getAutopilot = (jobId: string) => api<AutopilotView>(`/jobs/${jobId}/autopilot`)
export const saveAutopilot = (jobId: string, rules: AutopilotRules) => api<AutopilotView>(`/jobs/${jobId}/autopilot`, json('PUT', rules))
/** Changes and sends nothing. */
export const previewScout = (jobId: string) => api<ScoutPreview>(`/jobs/${jobId}/autopilot/preview`)
export const scoutToday = () => api<ScoutDoing[]>('/autopilot/today')
export const runAutopilot = (jobId: string) =>
  api<{ done: number; proposed: number; failed: number; message: string }>(`/jobs/${jobId}/autopilot/run`, { method: 'POST' })
export const approveAllAutopilot = (jobId: string) => api<{ approved: number }>(`/jobs/${jobId}/autopilot/approve-all`, { method: 'POST' })
export const approveAutopilot = (id: string) => api<void>(`/autopilot/actions/${id}/approve`, { method: 'POST' })
export const dismissAutopilot = (id: string) => api<void>(`/autopilot/actions/${id}/dismiss`, { method: 'POST' })
export const autopilotConnectUrl = (returnTo: string, read = false) =>
  `/api/v1/autopilot/connect?returnTo=${encodeURIComponent(returnTo)}${read ? '&read=true' : ''}`

/** PIPE-50: what the Autopilot read from its connected inbox. */
export interface InboxItem {
  from: string | null
  subject: string | null
  kind: 'RESUME' | 'CANDIDATE_REPLY' | 'MEETING_RECAP' | 'NEW_HIRE_REPLY' | 'OTHER'
  outcome: string | null
  at: string
}
export const getInbox = () => api<{ canRead: boolean; items: InboxItem[] }>('/autopilot/inbox')
export const readInboxNow = () => api<{ read: number; acted: number; message: string }>('/autopilot/inbox/read', { method: 'POST' })
