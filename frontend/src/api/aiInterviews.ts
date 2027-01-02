import { api } from './client'
import type { AssessmentDetail, Evaluation, InviteStatus } from './assessments'
import type { Stage } from './tracker'
import type { VerdictBrief } from './aiReviews'

/** AI interviews (ADR-0030): build one for an opening, record answers, and the opening's ranking. */

export interface RankedCandidate {
  inviteId: string
  applicationId: string
  candidateName: string
  stage: Stage
  status: InviteStatus
  evaluation: Evaluation | null
  usesAi: boolean
  aiScore: number | null
  markedPercent: number | null
  /** Rating 1–5 per area (TECHNICAL, ARCHITECTURE, COMMUNICATION, EXPERIENCE, READINESS); 0 = not judged. */
  areas: Record<string, number>
  summary: string | null
  noticePeriod: string | null
  expectedSalary: string | null
  sentAt: string
  submittedAt: string | null
  videos: number
  /** People's verdicts (AINT-21): who said select, hold or don't progress. */
  verdicts: VerdictBrief[]
  /** Answers the AI thinks were read out (AINT-24), and ones that might have been. */
  soundsRead: number
  maybeRead: number
  /** When the team was told this candidate may be reading. */
  readingAlertedAt: string | null
  /** Whose review list it's on (AINT-39), by email. */
  assignedReviewer?: string | null
}

export interface JobInterviews {
  candidates: RankedCandidate[]
  sent: number
  started: number
  submitted: number
  reviewed: number
}

export const AREA_SHORT: Record<string, string> = {
  TECHNICAL: 'Knowledge',
  ARCHITECTURE: 'Design',
  COMMUNICATION: 'Comm.',
  EXPERIENCE: 'Exp.',
  READINESS: 'Ready',
}

/** questionSet: 1–4 (Set A–D) of the hand-written senior Java sets. */
export const createAiInterview = (jobId: string, durationMinutes?: number, questionSet?: number) =>
  api<{ interview: AssessmentDetail; notes: string[] }>('/ai-interviews', {
    method: 'POST',
    body: JSON.stringify({ jobId, durationMinutes, questionSet }),
  })

/** A question of a hand-written set, as staff preview it. */
export interface SetQuestion {
  phase: string
  phaseLabel: string
  kind: 'VIDEO' | 'WRITTEN' | 'FILL_BLANK' | 'MULTIPLE_CHOICE'
  prompt: string
  code: string | null
  options: string[]
  correctOption: number | null
  acceptedAnswers: string[]
  maxSeconds: number | null
  lookFor: string | null
}

/** jobId: the opening's own sets (e.g. intern); without it, the senior Java sets. */
export const previewSet = (set: number, jobId?: string) =>
  api<{ set: number; letter: string; questions: SetQuestion[]; minutes: number; track: string }>(
    `/ai-interviews/sets/${set}${jobId ? `?jobId=${jobId}` : ''}`,
  )

export interface VideoStorage {
  usedBytes: number
  freeBytes: number
  totalBytes: number
  interviews: number
  perInterviewBytes: number
  /** About how many more interviews fit; -1 when unknown. */
  roomFor: number
  temporary: boolean
  warning: string | null
}

export const videoStorage = () => api<VideoStorage>('/ai-interviews/storage')
export const closedVideos = (jobId: string) => api<{ candidates: number; videos: number; bytes: number }>(`/jobs/${jobId}/ai-interviews/closed-videos`)
/** Videos of AI interviews finished more than `days` ago, in all openings (shortlisted kept unless asked). */
export const oldVideos = (days: number, includeShortlisted: boolean) =>
  api<{ candidates: number; videos: number; bytes: number }>(`/ai-interviews/old-videos?days=${days}&includeShortlisted=${includeShortlisted}`)
export const deleteOldVideos = (days: number, includeShortlisted: boolean) =>
  api<{ candidates: number; videos: number; bytes: number }>(`/ai-interviews/old-videos?days=${days}&includeShortlisted=${includeShortlisted}`, {
    method: 'DELETE',
  })
export const deleteClosedVideos = (jobId: string) =>
  api<{ candidates: number; videos: number; bytes: number }>(`/jobs/${jobId}/ai-interviews/closed-videos`, { method: 'DELETE' })

/** 1536 → "1.5 KB", 4.5e9 → "4.2 GB". */
/** Review again with the AI every submitted interview in the opening it hasn't reviewed (failed or basic). */
export const transcribeAllAgain = (jobId: string) =>
  api<{ queued: number }>(`/jobs/${jobId}/ai-interviews/transcribe-again`, { method: 'POST' })
export const reviewAllAgain = (jobId: string) => api<{ queued: number }>(`/jobs/${jobId}/ai-interviews/review-again`, { method: 'POST' })

