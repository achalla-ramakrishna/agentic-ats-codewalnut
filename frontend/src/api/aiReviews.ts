import { api } from './client'
import type { Evaluation, InviteDetail } from './assessments'
import type { Match } from './match'
import type { Stage } from './tracker'

/** People's verdicts on completed AI interviews (AINT-21): does the candidate go to the next round? */

export type Decision = 'SELECT' | 'HOLD' | 'REJECT'
export type Mark = 'GOOD' | 'OK' | 'WEAK'

export const DECISION_LABEL: Record<Decision, string> = {
  SELECT: 'Select for next round',
  HOLD: 'Maybe — discuss',
  REJECT: 'Don’t progress',
}

export const DECISION_ICON: Record<Decision, string> = { SELECT: '✅', HOLD: '🤔', REJECT: '❌' }

export const MARK_LABEL: Record<Mark, string> = { GOOD: '✓ Good', OK: '~ Okay', WEAK: '✗ Weak' }

export interface AnswerMark {
  position: number
  mark: Mark | null
  note: string | null
}

export interface VerdictBrief {
  reviewerName: string
  decision: Decision
}

export interface VerdictView {
  reviewerName: string
  reviewerEmail: string
  decision: Decision
  decisionLabel: string
  feedback: string | null
  marks: AnswerMark[]
  updatedAt: string
  mine: boolean
  /** Notes for the team: what the reviewer wants next (AINT-37). */
  notes: string | null
}

export interface QueueRow {
  inviteId: string
  candidateName: string
  jobId: string
  jobTitle: string
  stage: Stage
  submittedAt: string | null
  aiScore: number | null
  evaluation: Evaluation | null
  mine: Decision | null
  verdicts: VerdictBrief[]
  /** Named lists (AINT-39): whose list it's on, and whether that's you. */
  assignedTo: string | null
  assignedToMe: boolean
  /** The order of the list (ASMT-60). */
  match?: Match | null
}

export interface ReviewQueue {
  interviews: QueueRow[]
  toReview: number
}

export interface ReviewPage {
  inviteId: string
  candidateName: string
  jobId: string
  jobTitle: string
  stage: Stage
  detail: InviteDetail
  verdicts: VerdictView[]
  /** What to judge the answers against, and the candidate's résumé beside them (AINT-39). */
  job: JobBrief
  resume: ResumeBrief | null
  /** Whose review list it is on, or null. */
  assignedTo: string | null
  /** Who a saved verdict is emailed to (internal), or null; emailResult: after a save, what happened (AINT-37). */
  emailTo: string | null
  emailResult: string | null
  /** INT-49: this candidate's interviewer is reading it: no verdict, and nothing about salary. */
  forInterviewer?: boolean
}

export const reviewQueue = () => api<ReviewQueue>('/ai-reviews')
export const getReview = (inviteId: string) => api<ReviewPage>(`/ai-reviews/${inviteId}`)
export interface JobBrief {
  title: string
  description: string | null
  mustHaves: string[]
  niceToHaves: string[]
  /** Read from the JD's headings rather than set on the opening. */
  fromDescription: boolean
}

export interface ResumeBrief {
  fileName: string | null
  headline: string | null
  currentRole: string | null
  education: string | null
  skills: string[]
  experience: { role: string | null; organisation: string | null; period: string | null; summary: string | null }[]
  projects: { name: string | null; summary: string | null }[]
}

/** The candidate's résumé file, opened in the browser (AINT-39). */
export const resumeUrl = (inviteId: string) => `/api/v1/ai-reviews/${inviteId}/resume`

/** A reviewer and their list (AINT-39). */
export interface Reviewer {
  name: string
  email: string
  toReview: number
  reviewed: number
}
export const listReviewers = () => api<Reviewer[]>('/ai-reviews/reviewers')
/** Assign the ticked interviews, or the next {count} waiting (in an opening), to a reviewer; no reviewer: take them off. */
export const assignReviews = (input: { reviewerEmail: string | null; inviteIds?: string[]; count?: number; jobId?: string; email: boolean }) =>
  api<{ assigned: number; emailResult: string | null }>('/ai-reviews/assign', { method: 'POST', body: JSON.stringify(input) })

/** The opening's must-haves and nice-to-haves (AINT-39). */
export interface Requirements {
  mustHaves: string[]
  niceToHaves: string[]
  fromDescription: boolean
}
export const getRequirements = (jobId: string) =>
  api<{ current: Requirements; fromDescription: Requirements }>(`/jobs/${jobId}/requirements`)
export const saveRequirements = (jobId: string, mustHaves: string, niceToHaves: string) =>
  api<Requirements>(`/jobs/${jobId}/requirements`, { method: 'PUT', body: JSON.stringify({ mustHaves, niceToHaves }) })

export const saveVerdict = (
  inviteId: string,
  input: { decision: Decision; feedback: string; marks: AnswerMark[]; notes?: string; emailTeam?: boolean },
) =>
  api<ReviewPage>(`/ai-reviews/${inviteId}`, { method: 'PUT', body: JSON.stringify(input) })
