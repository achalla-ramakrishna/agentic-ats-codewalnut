import { api } from './client'
import type { HrFacts } from './interviews'

/** OFR-10…OFR-15: HR makes the offer, Finance approves it, HR sends it. Pay is only in OfferView. */

export type OfferStatus = 'DRAFT' | 'WITH_FINANCE' | 'SENT_BACK' | 'APPROVED' | 'SENT' | 'ACCEPTED' | 'DECLINED' | 'WITHDRAWN'

export interface OfferRow {
  id: string
  applicationId: string
  candidateName: string
  openingTitle: string
  status: OfferStatus
  statusLabel: string
  waitingOn: 'HR' | 'Finance' | 'Candidate' | null
  joiningDate: string
  replyBy: string
  overdue: boolean
  /** This person can approve it or send it back now. */
  canDecide: boolean
  updatedAt: string
}

export interface OfferToMake {
  applicationId: string
  candidateName: string
  openingTitle: string
  /** Null when the HR round took place outside the app. */
  hrInterviewId: string | null
  hr: HrFacts | null
}

export interface OfferView {
  offer: OfferRow
  clientName: string | null
  jobTitle: string
  fixedPay: number
  variablePay: number
  joiningBonus: number
  noteForFinance: string | null
  madeBy: string | null
  submittedAt: string | null
  decidedBy: string | null
  decidedAt: string | null
  decisionNote: string | null
  sentBy: string | null
  sentAt: string | null
  answeredAt: string | null
  answerNote: string | null
  hr: HrFacts | null
  canEdit: boolean
  canSend: boolean
  canAnswer: boolean
  canWithdraw: boolean
  ownOffer: boolean
  emailSubject: string | null
  emailBody: string | null
  /** What happened to the email that goes with the last step. */
  notice: string | null
}

export interface OfferInput {
  jobTitle: string
  fixedPay: number
  variablePay: number
  joiningBonus: number
  joiningDate: string
  replyBy: string
  noteForFinance: string
}

const post = (body?: unknown) => ({ method: 'POST', ...(body === undefined ? {} : { body: JSON.stringify(body) }) })

export const listOffers = () => api<{ toMake: OfferToMake[]; offers: OfferRow[]; canMake: boolean }>('/offers')
export const getOffer = (id: string) => api<OfferView>(`/offers/${id}`)
export const makeOffer = (applicationId: string, input: OfferInput) => api<OfferView>(`/applications/${applicationId}/offers`, post(input))
export const changeOffer = (id: string, input: OfferInput) => api<OfferView>(`/offers/${id}`, { method: 'PUT', body: JSON.stringify(input) })
export const submitOffer = (id: string) => api<OfferView>(`/offers/${id}/submit`, post())
/** seen: the offer's submittedAt on the approver's screen, so nobody approves figures they haven't seen. */
export const approveOffer = (id: string, seen: string) => api<OfferView>(`/offers/${id}/approve`, post({ seen }))
export const sendBackOffer = (id: string, reason: string) => api<OfferView>(`/offers/${id}/send-back`, post({ reason }))
export const sendOffer = (id: string, email: boolean) => api<OfferView>(`/offers/${id}/send`, post({ email }))
export const answerOffer = (id: string, accepted: boolean, note: string) => api<OfferView>(`/offers/${id}/answer`, post({ accepted, note }))
export const withdrawOffer = (id: string, reason: string) => api<OfferView>(`/offers/${id}/withdraw`, post({ reason }))

/** ₹12,50,000 */
export const rupees = (amount: number) => `₹${amount.toLocaleString('en-IN')}`
export const offerDay = (day: string) =>
  new Date(`${day}T00:00`).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })
