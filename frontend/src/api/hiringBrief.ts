import { api } from './client'

/** PIPE-42: the daily hiring brief, from Grove's own records. */

export interface BriefOpening {
  id: string
  title: string
  seats: number | null
  applications: number
  resumes: number
  coffeeChatsSent: number
  coffeeChatsTaken: number
  aiSent: number
  aiSubmitted: number
  reviewed: number
  selectedForInterview: number
  interviewed: number
  shortlisted: number
  offers: number
  codingSent: number
  codingSubmitted: number
}

export interface BriefSlot {
  startAt: string
  endAt: string
  candidate: string
  interviewers: string
  opening: string
  title: string
}

export interface BriefDay {
  date: string
  label: string
  interviews: BriefSlot[]
  byOpening: { opening: string; count: number }[]
}

export interface BriefDecision {
  kind: string
  title: string
  detail: string
  link: string
}

export interface HiringBrief {
  date: string
  headline: string
  totals: { applications: number; coffeeChatsSent: number; aiSubmissions: number; selectedForInterview: number }
  openings: BriefOpening[]
  days: BriefDay[]
  decisions: BriefDecision[]
  generatedAt: string
}

export const getHiringBrief = () => api<HiringBrief>('/hiring-brief')
