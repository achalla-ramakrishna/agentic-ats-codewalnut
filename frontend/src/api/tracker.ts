import { api, download } from './client'
import type { StartKey } from './openingDashboard'

export type Stage =
  // In use: SOURCED, SELECTED_FOR_INTERVIEW (PIPE-40), INTERVIEWED, SHORTLISTED, OFFER_SENT, JOINED, ON_HOLD and
  // REJECTED (PIPE-15); the others appear only in older history.
  | 'SOURCED' | 'SCREENING' | 'SELECTED_FOR_INTERVIEW' | 'INTERVIEWED' | 'SHORTLISTED' | 'SUBMITTED_TO_CLIENT' | 'CLIENT_INTERVIEW'
  | 'SELECTED' | 'OFFER_SENT' | 'OFFER_ACCEPTED' | 'JOINED' | 'ON_HOLD' | 'REJECTED' | 'WITHDRAWN'

export type HiringType = 'INTERNAL' | 'CLIENT_DEPLOYED' | 'DIRECT_PLACEMENT'
export type JobStatus = 'OPEN' | 'ON_HOLD' | 'CLOSED'
export type DocumentKind =
  | 'ORIGINAL_RESUME'
  | 'CODEWALNUT_RESUME'
  /** INT-62: made by the ATS from the Naukri details of somebody who sent no résumé. */
  | 'GENERATED_RESUME'
  | 'AADHAAR'
  | 'PAN'
  | 'DEGREE_CERTIFICATE'
  | 'PHOTO'
  | 'BANK_PROOF'
  | 'OTHER'
export type WorkMode = 'ONSITE' | 'HYBRID' | 'REMOTE'

export const WORK_MODES: { key: WorkMode; label: string }[] = [
  { key: 'ONSITE', label: 'Office' },
  { key: 'HYBRID', label: 'Hybrid' },
  { key: 'REMOTE', label: 'Remote' },
]

export interface PublicJob {
  slug: string
  title: string
  company: string
  location: string | null
  workMode: string | null
  employmentType: string | null
  description: string | null
  acceptingApplications: boolean
}

export interface MyApplication {
  id: string
  newMessages: number
  slug: string | null
  jobTitle: string
  status: string
  appliedAt: string
}

export interface StageOption {
  key: Stage
  label: string
  exit: boolean
}

export interface Client {
  id: string
  name: string
  notes: string | null
}

export interface Job {
  id: string
  title: string
  client: Client | null
  hiringType: HiringType
  hiringTypeLabel: string
  openings: number | null
  status: JobStatus
  description: string | null
  location: string | null
  workMode: WorkMode | null
  employmentType: string | null
  published: boolean
  publicSlug: string | null
  createdAt: string
  stageCounts: Partial<Record<Stage, number>>
  total: number
  /** Who reviews its coding assignments (ASMT-54). */
  codeReviewerEmail?: string | null
}

export interface ApplicationRow {
  id: string
  jobId: string
  jobTitle: string
  clientName: string | null
  candidateId: string
  name: string
  email: string | null
  phone: string | null
  stage: Stage
  stageLabel: string
  updatedAt: string
  lastNote: string | null
  documents: DocumentKind[]
  /** Details from a job-portal import (Naukri), or null (ADR-0026). */
  portal: PortalProfile | null
  /** When staff last emailed them about this opening (only in an opening's list). */
  lastEmailedAt?: string | null
}

export interface PortalProfile {
  source: string
  experience: string | null
  experienceYears: number | null
  currentRole: string | null
  skills: string[]
  headline: string | null
  noticePeriod: string | null
  location: string | null
  matchPercent: number | null
  summary: string | null
}

export type ImportOutcome = 'NEW' | 'EXISTING_CANDIDATE' | 'ALREADY_IN_OPENING' | 'DUPLICATE_IN_PASTE' | 'ERROR'

export interface ImportRow {
  line: number
  name: string | null
  email: string | null
  phone: string | null
  outcome: ImportOutcome
  issues: string[]
}

export interface ImportResult {
  dryRun: boolean
  added: number
  skipped: number
  rows: ImportRow[]
}

export interface HistoryEvent {
  id: string
  applicationId: string
  candidateName: string
  jobTitle: string
  type:
    | 'CREATED'
    | 'STAGE_CHANGED'
    | 'NOTE'
    | 'INTERVIEW_SCHEDULED'
    | 'INTERVIEW_CANCELLED'
    | 'EMAIL_SENT'
    | 'DOCS_REQUESTED'
    | 'DOC_UPLOADED'
    | 'SHARED_WITH_CLIENT'
  fromStage: Stage | null
  toStage: Stage | null
  note: string | null
  actorEmail: string | null
  createdAt: string
}

export interface CandidateDocument {
  id: string
  candidateId: string
  kind: DocumentKind
  fileName: string
  contentType: string
  sizeBytes: number
  uploadedBy: string | null
  uploadedAt: string
}

export interface Dashboard {
  openJobs: Job[]
  recentActivity: HistoryEvent[]
}

const json = (body: unknown) => JSON.stringify(body)

export const getStages = () => api<StageOption[]>('/stages')
export const getDashboard = () => api<Dashboard>('/dashboard')
/** PIPE-56: the work waiting for this person, most urgent first. */
export interface HomeGroup {
  kind: string
  title: string
  total: number
  items: { title: string; detail: string; link: string; action: string }[]
  more: string
}
export const getHome = () => api<{ groups: HomeGroup[] }>('/home')

/** PIPE-59: someone the hiring team takes forward today. */
export interface DayPerson {
  applicationId: string
  name: string
  phone: string | null
  jobId: string
  jobTitle: string
  /** The reasons, most important first. */
  why: string[]
  since: string | null
  /** The step to start now; null when the action opens a page (link). */
  next: StartKey | null
  action: string
  link: string | null
  /** New people only: when we last emailed them from the app, about any opening. */
  emailedAt?: string | null
}
/** total: how many there are; people: the first ones. */
export interface DayPeople {
  total: number
  people: DayPerson[]
}
export interface StartOfDay {
  closest: DayPeople
  fresh: DayPeople
  /** Left out because someone spoke to them in the last two days. */
  contacted: number
}
export const getStartOfDay = (jobId?: string) => api<StartOfDay>(`/home/start-of-day${jobId ? `?jobId=${jobId}` : ''}`)