/** Deletes candidates' AI interviews for good: answers, videos, review and verdicts (the candidates stay). */
export const deleteAiInterviews = (inviteIds: string[]) =>
  api<{ interviews: number; videos: number; bytes: number }>('/ai-interviews/delete', { method: 'POST', body: JSON.stringify({ inviteIds }) })

export function bytes(n: number) {
  if (n < 0) return '?'
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let i = 0
  let v = n
  while (v >= 1024 && i < units.length - 1) {
    v /= 1024
    i++
  }
  return `${v >= 10 || i === 0 ? Math.round(v) : v.toFixed(1)} ${units[i]}`
}

/** A row of the all-openings AI interviews page (AINT-31). format: RECORDED (AI interview) or CALL (AI call). */
export interface OverviewRow {
  jobId: string
  jobTitle: string
  format: 'RECORDED' | 'CALL' | 'TECH_CALL'
  candidate: RankedCandidate
}

/** Send the AI Tech Interview to candidates picked from the Coffee Chat results (AINT-33). */
export const sendTechInterviews = (applicationIds: string[], dueDays: number, sendEmail: boolean) =>
  api<{ sent: string[]; skipped: string[] }>('/ai-interviews/tech-interviews', {
    method: 'POST',
    body: JSON.stringify({ applicationIds, dueDays, sendEmail }),
  })

/** A candidate who hasn't taken any AI interview or Coffee Chat yet (AINT-34). */
export interface NotTaken {
  applicationId: string
  candidateName: string
  stage: Stage
  hasEmail: boolean
  note: string
}

export const notTaken = (jobId: string) => api<NotTaken[]>(`/jobs/${jobId}/ai-interviews/not-taken`)

/** Send the opening's AI Coffee Chat (made on first use) to these candidates. */
export const sendCoffeeChats = (applicationIds: string[], dueDays: number, sendEmail: boolean) =>
  api<{ sent: string[]; skipped: string[] }>('/ai-interviews/coffee-chats', {
    method: 'POST',
    body: JSON.stringify({ applicationIds, dueDays, sendEmail }),
  })

/** How each kind of AI interview is shown. */
export const FORMAT_LABEL: Record<OverviewRow['format'], string> = {
  RECORDED: '🎥 AI interview',
  CALL: '☕ AI Coffee Chat',
  TECH_CALL: '🧠 AI Tech Interview',
}

export const allInterviews = () => api<{ interviews: OverviewRow[] }>('/ai-interviews/all')

export const jobInterviews = (jobId: string) => api<JobInterviews>(`/jobs/${jobId}/ai-interviews`)

/** Let the candidate finish a submitted interview: reopens it for the minutes given, keeping saved answers. */
export const reopenInterview = (inviteId: string, minutes: number) =>
  api<void>(`/tests/${inviteId}/reopen?minutes=${minutes}`, { method: 'POST' })

export const reviewAgain = (inviteId: string) => api<void>(`/tests/${inviteId}/review-again`, { method: 'POST' })
/** AINT-42: transcribe one interview's answers again, then review it again. */
export const transcribeOneAgain = (inviteId: string) => api<void>(`/tests/${inviteId}/transcribe-again`, { method: 'POST' })

/** Where staff play a recorded answer (the browser streams it, so seeking works). */
export const videoUrl = (inviteId: string, videoId: string) => `/api/v1/tests/${inviteId}/videos/${videoId}`

/** Staff end a running AI interview now (AINT-24); it is submitted with the answers so far. */
export const endInterview = (inviteId: string, reason: string) =>
  api<void>(`/tests/${inviteId}/end`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ reason }) })

/** A spoken question once opened (AINT-24): its text, the thinking time left, recordings left, and any warning. */
export interface RevealedQuestion {
  questionId: string
  prompt: string
  code: string | null
  revealedAt: string
  thinkSeconds: number
  thinkSecondsLeft: number
  takesLeft: number
  warning: string | null
}

export const revealQuestion = (testId: string, questionId: string) =>
  api<RevealedQuestion>(`/candidate/tests/${testId}/questions/${questionId}/reveal`, { method: 'POST' })

export function uploadAnswer(testId: string, questionId: string, video: Blob, transcript: string, seconds: number, focusLosses = 0) {
  const body = new FormData()
  body.append('file', video, video.type.includes('mp4') ? 'answer.mp4' : 'answer.webm')
  body.append('transcript', transcript)
  body.append('seconds', String(Math.max(1, Math.round(seconds))))
  body.append('focusLosses', String(focusLosses))
  return api<{ videoId: string; seconds: number; sizeBytes: number }>(`/candidate/tests/${testId}/questions/${questionId}/video`, {
    method: 'POST',
    body,
  })
}
