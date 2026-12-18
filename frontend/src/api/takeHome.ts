import { api } from './client'

/** ASMT-52: take-home coding assignments from a starter repository. */

export interface TakeHomeTemplate {
  key: string
  title: string
  repoUrl: string
  summary: string
  rubric: string[]
  stack: string
  timebox: string
  handIn: string[]
  defaultHours: number
}

export interface TakeHome {
  id: string
  applicationId: string
  jobId: string
  jobTitle: string
  candidateName: string
  template: string
  templateTitle: string
  repoUrl: string
  revision: string
  effortHours: number
  dueAt: string
  reviewerName: string | null
  reviewerEmail: string | null
  status: 'SENT' | 'OPENED' | 'SUBMITTED' | 'REVIEWED' | 'CANCELLED'
  statusLabel: string
  sentAt: string
  openedAt: string | null
  submittedAt: string | null
  prUrl: string | null
  candidateNotes: string | null
  rubric: string[]
  scores: Record<string, number>
  reviewNotes: string | null
  verdict: 'HIRE' | 'MAYBE' | 'NO_HIRE' | null
  reviewedBy: string | null
  reviewedAt: string | null
  /** The candidate's link; only for the hiring team. */
  link: string | null
  canReview: boolean
}

export interface TakeHomeSend {
  applicationIds: string[]
  template: string
  revision: string
  effortHours: number
  dueDays: number
  reviewerEmail: string | null
  reviewerGithub: string | null
  email: boolean
}

export interface TakeHomePublic {
  firstName: string
  jobTitle: string
  title: string
  brief: string
  repoUrl: string
  revision: string
  effortHours: number
  dueAt: string
  reviewerGithub: string | null
  status: TakeHome['status']
  prUrl: string | null
  notes: string | null
  late: boolean
}

const json = (method: string, body: unknown) => ({ method, body: JSON.stringify(body) })

export const takeHomeTemplates = () => api<TakeHomeTemplate[]>('/take-homes/templates')
export const sendTakeHome = (input: TakeHomeSend) =>
  api<{ sent: number; skipped: string[]; message: string }>('/take-homes', json('POST', input))
export const listTakeHomes = (jobId?: string) => api<TakeHome[]>(`/take-homes${jobId ? `?jobId=${jobId}` : ''}`)
export const reviewTakeHome = (id: string, scores: Record<string, number>, notes: string, verdict: string | null) =>
  api<TakeHome>(`/take-homes/${id}/review`, json('POST', { scores, notes, verdict }))
export const cancelTakeHome = (id: string) => api<TakeHome>(`/take-homes/${id}/cancel`, { method: 'POST' })
export const openTakeHome = (token: string) => api<TakeHomePublic>(`/public/assignment/${token}`)
export const submitTakeHome = (token: string, prUrl: string, notes: string) =>
  api<TakeHomePublic>(`/public/assignment/${token}`, json('POST', { prUrl, notes }))
