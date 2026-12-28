import { api } from './client'
import type { CodeReview } from './takeHome'

export type InterviewStatus = 'SCHEDULED' | 'CANCELLED'

/** INT-40: the rounds a person runs. An interview without one works as it always has. */
export type InterviewRound = 'SCREENING' | 'IN_PERSON' | 'HR'

export const ROUND_LABEL: Record<InterviewRound, string> = { SCREENING: '15 min call', IN_PERSON: 'In person interview', HR: 'HR round' }

export interface Interview {
  id: string
  applicationId: string
  jobId: string
  jobTitle: string
  candidateId: string
  candidateName: string
  title: string
  startAt: string
  endAt: string
  timeZone: string
  interviewers: string[]
  message: string | null
  status: InterviewStatus
  meetLink: string | null
  calendarLink: string | null
  organizerEmail: string
  cancelReason: string | null
  createdAt: string
  round?: InterviewRound | null
  /** INT-47: what happened to the interviewers' email, right after booking or moving it. */
  notice?: string | null
  /** INT-55: the candidate's answer to the calendar invitation; null when it isn't known. */
  candidateReply?: 'accepted' | 'declined' | 'tentative' | 'needsAction' | null
  /** INT-55: who joined the Google Meet and for how long, as Google recorded it. */
  joined?: string | null
}

export interface CandidateInterview {
  jobTitle: string
  title: string
  startAt: string
  endAt: string
  timeZone: string
  meetLink: string | null
}

export interface GoogleStatus {
  available: boolean
  calendarConnected: boolean
  mailConnected: boolean
  redirectUri: string
}

export interface ScheduleInput {
  title: string
  startAt: string
  durationMinutes: number
  timeZone: string
  interviewerEmails: string[]
  message: string
  round: InterviewRound | null
}

export interface CandidateContact {
  id: string
  name: string
  email: string | null
  phone: string | null
}

const json = (body: unknown) => JSON.stringify(body)

/** Whether this staff member has connected Google (Calendar + Gmail) in this session. */
export const getGoogleStatus = () => api<GoogleStatus>('/google/status')
/** Full-page navigation: the server sends the user to Google and back to returnTo. */
export const connectGoogleUrl = (returnTo: string) => `/api/v1/google/connect?returnTo=${encodeURIComponent(returnTo)}`
export const listUpcomingInterviews = () => api<Interview[]>('/interviews')

/** INT-51: accepted by the interviewers, HR round not booked yet. No contact details. */
export interface HrRoundToBook {
  applicationId: string
  candidateName: string
  jobTitle: string
  /** The in person interview, for its feedback; null when it took place outside the app. */
  interviewId: string | null
  acceptedBy: string[]
  acceptedAt: string
}
export const listHrRoundsToBook = () => api<HrRoundToBook[]>('/interviews/hr-to-book')
export const listApplicationInterviews = (applicationId: string) =>
  api<Interview[]>(`/applications/${applicationId}/interviews`)
export const scheduleInterview = (applicationId: string, input: ScheduleInput) =>
  api<Interview>(`/applications/${applicationId}/interviews`, { method: 'POST', body: json(input) })
export const cancelInterview = (id: string, reason?: string) =>
  api<Interview>(`/interviews/${id}/cancel`, { method: 'POST', body: json({ reason: reason || null }) })
export const listMyInterviews = () => api<CandidateInterview[]>('/candidate/interviews')
export const updateCandidate = (id: string, patch: { name?: string; email?: string; phone?: string }) =>
  api<CandidateContact>(`/candidates/${id}`, { method: 'PATCH', body: json(patch) })

export const browserTimeZone = () => Intl.DateTimeFormat().resolvedOptions().timeZone || 'Asia/Kolkata'

/** "Tue, 7 Oct 2026, 11:00 am – 11:45 am IST", in the interview's own time zone. */
export function formatWhen(i: { startAt: string; endAt: string; timeZone: string }) {
  const options: Intl.DateTimeFormatOptions = {
    weekday: 'short',
    day: 'numeric',
    month: 'short',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
    timeZone: i.timeZone,
    timeZoneName: 'short',
  }
  let format: Intl.DateTimeFormat
  try {
    format = new Intl.DateTimeFormat('en-IN', options)
  } catch {
    format = new Intl.DateTimeFormat('en-IN', { ...options, timeZone: undefined })
  }
  return format.formatRange(new Date(i.startAt), new Date(i.endAt))
}

// ---- Feedback after the interview (INT-24…), staff only ----

