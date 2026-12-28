import { api } from './client'

/** The workflow view (WF-01…): who was contacted, what happened, what to do next. */
export interface Contact {
  at: string
  how: string
  by: string | null
}

export interface NextStep {
  code: string
  label: string
  urgent: boolean
}

export interface WorkflowRow {
  applicationId: string
  jobId: string
  jobTitle: string
  clientName: string | null
  candidateId: string
  candidateName: string
  /** A mobile number is on file, so WhatsApp can be opened. */
  hasPhone: boolean
  /** An email is on file, so they can be included in a bulk email. */
  hasEmail: boolean
  stage: string
  stageLabel: string
  closed: boolean
  inStageSince: string
  addedAt: string
  lastContact: Contact | null
  contacts: number
  awaitingReply: boolean
  candidateWroteAt: string | null
  test: { title: string; status: string; percent: number | null; passed: boolean | null; at: string } | null
  interview: { interviewId: string; status: 'UPCOMING' | 'DONE' | 'CANCELLED'; startAt: string; feedbackGiven: number; panel: number } | null
  client: { client: string; sharedAt: string; viewedAt: string | null } | null
  documentsPending: number
  nextStep: NextStep | null
  lastActivityAt: string
  /** Emails we sent, newest first; templateKey says which template (PIPE-23). */
  emails: { templateKey: string | null; subject: string | null; at: string; by: string }[]
  /** The slot they picked from their booking link (PIPE-24); scheduled once the invite is sent. */
  booking?: { startAt: string; timeZone: string; scheduled: boolean } | null
  /** An original résumé is on file. */
  hasResume?: boolean
  /** Outreach step (PIPE-25): NEW, RESUME_ASKED, RESUME_RECEIVED, INVITED_TO_BOOK, AI_INTERVIEW_ASKED, BOOKED, SCHEDULED, SCREENED. */
  commStep?: string
  /** What "Today's emails" would send: RESUME_REQUEST, BOOKING_LINK, RESUME_FOLLOW_UP, BOOKING_REMINDER, SEND_INVITE. */
  due?: string | null
}

export type WorkflowFilter = 'active' | 'urgent' | 'reply' | 'never' | 'quiet' | 'closed'

export interface WorkflowBoard {
  rows: WorkflowRow[]
  counts: Record<WorkflowFilter, number>
  openings: { id: string; title: string; clientName: string | null; status: string }[]
  canLog: boolean
}

export interface TimelineItem {
  at: string
  kind: 'CONTACT' | 'MESSAGE_IN' | 'STAGE' | 'TEST' | 'INTERVIEW' | 'CLIENT' | 'DOCUMENT' | 'NOTE' | 'TEAM' | 'ADDED'
  title: string
  detail: string | null
  by: string | null
}

export interface Timeline {
  applicationId: string
  candidateName: string
  jobTitle: string
  items: TimelineItem[]
}

export type ContactHow = 'CALL' | 'WHATSAPP' | 'EMAIL' | 'MEETING' | 'OTHER'

export const HOW_LABEL: Record<ContactHow, string> = {
  CALL: 'Call',
  WHATSAPP: 'WhatsApp (outside the app)',
  EMAIL: 'Email (outside the app)',
  MEETING: 'Met in person',
  OTHER: 'Other',
}

export const getWorkflow = (jobId?: string) => api<WorkflowBoard>(`/workflow${jobId ? `?jobId=${jobId}` : ''}`)
export const getTimeline = (applicationId: string) => api<Timeline>(`/applications/${applicationId}/timeline`)
/** step: the hiring step it was about (PIPE-61). */
export const logContact = (applicationId: string, how: ContactHow, note: string, step?: string) =>
  api<Timeline>(`/applications/${applicationId}/contacts`, { method: 'POST', body: JSON.stringify({ how, note, step }) })
