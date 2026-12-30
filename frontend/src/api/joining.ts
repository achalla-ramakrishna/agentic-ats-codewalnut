import { api } from './client'

/** from: where it was said, such as "AI interview"; null when the hiring team wrote it down. */
export interface Fact {
  text: string
  from: string | null
  at: string | null
}

export type JoiningPart = 'availableFrom' | 'noticePeriod' | 'currentPay' | 'expectedPay' | 'otherOffers' | 'goodToKnow'

/** CAND-13. A part nobody knows yet is null. seesPay: false when the salaries are left out for this person. */
export type Joining = Record<JoiningPart, Fact | null> & { seesPay: boolean; savedBy: string | null; savedAt: string | null }

export const getJoining = (applicationId: string) => api<Joining>(`/applications/${applicationId}/joining`)
export const saveJoining = (applicationId: string, parts: Record<JoiningPart, string>) =>
  api<Joining>(`/applications/${applicationId}/joining`, { method: 'PUT', body: JSON.stringify(parts) })
