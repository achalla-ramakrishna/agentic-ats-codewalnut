import { api } from './client'

/** PIPE-44: interviewers and the skills they interview for. */
export interface Interviewer {
  name: string
  email: string
  skills: string[]
  /** Their skills that this opening (and candidate) need. */
  matches: string[]
  /** Interviews booked ahead. */
  upcoming: number
}

export const listInterviewers = (jobId?: string, applicationId?: string) => {
  const q = new URLSearchParams()
  if (jobId) q.set('jobId', jobId)
  if (applicationId) q.set('applicationId', applicationId)
  const s = q.toString()
  return api<Interviewer[]>(`/interviewers${s ? `?${s}` : ''}`)
}

export const setInterviewerSkills = (email: string, skills: string[]) =>
  api<{ skills: string[] }>('/interviewers/skills', { method: 'PUT', body: JSON.stringify({ email, skills }) })