export type Attendance = 'HELD' | 'CANDIDATE_NO_SHOW' | 'INTERVIEWER_COULD_NOT_JOIN' | 'ENDED_EARLY'
export type Recommendation = 'STRONG_NO' | 'NO' | 'YES' | 'STRONG_YES'

export const ATTENDANCE_LABEL: Record<Attendance, string> = {
  HELD: 'The interview happened',
  ENDED_EARLY: 'It ended early',
  CANDIDATE_NO_SHOW: "The candidate didn't join",
  INTERVIEWER_COULD_NOT_JOIN: "I couldn't join",
}

export const RECOMMENDATION_LABEL: Record<Recommendation, string> = {
  STRONG_YES: 'Strongly accepted',
  YES: 'Accepted',
  NO: 'Rejected',
  STRONG_NO: 'Strongly rejected',
}

/** The 1–4 scale shared with the interview questions guide. */
export const RATING_LABEL: Record<number, string> = { 1: 'Weak', 2: 'Below the bar', 3: 'Meets the bar', 4: 'Strong' }

export interface Rating {
  competency: string
  rating: number | null
  note: string | null
  /** The interviewer said it didn't come up, rather than leaving it blank (INT-50). */
  notDiscussed?: boolean | null
}

export type AiMatch = 'YES' | 'PARTLY' | 'NO'

/** INT-50: what only the detailed form asks. */
export interface FeedbackDetail {
  coding: Rating[] | null
  aiMatch: AiMatch | null
  aiDifference: string | null
  forHr: string | null
}

/** INT-51: what HR learns in the HR round, for the offer. */
export interface HrFacts {
  expectedPay: string | null
  noticePeriod: string | null
  canJoinOn: string | null
}

/** MUST and NICE come from the opening's JD; GENERAL is asked in every interview. */
export interface Competency {
  name: string
  guidance: string
  need?: 'MUST' | 'NICE' | 'GENERAL'
}

export interface FeedbackInput {
  attendance: Attendance
  ratings: Rating[]
  strengths: string
  concerns: string
  questionsAsked: string
  recommendation: Recommendation | null
  notes: string
  /** Save as a private draft (nothing required yet) instead of submitting (INT-35). */
  draft?: boolean
  /** Why they accepted or rejected; needed to submit. */
  reason: string
  /** Only from the detailed form; the short form leaves it out and keeps what is there. */
  detail?: FeedbackDetail
  /** HR round only. */
  hr?: HrFacts
}

export interface Feedback {
  authorEmail: string
  authorName: string | null
  attendance: Attendance
  ratings: Rating[]
  averageRating: number | null
  strengths: string | null
  concerns: string | null
  questionsAsked: string | null
  recommendation: Recommendation | null
  notes: string | null
  submittedAt: string
  updatedAt: string
  /** Still being filled in; only its author sees it. */
  draft: boolean
  reason?: string | null
  detail?: FeedbackDetail | null
  hr?: HrFacts | null
}

export interface FeedbackPage {
  interview: Interview
  onPanel: boolean
  canSubmit: boolean
  mine: Feedback | null
  others: Feedback[]
  hiddenCount: number
  competencies: Competency[]
  /** INT-44: where the areas come from, e.g. this opening's JD. */
  areasFrom?: string | null
  /** The opening's JD; null when it has none. */
  jobDescription?: string | null
  /** This round has the detailed form (INT-50). */
  detailed?: boolean
  /** What the detailed form asks about the coding assignment. */
  codingAreas?: Competency[]
}

export interface FeedbackSummary {
  interviewId: string
  submitted: number
  panelSize: number
  recommendations: Recommendation[]
  mineSubmitted: boolean
  visible: boolean
}

export const getFeedback = (interviewId: string) => api<FeedbackPage>(`/interviews/${interviewId}/feedback`)
export const submitFeedback = (interviewId: string, input: FeedbackInput) =>
  api<FeedbackPage>(`/interviews/${interviewId}/feedback`, { method: 'PUT', body: json(input) })
export const listFeedbackSummaries = (applicationId: string) =>
  api<FeedbackSummary[]>(`/applications/${applicationId}/interview-feedback`)
/** INT-41: emails the interviewers who haven't given feedback a link to the form. */
export const askForFeedback = (interviewId: string) =>
  api<{ asked: string[]; notAsked: string[]; message: string }>(`/interviews/${interviewId}/ask-feedback`, { method: 'POST' })
export const listFeedbackDue = () => api<Interview[]>('/interviews/feedback-due')

