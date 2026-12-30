import { api, download } from './client'
import type { PlaceKey } from './openingDashboard'

/** The Candidates page (PIPE-55, PIPE-62…PIPE-64): finding people, what is happening with each, and the same as a PDF or for a colleague. */
export type Turn = 'US' | 'CANDIDATE' | 'NOBODY'
export type CandidateStatus = 'ACTIVE' | 'ON_HOLD' | 'REJECTED' | 'ANY'

/** What is searched for; the same names are in the page's address and in a shared link. Empty: any. */
export interface CandidateSearch {
  q: string
  jobId: string
  step: PlaceKey | ''
  waitingOn: Turn | ''
  status: CandidateStatus
  minScore: string
  quietDays: string
}

export interface FoundCandidate {
  applicationId: string
  name: string
  jobId: string
  jobTitle: string
  clientName: string | null
  /** One plain line: the step they are at and how it stands. */
  happening: string
  waitingOn: string
  turn: Turn
  /** The coding assignment's score out of scoreOf; null when there is none or you may not see it. */
  score: number | null
  scoreOf: number | null
  /** Null: nobody has been in touch yet. */
  lastContact: string | null
}

export interface CandidateList {
  rows: FoundCandidate[]
  total: number
  page: number
  pages: number
  /** With a name typed: how many more match it but are left out by the filters. */
  others: number
}

const asked = (s: CandidateSearch) => Object.entries(s).filter(([, value]) => value !== '')

export const findCandidates = (search: CandidateSearch, page: number) =>
  api<CandidateList>(`/candidates?${new URLSearchParams([...asked(search), ['page', String(page)]]).toString()}`)

/** What is downloaded or shared. */
export type CandidateView =
  | { kind: 'LIST'; search: CandidateSearch }
  | { kind: 'CANDIDATE'; applicationId: string }
  | { kind: 'ANSWER'; conversationId: string }
  | { kind: 'ANSWER'; sharedAnswerId: string }

const body = (view: CandidateView) => ('search' in view ? { ...view, search: Object.fromEntries(asked(view.search)) } : view)

export const downloadPdf = (view: CandidateView) => download('/candidates/pdf', body(view), 'Candidates.pdf')

export interface Colleagues {
  people: { email: string; name: string }[]
  mailConnected: boolean
}

export const getColleagues = () => api<Colleagues>('/candidates/colleagues')
export const shareView = (view: CandidateView, to: string[]) =>
  api<{ sent: string[]; notSent: string[] }>('/candidates/share', { method: 'POST', body: JSON.stringify({ view: body(view), to }) })

export interface SharedAnswer {
  id: string
  question: string
  answer: string
  sharedBy: string
  sharedAt: string
}

export const getSharedAnswer = (id: string) => api<SharedAnswer>(`/shared-answers/${id}`)