/** PIPE-65: someone something happened to today. */
/** PIPE-69: the colour of a status: under way, work came in or passed, a meeting is booked, somebody has to act or on hold, out, nothing said. */
export type Tone = 'WORK' | 'GOOD' | 'DATE' | 'WAIT' | 'STOP' | 'PLAIN'
export interface ProgressPerson {
  applicationId: string
  name: string
  phone: string | null
  jobTitle: string
  /** PIPE-69: how they stand, in the words of the daily update. */
  status: string
  tone: Tone
  /** Each thing, in order. */
  what: string[]
  /** The result in one or two words; null while there is none. */
  outcome: string | null
  /** What has to happen next and who does it; empty once they are out. */
  next: string[]
  /** PIPE-67: the step whose status can change in the row; null once they are out, have joined or have an offer. */
  step: StartKey | null
  /** The feedback form this person may still fill in. */
  feedback: string | null
  /** PIPE-69: when they can start, such as "Notice period: 30 days"; null when nobody knows. */
  starts: string | null
  /** The last note somebody of the team wrote; by is their email. */
  note: { text: string; by: string | null; at: string } | null
  jobId: string
  /** PIPE-72: what to press for what comes next, the most important first. */
  actions: DayAction[]
  /** Rejecting them is the other way on. */
  reject: boolean
  turn: Turn
  /** INT-60: they have been at their step longer than it may take. */
  late: boolean
  /** How far from an offer: the nearest has the lowest. */
  distance: number
  /** They asked something by email and wait for an answer. */
  asked: boolean
  /** The AI's score for their code, of 100. */
  score: number | null
  /** PIPE-73: the hiring steps somebody said they passed. */
  passed: StartKey[]
  /** When they started to wait. */
  since: string | null
  glance: Glance
}
/** PIPE-74: what a decision about somebody needs, in the Notes column. */
export interface Glance {
  /** The five hiring steps in order, each with where it stands and its score. */
  steps: {
    step: StartKey
    state: 'DONE' | 'NOW' | 'NEXT' | 'SKIPPED' | 'FAILED'
    text: string
    /** PIPE-78: everything about the step: a page or a file here, or the work on GitHub; null: nothing to open yet. */
    link: string | null
  }[]
  /** Years, role and place in one line. */
  background: string | null
  /** Why they suit the opening. */
  fits: string[]
  /** What to know before deciding. */
  risks: string[]
  /** How soon they can start. */
  joins: string | null
  /** PIPE-75: of 100, by résumé match, projects or code, and how soon they can join: only for the order. */
  best: number
  /** PIPE-78: their résumé; made: written by the ATS from the job portal's details. */
  resume: { id: string; made: boolean } | null
}
/** Who has to act: CodeWalnut, the candidate, nobody before a booked meeting or a score, or they are on hold, rejected or have joined. */
export type Turn = 'US' | 'CANDIDATE' | 'BOOKED' | 'NOBODY' | 'OUT'
/** start: the hiring step whose form it opens, else link: a page; neither: the step was passed. */
export interface DayAction {
  label: string
  start: StartKey | null
  link: string | null
}
export interface ProgressPeople {
  total: number
  people: ProgressPerson[]
}
export interface DayProgress {
  day: string
  calls: number
  aiInterviews: number
  handedIn: number
  assignmentsSent: number
  rejected: number
  waiting: ProgressPeople
  others: ProgressPeople
  /** PIPE-72: everyone else on the way to an offer who waits for us or was asked for free times. */
  closest: ProgressPeople
}
export const getDayProgress = () => api<DayProgress>('/home/progress')
export const listClients = () => api<Client[]>('/clients')
/** How an opening is hired for, in menu order. */
export const HIRING_TYPES: { key: HiringType; label: string }[] = [
  { key: 'CLIENT_DEPLOYED', label: 'Client – on CodeWalnut payroll' },
  { key: 'DIRECT_PLACEMENT', label: 'Client – on client payroll' },
  { key: 'INTERNAL', label: 'Internal (CodeWalnut)' },
]
export const updateClient = (id: string, patch: { name?: string; notes?: string }) =>
  api<Client>(`/clients/${id}`, { method: 'PATCH', body: json(patch) })
export const createClient = (name: string, notes?: string) =>
  api<Client>('/clients', { method: 'POST', body: json({ name, notes }) })
export const listJobs = () => api<Job[]>('/jobs')
export const getJob = (id: string) => api<Job>(`/jobs/${id}`)
export const createJob = (input: {
  title: string
  clientId?: string
  hiringType: HiringType
  openings?: number
  description?: string
}) => api<Job>('/jobs', { method: 'POST', body: json(input) })
export interface JobPatch {
  title?: string
  status?: JobStatus
  openings?: number
  description?: string
  location?: string
  workMode?: WorkMode
  employmentType?: string
  published?: boolean
  /** Moving to another client is refused while candidates are still shared with the current one. */
  clientId?: string
  hiringType?: HiringType
  /** ASMT-54: blank for nobody. */
  codeReviewerEmail?: string
}

export const updateJob = (id: string, patch: JobPatch) =>
  api<Job>(`/jobs/${id}`, { method: 'PATCH', body: json(patch) })
export const listApplications = (jobId: string) => api<ApplicationRow[]>(`/jobs/${jobId}/applications`)
export const addCandidate = (
  jobId: string,
  input: { name: string; email?: string; phone?: string; stage: Stage; note?: string },
) => api<ApplicationRow>(`/jobs/${jobId}/applications`, { method: 'POST', body: json(input) })
export const importCandidates = (jobId: string, text: string, stage: Stage, dryRun: boolean) =>
  api<ImportResult>(`/jobs/${jobId}/applications/import`, { method: 'POST', body: json({ text, stage, dryRun }) })
export const searchApplications = (q: string, stage?: Stage) => {
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  if (stage) params.set('stage', stage)
  return api<ApplicationRow[]>(`/applications?${params.toString()}`)
}
export const getApplication = (applicationId: string) => api<ApplicationRow>(`/applications/${applicationId}`)
export const moveStage = (applicationId: string, stage: Stage, note?: string) =>
  api<ApplicationRow>(`/applications/${applicationId}/stage`, { method: 'PATCH', body: json({ stage, note }) })