/** Feedback opens once the interview has started, unless it was cancelled. */
/** Feedback can be given any time for an interview that isn't cancelled: interviews happen early or late (INT-35). */
export const feedbackOpen = (i: Interview) => i.status === 'SCHEDULED'

/** An interview that has started (last 30 days) and where its feedback stands (INT-34). */
export interface RecentInterview {
  interview: Interview
  submitted: number
  panelSize: number
  onPanel: boolean
  mineSubmitted: boolean
  canSubmit: boolean
  /** INT-55: nobody waits for its result: the team said how it went, or the candidate has gone further or left. */
  settled?: boolean
}

export const listRecentInterviews = () => api<RecentInterview[]>('/interviews/recent')

/** Record an interview held outside the app (e.g. a Meet set up by hand) so the panel can give feedback (INT-33). */
export const logInterview = (
  applicationId: string,
  input: { title: string; startAt: string; durationMinutes: number; timeZone: string; interviewerEmails: string[]; round: InterviewRound | null },
) => api<Interview>(`/applications/${applicationId}/interviews/log`, { method: 'POST', body: json(input) })

/** Move an interview (INT-20): Google moves the calendar event and emails everyone; the Meet link stays. */
export const rescheduleInterview = (
  id: string,
  input: { startAt: string; durationMinutes: number; timeZone: string; interviewerEmails: string[]; reason: string },
) => api<Interview>(`/interviews/${id}/reschedule`, { method: 'POST', body: json(input) })

// ---- The candidate pack (INT-46…INT-48): for the interviewers and the hiring team, never the candidate ----

export interface PackInterview {
  interviewId: string
  title: string
  round: InterviewRound | null
  startAt: string
  feedback: {
    author: string
    decision: string | null
    strengths: string | null
    concerns: string | null
    questionsAsked: string | null
    notes: string | null
    reason?: string | null
    /** What HR should check; only HR and the hiring team get it. */
    forHr?: string | null
  }[]
  /** Feedback held back until the viewer gives theirs on that interview (INT-26). */
  hidden: number
  recordingUrl: string | null
  transcript: string | null
}

export interface InterviewPack {
  interviewId: string
  candidateName: string
  jobId: string
  jobTitle: string
  round: InterviewRound | null
  status: InterviewStatus
  startAt: string
  endAt: string
  meetLink: string | null
  missing: string[]
  resume: {
    fileName: string | null
    fitPercent: number | null
    headline: string | null
    currentRole: string | null
    education: string | null
    skills: string[]
  } | null
  aiInterviews: {
    inviteId: string
    title: string
    score: number | null
    summary: string | null
    strengths: string[]
    toCheck: string[]
    submittedAt: string | null
    verdicts: { reviewer: string; decision: string; feedback: string | null }[]
    canOpen: boolean
  }[]
  coding: {
    title: string
    status: string
    prUrl: string | null
    verdict: string | null
    scores: { area: string; score: number; comment?: string | null }[]
    /** Only on reviews from before the reason and the parts below were asked. */
    reviewNotes: string | null
    reviewer: string | null
    submittedAt: string | null
    candidateNotes: string | null
    reason?: string | null
    good?: string | null
    improve?: string | null
    ask?: string | null
    /** ASMT-58 */
    codeReview?: CodeReview | null
  } | null
  earlier: PackInterview[]
  recordingUrl: string | null
  transcript: string | null
  canEditRecording: boolean
}

export interface PackReadinessRow {
  applicationId: string
  candidateName: string
  /** What the interviewers are emailed about this candidate. */
  has: string[]
  missing: string[]
  /** Who is copied on that email when you book it. */
  copied: string[]
}

export const getPack = (interviewId: string) => api<InterviewPack>(`/interviews/${interviewId}/pack`)
export const packResumeUrl = (interviewId: string) => `/api/v1/interviews/${interviewId}/pack/resume`
/** Emails the interviewers the pack and the feedback form; booking does this by itself. */
export const emailPack = (interviewId: string) =>
  api<{ sent: string[]; notSent: string[]; message: string }>(`/interviews/${interviewId}/pack/email`, { method: 'POST' })
export const saveRecording = (interviewId: string, input: { recordingUrl: string; transcript: string }) =>
  api<InterviewPack>(`/interviews/${interviewId}/recording`, { method: 'PUT', body: json(input) })
/** applicationIds: comma-separated. */
export const packReadiness = (applicationIds: string, round: InterviewRound | null) =>
  api<PackReadinessRow[]>(`/interview-readiness?applicationIds=${applicationIds}${round ? `&round=${round}` : ''}`)
