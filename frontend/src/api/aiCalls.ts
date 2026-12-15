import { api } from './client'
import type { AssessmentDetail, InviteStatus } from './assessments'

/** A 15-minute live AI call (AINT-29): the AI asks one question at a time, out loud, with follow-ups. */

export interface CallQuestion {
  turnId: string
  position: number
  phase: string
  phaseLabel: string
  question: string
}

export interface CallState {
  inviteId: string
  title: string
  jobTitle: string
  status: InviteStatus
  minutes: number
  secondsLeft: number
  asked: number
  current: CallQuestion | null
  done: boolean
  closing: string | null
}

export const getCall = (id: string) => api<CallState>(`/candidate/calls/${id}`)
/** honest: the candidate agreed to answer honestly (AINT-38); the call doesn't start without it. */
export const startCall = (id: string, honest = false) =>
  api<CallState>(`/candidate/calls/${id}/start${honest ? '?honest=true' : ''}`, { method: 'POST' })

/** The answer to the current question: what was heard, how long, and the recording when there is one. */
export function answerCall(id: string, turnId: string, transcript: string, seconds: number, video: Blob | null) {
  const body = new FormData()
  body.append('turnId', turnId)
  body.append('transcript', transcript)
  body.append('seconds', String(Math.max(1, Math.round(seconds))))
  if (video && video.size > 0) body.append('file', video, video.type.includes('mp4') ? 'answer.m4a' : 'answer.webm')
  return api<CallState>(`/candidate/calls/${id}/answer`, { method: 'POST', body })
}

/** Staff: create a 15-minute AI call for the opening, ready to send. */
export const createAiCall = (jobId: string) =>
  api<AssessmentDetail>('/ai-interviews/call', { method: 'POST', body: JSON.stringify({ jobId }) })
