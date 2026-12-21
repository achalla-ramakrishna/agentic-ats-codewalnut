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

export interface Journey {
  applicationId: string
  jobId: string
  name: string
  email: string | null
  jobTitle: string
  stage: string
  step: string
  waitingOn: string
  events: JourneyEvent[]
}

export const getOpeningDashboard = (jobId: string) => api<OpeningDashboard>(`/jobs/${jobId}/dashboard`)
export const getJourney = (applicationId: string) => api<Journey>(`/applications/${applicationId}/journey`)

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
