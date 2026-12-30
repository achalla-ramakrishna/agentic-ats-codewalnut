import { api } from './client'

/** everyone: a colleague who hears about all candidates; otherwise an agency that hears about its own. */
export interface Reader {
  id: string
  name: string
  email: string
  cc: string[]
  everyone: boolean
}
export type ReaderInput = Omit<Reader, 'id'>

export interface UpdateRow {
  applicationId: string
  name: string
  /** Only for a colleague. */
  phone: string | null
  jobTitle: string | null
  status: string
  next: string
  notes: string
}

/** What can be changed before it is sent. */
export interface UpdateText {
  subject: string
  intro: string
  closing: string
  rows: UpdateRow[]
}

export interface DailyUpdate extends UpdateText {
  recipient: Reader
  /** 0 while nothing was saved: it is made from the tracker each time. */
  revision: number
  savedBy: string | null
  savedAt: string | null
  sentBy: string | null
  sentAt: string | null
  /** The email as it goes out, once it is saved. */
  html: string | null
}

export interface DailyUpdates {
  day: string
  mailConnected: boolean
  mayManage: boolean
  updates: DailyUpdate[]
}

const body = (value: unknown) => JSON.stringify(value)

export const getDailyUpdates = () => api<DailyUpdates>('/daily-updates')
/** Keeps the changes and gives back the email they make. Sends nothing. */
export const saveUpdate = (readerId: string, { subject, intro, closing, rows }: UpdateText) =>
  api<DailyUpdate>(`/daily-updates/${readerId}`, {
    method: 'PUT',
    body: body({ subject, intro, closing, rows: rows.map(({ applicationId, status, next, notes }) => ({ applicationId, status, next, notes })) }),
  })
export const startUpdateAgain = (readerId: string) => api<void>(`/daily-updates/${readerId}`, { method: 'DELETE' })
/** revision: of the email that was looked at. */
export const sendUpdate = (readerId: string, revision: number) =>
  api<DailyUpdate>(`/daily-updates/${readerId}/send`, { method: 'POST', body: body({ revision }) })
/** For an agency this also says that it sent the candidate. */
export const addToUpdate = (readerId: string, applicationId: string) =>
  api<UpdateRow>(`/daily-updates/${readerId}/candidates/${applicationId}`, { method: 'PUT' })
export const notFromAgency = (readerId: string, applicationId: string) =>
  api<void>(`/daily-updates/${readerId}/candidates/${applicationId}`, { method: 'DELETE' })
export const addReader = (reader: ReaderInput) => api<Reader>('/daily-update-readers', { method: 'POST', body: body(reader) })
export const changeReader = (id: string, reader: ReaderInput) => api<Reader>(`/daily-update-readers/${id}`, { method: 'PUT', body: body(reader) })
export const removeReader = (id: string) => api<void>(`/daily-update-readers/${id}`, { method: 'DELETE' })
