import { api } from './client'

/** PIPE-60: something the app picked up from the connected Google account. applicationId: whose page it is on. */
export interface SyncChange {
  kind: string
  text: string
  applicationId: string | null
  at: string
}

export interface SyncState {
  /** Google is set up, so an account can be connected. */
  available: boolean
  connected: boolean
  account: string | null
  readsMail: boolean
  seesMeets: boolean
  running: boolean
  checkedAt: string | null
  /** What the last check couldn't read. */
  problem: string | null
  /** What the checks of the last day changed, newest first. */
  changes: SyncChange[]
  totalChanges: number
}

export const getHiringSync = () => api<SyncState>('/hiring-sync')
/** Starts a check unless the last one is recent. now: someone asked for it, instead of just opening the app. */
export const startHiringSync = (now = false) => api<SyncState>(`/hiring-sync${now ? '?now=true' : ''}`, { method: 'POST' })