/** step: the hiring step it is about (PIPE-61). */
export const addNote = (applicationId: string, text: string, step?: string) =>
  api<HistoryEvent>(`/applications/${applicationId}/notes`, { method: 'POST', body: json({ text, step }) })
export const getHistory = (applicationId: string) => api<HistoryEvent[]>(`/applications/${applicationId}/history`)
export const listDocuments = (candidateId: string) => api<CandidateDocument[]>(`/candidates/${candidateId}/documents`)
export const uploadDocument = (candidateId: string, kind: DocumentKind, file: File) => {
  const form = new FormData()
  form.append('file', file)
  return api<CandidateDocument>(`/candidates/${candidateId}/documents?kind=${kind}`, { method: 'POST', body: form })
}
export const documentUrl = (id: string, inline = false) => `/api/v1/documents/${id}${inline ? '?inline=true' : ''}`

export const DOCUMENT_LABELS: Record<DocumentKind, string> = {
  ORIGINAL_RESUME: 'Original résumé',
  CODEWALNUT_RESUME: 'CodeWalnut résumé',
  GENERATED_RESUME: 'ATS Generated résumé',
  AADHAAR: 'Aadhaar card (masked)',
  PAN: 'PAN card',
  DEGREE_CERTIFICATE: 'Degree certificate / marksheet',
  PHOTO: 'Passport-size photo',
  BANK_PROOF: 'Cancelled cheque / passbook',
  OTHER: 'Other document',
}

/** Background-verification documents, in display order. Aadhaar and PAN are government IDs. */
export const BGV_KINDS: DocumentKind[] = ['AADHAAR', 'PAN', 'DEGREE_CERTIFICATE', 'PHOTO', 'OTHER']
export const ID_KINDS: DocumentKind[] = ['AADHAAR', 'PAN', 'BANK_PROOF']
/** Kinds a candidate can upload themselves (everything except the CodeWalnut résumé). */
export const CANDIDATE_KINDS: DocumentKind[] = ['ORIGINAL_RESUME', ...BGV_KINDS]

// ---- shareable job links ----

export const jobLink = (slug: string) => `${window.location.origin}/apply/${slug}`
export const getPublicJob = (slug: string) => api<PublicJob>(`/public/jobs/${slug}`)
export const listMyApplications = () => api<MyApplication[]>('/candidate/applications')
export const applyToJob = (input: {
  slug: string
  name: string
  phone: string
  note?: string
  consent: boolean
  resume: File
}) => {
  const form = new FormData()
  form.append('slug', input.slug)
  form.append('name', input.name)
  form.append('phone', input.phone)
  if (input.note) form.append('note', input.note)
  form.append('consent', String(input.consent))
  form.append('resume', input.resume)
  return api<MyApplication>('/candidate/applications', { method: 'POST', body: form })
}

/** One opening a candidate is in (PIPE-13). current: the application the drawer is showing. */
export interface CandidateOpening {
  applicationId: string
  jobId: string
  jobTitle: string
  clientName: string | null
  jobStatus: JobStatus
  stage: Stage
  stageLabel: string
  current: boolean
  addedAt: string
}

export const listCandidateOpenings = (applicationId: string) =>
  api<CandidateOpening[]>(`/applications/${applicationId}/openings`)
/** Put the same candidate forward for another opening (PIPE-14). */
export const addToOpening = (applicationId: string, input: { jobId: string; stage: Stage; note: string }) =>
  api<ApplicationRow>(`/applications/${applicationId}/openings`, { method: 'POST', body: json(input) })

/** PIPE-11: the same application in another opening, with its history, interviews and tests. */
export const moveToOpening = (applicationId: string, input: { jobId: string; note: string }) =>
  api<ApplicationRow>(`/applications/${applicationId}/move`, { method: 'POST', body: json(input) })

/** The opening's candidate contacts as a file: VCF opens in iPhone/Android Contacts (Add all), CSV in a spreadsheet. */
export const exportContacts = (jobId: string, format: 'VCF' | 'CSV', applicationIds: string[]) =>
  download(`/jobs/${jobId}/contacts/export`, { format, applicationIds }, `contacts.${format.toLowerCase()}`)
