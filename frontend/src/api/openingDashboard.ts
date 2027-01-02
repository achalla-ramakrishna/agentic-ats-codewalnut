import { api } from './client'

/** PIPE-49: an opening's hiring dashboard and each candidate's journey. */
export interface FunnelStep {
  key: string
  label: string
  count: number
}

export interface DashboardRow {
  applicationId: string
  name: string
  stage: string
  fit: number | null
  chatScore: number | null
  chat: string | null
  aiScore: number | null
  ai: string | null
  verdict: string | null
  coding: string | null
  interview: string | null
  /** INT-42: the HR round. */
  hr: string | null
  step: string
  waitingOn: string
  lastActivity: string | null
}

export interface OpeningDashboard {
  jobId: string
  title: string
  seats: number | null
  total: number
  active: number
  rejected: number
  hired: number
  funnel: FunnelStep[]
  rows: DashboardRow[]
  waitingOnCandidates: number
  waitingOnTeam: number
  autopilotOn: boolean
}

export interface JourneyEvent {
  at: string
  icon: string
  title: string
  detail: string | null
}

export type StepStatus = 'PASSED' | 'NOT_PASSED' | 'SKIPPED'
export type StepKey = 'CALL' | 'AI_INTERVIEW' | 'CODING' | 'IN_PERSON' | 'HR' | 'OFFER' | 'ONBOARDING'

/** PIPE-54: one step of the hiring flow for a candidate. */
export interface JourneyStep {
  key: StepKey
  label: string
  /** NOW: being arranged or waited for. SKIPPED: a later step started without it. */
  state: 'DONE' | 'NOW' | 'NEXT' | 'SKIPPED'
  result: string | null
  who: string | null
  at: string | null
  links: { label: string; href: string; external: boolean }[]
  /** PIPE-58: the status the hiring team gave it; null when it follows what happened in the app. */
  mark: StepStatus | null
  /** ASMT-59: the coding assignment that was handed in, when you may see its reviews. */
  scorecard?: string | null
  /** PIPE-61: what was said, sent and noted at this step, newest first. */
  notes: StepNote[]
}

export interface StepNote {
  at: string
  /** Email, WhatsApp, Call, Note, Meeting recap… */
  how: string
  /** The candidate said or sent it. */
  in: boolean
  who: string | null
  text: string | null
}

export interface Journey {
  applicationId: string
  jobId: string
  name: string
  email: string | null
  jobTitle: string
  stage: string
  step: string
  waitingOn: string
  steps: JourneyStep[]
  events: JourneyEvent[]
}

/** INT-54: the steps the hiring team starts from the Hiring steps page. */
export type StartKey = 'CALL' | 'AI_INTERVIEW' | 'CODING' | 'IN_PERSON' | 'HR'
/** INT-56: the step a candidate is at. INT-60: everyone starts at the résumé check; after the HR round, HR makes the offer. */
export type PlaceKey = 'RESUME' | StartKey | 'OFFER'
/** INT-66: the talent pool, for who left the ladder without being rejected. */
export type FlowNeed = PlaceKey | 'POOL'
export type StepCount = Partial<Record<PlaceKey, number>>

export interface FlowRow {
  applicationId: string
  name: string
  jobId: string
  jobTitle: string
  fit: number | null
  step: string
  waitingOn: string
  /** The step you can start now; null while someone else has to act or a decision is needed first. */
  next: StartKey | null
  lastActivity: string | null
  /** INT-60: since when they have been at this step; null while a meeting is coming up. */
  since: string | null
  /** Longer than the step may take. */
  late: boolean
}

export interface HiringFlow {
  /** How many are at each step. */
  counts: Record<PlaceKey, number>
  /** The step the rows are at, or the talent pool; null when searching. */
  need: FlowNeed | null
  rows: FlowRow[]
  total: number
  page: number
  pages: number
  /** ASMT-56: candidates sent a coding assignment (in the app or by email), who handed one in, and who waits for its review. */
  coding?: { sent: number; handedIn: number; toReview: number }
  /** INT-59: who finished each step so far, people who left included, and who joined; seats is null when an opening doesn't say. */
  ladder?: { finished: Record<PlaceKey, number>; joined: number; seats: number | null }
  /** INT-66: how many are in the talent pool. */
  pool: number
  /** INT-60: how many at the chosen step are over its time limit. */
  late: number
  /** What passes the chosen step and how long it may take; null when searching. */
  rule: string | null
}

/** INT-56: how many are at each step of every open opening, by opening. */
export const getOpeningSteps = () => api<Record<string, StepCount>>('/hiring-flow/openings')
/** INT-56: the step each candidate of an opening is at; people who are out or joined aren't in it. */
export const getCandidateSteps = (jobId: string) => api<Record<string, PlaceKey>>(`/jobs/${jobId}/hiring-steps`)

export const getHiringFlow = (ask: { need?: FlowNeed | null; jobId?: string; q?: string; page?: number }) => {
  const params = new URLSearchParams()
  if (ask.need) params.set('need', ask.need)
  if (ask.jobId) params.set('jobId', ask.jobId)
  if (ask.q) params.set('q', ask.q)
  if (ask.page) params.set('page', String(ask.page))
  return api<HiringFlow>(`/hiring-flow?${params.toString()}`)
}

export const getOpeningDashboard = (jobId: string) => api<OpeningDashboard>(`/jobs/${jobId}/dashboard`)
export const getJourney = (applicationId: string) => api<Journey>(`/applications/${applicationId}/journey`)
/** PIPE-58: says how a step went; null goes back to what the app recorded. */
export const setStepStatus = (applicationId: string, step: StartKey, status: StepStatus | null, note?: string) =>
  api<void>(`/applications/${applicationId}/steps/${step}`, status ? { method: 'PUT', body: JSON.stringify({ status, note }) } : { method: 'DELETE' })

/** PIPE-52: one candidate's evaluation sheet on demand: preview, then email it from your Gmail. */
export interface EvaluationSheet {
  subject: string
  body: string
  hire: boolean
  /** Who it usually goes to for this opening (the Autopilot's lists), else you. */
  to: string[]
}
export const getEvaluationSheet = (applicationId: string) => api<EvaluationSheet>(`/applications/${applicationId}/evaluation-sheet`)
export const sendEvaluationSheet = (applicationId: string, to: string[]) =>
  api<{ sent: number; to: string[] }>(`/applications/${applicationId}/evaluation-sheet`, { method: 'POST', body: JSON.stringify({ to }) })
