import { api } from './client'

/** ASMT-50: the opening's hands-on coding assignment, its approval by the interviewers, live sessions and scores. */

export interface HandsOnPerson {
  name: string
  email: string
}

export interface HandsOnReview {
  email: string
  name: string
  decision: 'APPROVED' | 'CHANGES'
  comment: string | null
  at: string
}

export interface HandsOnSession {
  token: string
  applicationId: string
  candidateName: string
  /** The candidate's private link, to share on the call. */
  link: string
  createdAt: string
  openedAt: string | null
  submittedAt: string | null
  repoUrl: string | null
  candidateNotes: string | null
  scores: Record<string, number>
  interviewerNotes: string | null
  verdict: 'HIRE' | 'MAYBE' | 'NO_HIRE' | null
  scoredBy: string | null
  scoredAt: string | null
}

export type HandsOnStatus = 'DRAFT' | 'IN_REVIEW' | 'APPROVED' | 'CHANGES_REQUESTED'

export interface HandsOn {
  id: string
  jobId: string
  jobTitle: string
  title: string
  brief: string
  requirements: string[]
  openQuestions: string[]
  deliverables: string[]
  minutes: number
  rubric: string[]
  walkthrough: string[]
  status: HandsOnStatus
  statusLabel: string
  draftedByAi: boolean
  asked: HandsOnPerson[]
  reviews: HandsOnReview[]
  sessions: HandsOnSession[]
  /** The hiring team: draft, edit, send for approval. */
  canEdit: boolean
  /** Interviewers and the hiring team: candidate links and scores. */
  canRun: boolean
  /** Interviewers: approve or ask for changes. */
  canReview: boolean
  updatedAt: string
}

export interface HandsOnResult {
  assignment: HandsOn
  message: string
}

export interface HandsOnSave {
  title: string
  brief: string
  requirements: string
  openQuestions: string
  deliverables: string
  minutes: number
  rubric: string
  walkthrough: string
}

const json = (method: string, body: unknown) => ({ method, body: JSON.stringify(body) })

/** The opening's assignment, or null when none has been drafted. */
export const handsOnForJob = async (jobId: string) => (await api<HandsOn | null>(`/jobs/${jobId}/hands-on`)) ?? null
export const draftHandsOn = (jobId: string) => api<HandsOn>(`/jobs/${jobId}/hands-on/draft`, { method: 'POST' })
export const getHandsOn = (id: string) => api<HandsOn>(`/hands-on/${id}`)
export const saveHandsOn = (id: string, input: HandsOnSave) => api<HandsOn>(`/hands-on/${id}`, json('PUT', input))
export const handsOnInterviewers = () => api<HandsOnPerson[]>('/hands-on/interviewers')
export const askInterviewers = (id: string, emails: string[]) => api<HandsOnResult>(`/hands-on/${id}/ask`, json('POST', { emails }))
export const reviewHandsOn = (id: string, decision: 'APPROVED' | 'CHANGES', comment: string) =>
  api<HandsOnResult>(`/hands-on/${id}/review`, json('POST', { decision, comment }))
export const startHandsOn = (id: string, applicationId: string) =>
  api<HandsOnResult>(`/hands-on/${id}/sessions`, json('POST', { applicationId }))
export const scoreHandsOn = (token: string, scores: Record<string, number>, notes: string, verdict: string | null) =>
  api<HandsOnResult>(`/hands-on/sessions/${token}/score`, json('PUT', { scores, notes, verdict }))

/** The candidate's page, from their private link (no sign-in). */
export interface HandsOnPublic {
  firstName: string
  jobTitle: string
  title: string
  brief: string
  requirements: string[]
  openQuestions: string[]
  deliverables: string[]
  minutes: number
  submitted: boolean
  repoUrl: string | null
  notes: string | null
}
export const openHandsOn = (token: string) => api<HandsOnPublic>(`/public/hands-on/${token}`)
export const submitHandsOn = (token: string, repoUrl: string, notes: string) =>
  api<HandsOnPublic>(`/public/hands-on/${token}/submit`, json('POST', { repoUrl, notes }))
