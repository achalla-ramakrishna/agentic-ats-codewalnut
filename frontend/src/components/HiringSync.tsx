import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { autopilotConnectUrl, scoutToday, type ScoutDoing } from '../api/autopilot'
import { getHiringSync, startHiringSync, type SyncState } from '../api/hiringSync'
import { useCan } from '../auth/AuthContext'
import { Button } from './ui'

const POLL_MS = 3000
/** The server decides when a check is due; coming back to the window asks again after this long. */
const AGAIN_MS = 10 * 60_000

interface Sync {
  state: SyncState | null
  /** Goes up when a check has changed something, so the lists on screen load again. */
  version: number
  checkNow: () => void
}

const SyncContext = createContext<Sync>({ state: null, version: 0, checkNow: () => undefined })

/** What the open page needs to load again when new emails or meetings came in (PIPE-60). */
// eslint-disable-next-line react-refresh/only-export-components
export const useSyncVersion = () => useContext(SyncContext).version

/**
 * PIPE-60: opening the app makes it fetch the hiring emails and meetings by itself, with nothing to press. It asks the server on
 * opening and when someone comes back to the window; the server checks at most every ten minutes.
 */
export function HiringSyncProvider({ children }: { children: ReactNode }) {
  const manages = useCan('MANAGE_JOBS')
  const [state, setState] = useState<SyncState | null>(null)
  const [version, setVersion] = useState(0)
  const checkedAt = useRef<string | null | undefined>(undefined)
  const askedAt = useRef(0)
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined)

  const show = useCallback((s: SyncState) => {
    setState(s)
    // A check that finished since the last look: load the lists again if it changed something.
    if (checkedAt.current !== undefined && s.checkedAt !== checkedAt.current && s.changes.length > 0) setVersion((v) => v + 1)
    checkedAt.current = s.checkedAt
    clearTimeout(timer.current)
    if (s.running) timer.current = setTimeout(() => void getHiringSync().then(show, () => undefined), POLL_MS)
  }, [])

  const ask = useCallback(
    (now: boolean) => {
      askedAt.current = Date.now()
      startHiringSync(now).then(show, () => undefined)
    },
    [show],
  )

  useEffect(() => {
    if (!manages) return
    // What was known before this check, so only what is new makes the lists load again.
    getHiringSync()
      .then((s) => {
        show(s)
        if (s.connected) ask(false)
      })
      .catch(() => undefined)
    const back = () => {
      if (document.visibilityState === 'visible' && Date.now() - askedAt.current > AGAIN_MS) ask(false)
    }
    document.addEventListener('visibilitychange', back)
    return () => {
      document.removeEventListener('visibilitychange', back)
      clearTimeout(timer.current)
    }
  }, [manages, ask, show])

  const value = useMemo(() => ({ state, version, checkNow: () => ask(true) }), [state, version, ask])
  return <SyncContext.Provider value={value}>{children}</SyncContext.Provider>
}

function ago(at: string) {
  const minutes = Math.max(0, Math.round((Date.now() - new Date(at).getTime()) / 60_000))
  if (minutes < 1) return 'just now'
  if (minutes < 60) return `${minutes} minute${minutes === 1 ? '' : 's'} ago`
  const hours = Math.round(minutes / 60)
  if (hours < 24) return `${hours} hour${hours === 1 ? '' : 's'} ago`
  const days = Math.round(hours / 24)
  return `${days} day${days === 1 ? '' : 's'} ago`
}

/** One line on Home and Interviews: when the emails and meetings were last checked, and what that changed. INT-61: and what Scout did today. */
export function HiringSyncLine() {
  const { state, checkNow } = useContext(SyncContext)
  const { pathname } = useLocation()
  const [did, setDid] = useState<ScoutDoing[]>([])
  const checked = state?.connected ? state.checkedAt : undefined
  useEffect(() => {
    if (checked === undefined) return
    scoutToday().then((d) => setDid(Array.isArray(d) ? d : []), () => undefined)
  }, [checked])
  if (!state || (!state.connected && !state.available)) return null
  const connect = (label: string) => (
    <a className="btn btn-sm btn-primary" href={autopilotConnectUrl(pathname, true)}>
      {label}
    </a>
  )
  if (!state.connected) {
    return (
      <div className="alert alert-info row" role="status" style={{ justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
        <span>Connect your hiring Google account, and this page keeps itself up to date from its emails and meetings.</span>
        {connect('Connect Google')}
      </div>
    )
  }
  const what = state.readsMail ? 'Emails and meetings' : 'Meetings'
  return (
    <div className="stack" style={{ gap: 8 }}>
      <div className="row" role="status" style={{ justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
        <span className="muted">
          {state.running
            ? `Checking ${what.toLowerCase()}…`
            : state.checkedAt
              ? `${what} checked ${ago(state.checkedAt)}${state.totalChanges === 0 ? '. Nothing new in the last day.' : '.'}`
              : `${what} haven’t been checked yet.`}
        </span>
        <Button size="sm" variant="ghost" disabled={state.running} onClick={checkNow}>
          Check now
        </Button>
      </div>
      {did.length > 0 && (
        <p className="muted" style={{ margin: 0 }}>
          <strong>Scout today:</strong> {did.map((d) => `${d.label}: ${d.count}`).join(' · ')}
        </p>
      )}
      {(!state.readsMail || !state.seesMeets) && (
        <div className="alert alert-info row" style={{ justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
          <span>
            {!state.readsMail
              ? 'Emails aren’t read yet, so assignments and replies sent by email don’t show here. Sign in as '
              : 'Who joined each Google Meet isn’t known yet. Sign in as '}
            {state.account} and allow it.
          </span>
          {connect(state.readsMail ? 'Allow Google Meet' : 'Allow Gmail')}
        </div>
      )}
      {state.problem && (
        <div className="alert alert-error" role="alert">
          {state.problem}
        </div>
      )}
      {state.changes.length > 0 && (
        <details>
          <summary>
            {state.totalChanges} update{state.totalChanges === 1 ? '' : 's'} in the last day
          </summary>
          <ul className="list-rows" aria-label="Updates from emails and meetings" style={{ marginTop: 8 }}>
            {state.changes.map((c, i) => (
              <li key={`${c.at}-${i}`} className="list-row">
                <span>
                  {c.text} <span className="muted">{ago(c.at)}</span>
                </span>
                {c.applicationId && <Link to={`/candidates/${c.applicationId}`}>Open</Link>}
              </li>
            ))}
          </ul>
          {state.totalChanges > state.changes.length && <p className="muted">The latest {state.changes.length} are listed.</p>}
        </details>
      )}
    </div>
  )
}
