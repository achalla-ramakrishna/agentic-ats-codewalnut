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

/** ASMT-58: the AI's reading of the code. score and summary are of the last finished sheet; null before there is one. */
export interface CodeReview {
  status: 'RUNNING' | 'DONE' | 'FAILED'
  problem: string | null
  score: number | null
  summary: string | null
  scores: { label: string; points: number; most: number; reason: string }[]
  warnings: number
  finishedAt: string | null
  /** What this candidate was asked for, when it wasn't the usual task. */
  note: string | null
  /** The candidate handed in another link since. */
  outdated: boolean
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
  verdict: TakeHomeVerdict | null
  reviewedBy: string | null
  reviewedAt: string | null
  /** The candidate's link; only for the hiring team. */
  link: string | null
  canReview: boolean
  /** ASMT-56: sent outside the app and recorded here. */
  outside?: boolean
  review?: TakeHomeReview | null
  /** Your own unfinished review. */
  draft?: Partial<TakeHomeReviewInput> | null
  codeReview?: CodeReview | null
}

/** Some people sent their repository by email instead of a pull request. */
export const workLabel = (url: string) => (/\/pull\/\d+\/?$/.test(url) ? 'Pull request' : 'Repository')

export type TakeHomeVerdict = 'HIRE' | 'MAYBE' | 'NO_HIRE'

export const TAKE_HOME_VERDICT: Record<TakeHomeVerdict, string> = { NO_HIRE: 'Rejected', MAYBE: 'Maybe', HIRE: 'Accepted' }

/** ASMT-55: the written part of a coding review. */
export interface TakeHomeReview {
  /** Per rubric area, for the areas that have one. */
  comments: Record<string, string>
  good: string | null
  improve: string | null
  /** What the interviewer should ask about. */
  ask: string | null
  reason: string
}

export interface TakeHomeReviewInput extends Omit<TakeHomeReview, 'good' | 'improve' | 'ask'> {
  scores: Record<string, number>
  good: string
  improve: string
  ask: string
  verdict: TakeHomeVerdict | null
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
/** Everyone who can review a coding assignment (ASMT-54). */
export const codeReviewers = () => api<{ name: string; email: string }[]>('/take-homes/reviewers')
export const sendTakeHome = (input: TakeHomeSend) =>
  api<{ sent: number; skipped: string[]; message: string }>('/take-homes', json('POST', input))
export const listTakeHomes = (jobId?: string) => api<TakeHome[]>(`/take-homes${jobId ? `?jobId=${jobId}` : ''}`)
/** draft: keep it unfinished, for you only; otherwise the decision and its reason are needed. */
export const reviewTakeHome = (id: string, input: TakeHomeReviewInput, draft: boolean) =>
  api<TakeHome>(`/take-homes/${id}/review`, json('POST', { ...input, draft }))
/** The opening's JD, for the reviewer. */
export const takeHomeJob = (id: string) => api<{ title: string; description: string | null }>(`/take-homes/${id}/job`)
/** ASMT-58: the AI reads the code; note: what they were asked for, if not the usual task. */
export const runCodeReview = (id: string, note: string) => api<CodeReview>(`/take-homes/${id}/code-review`, json('POST', { note: note.trim() || null }))
/** Everyone whose work waits and has no sheet yet. */
export const runAllCodeReviews = () => api<{ started: number; waiting: number }>('/take-homes/code-reviews', { method: 'POST' })
/** Opens in the browser; the download saves it. */
export const scoreSheetUrl = (id: string, of: 'take-homes' | 'interviews' = 'take-homes') => `/api/v1/${of}/${id}/score-sheet.pdf`
export const cancelTakeHome = (id: string) => api<TakeHome>(`/take-homes/${id}/cancel`, { method: 'POST' })
export const openTakeHome = (token: string) => api<TakeHomePublic>(`/public/assignment/${token}`)
export const submitTakeHome = (token: string, prUrl: string, notes: string) =>
  api<TakeHomePublic>(`/public/assignment/${token}`, json('POST', { prUrl, notes }))
