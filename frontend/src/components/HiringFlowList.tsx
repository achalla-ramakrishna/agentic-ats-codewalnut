import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  getHiringFlow,
  getJourney,
  type FlowRow,
  type HiringFlow,
  type JourneyStep,
  type StartKey,
} from '../api/openingDashboard'
import { getApplication, listJobs, type ApplicationRow, type Job } from '../api/tracker'
import { CandidateSteps, START, StartStep } from './CandidateSteps'
import { useSyncVersion } from './HiringSync'
import { Button, Card } from './ui'

const STEPS: [StartKey, string][] = [
  ['CALL', '15 min call'],
  ['AI_INTERVIEW', 'AI interview'],
  ['CODING', 'Coding assignment'],
  ['IN_PERSON', 'In person interview'],
  ['HR', 'HR round'],
]

const failed = (e: unknown, text: string) => (e instanceof Error ? e.message : text)

/**
 * INT-54: the hiring flow on the Interviews page: pick a step, see who is ready for it, and start it with one button. The
 * search finds anyone in the open openings; All steps shows one candidate's whole flow in place.
 */
export function HiringFlowList({ canMessage, onStarted }: { canMessage: boolean; onStarted: () => void }) {
  const [flow, setFlow] = useState<HiringFlow | null>(null)
  /** How many are ready for each step; a search only counts whom it found, so it doesn't change these. */
  const [counts, setCounts] = useState<HiringFlow['counts'] | null>(null)
  const [coding, setCoding] = useState<HiringFlow['coding']>()
  const [need, setNeed] = useState<StartKey | null>(null)
  const [jobId, setJobId] = useState('')
  const [jobs, setJobs] = useState<Job[]>([])
  const [typed, setTyped] = useState('')
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [starting, setStarting] = useState<{ row: ApplicationRow; step: StartKey } | null>(null)
  const [expanded, setExpanded] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const asked = useRef(0)
  const synced = useSyncVersion()

  useEffect(() => {
    listJobs()
      .then((all) => setJobs(all.filter((j) => j.status === 'OPEN')))
      .catch(() => undefined)
  }, [])

  // Search a moment after typing stops.
  useEffect(() => {
    if (typed.trim() === q) return
    const timer = setTimeout(() => {
      setQ(typed.trim())
      setPage(0)
    }, 250)
    return () => clearTimeout(timer)
  }, [typed, q])

  const load = useCallback(() => {
    const mine = ++asked.current
    getHiringFlow({ need, jobId, q, page })
      .then((f) => {
        if (mine !== asked.current) return
        setFlow(f)
        if (!q) {
          setCounts(f.counts)
          setCoding(f.coding)
        }
        setError(null)
      })
      .catch((e: unknown) => mine === asked.current && setError(failed(e, 'Could not load the candidates')))
  }, [need, jobId, q, page])
  useEffect(load, [load, synced])

  async function start(r: FlowRow, step: StartKey) {
    setError(null)
    setNotice(null)
    try {
      setStarting({ row: await getApplication(r.applicationId), step })
    } catch (e) {
      setError(failed(e, 'Could not open this candidate'))
    }
  }

  const changed = () => {
    load()
    onStarted()
  }
  const chosen = flow?.need ?? null

  return (
    <Card>
      <h2 className="list-title">Start the next step</h2>
      <p className="muted" style={{ margin: '0 0 10px' }}>
        Choose a step to see who is ready for it. Nothing goes to a candidate until you send it.
      </p>
      <div className="stage-chips" role="group" aria-label="Ready for">
        {STEPS.map(([key, label]) => (
          <button
            key={key}
            type="button"
            className="stage-chip"
            aria-pressed={!q && chosen === key}
            onClick={() => {
              setTyped('')
              setQ('')
              setNeed(key)
              setPage(0)
            }}
          >
            {label} <strong>{counts ? counts[key] : '…'}</strong>
          </button>
        ))}
      </div>
      {!!coding?.sent && (
        <p style={{ margin: '10px 0 0' }}>
          Coding assignments: <strong>{coding.sent}</strong> sent · <strong>{coding.handedIn}</strong> handed in · <strong>{coding.toReview}</strong> to review
          {coding.toReview > 0 && (
            <>
              {' '}
              <Link to="/coding-assignments">Review them</Link>
            </>
          )}
        </p>
      )}
      <div className="row" style={{ margin: '10px 0', flexWrap: 'wrap' }}>
        <input
          className="input"
          type="search"
          aria-label="Find a candidate"
          placeholder="Or find anyone by name, email or phone"
          value={typed}
          onChange={(e) => setTyped(e.target.value)}
          style={{ minWidth: 340, maxWidth: '100%' }}
        />
        <select
          className="select"
          aria-label="Opening"
          value={jobId}
          onChange={(e) => {
            setJobId(e.target.value)
            setPage(0)
          }}
        >
          <option value="">All open openings</option>
          {jobs.map((j) => (
            <option key={j.id} value={j.id}>
              {j.title}
            </option>
          ))}
        </select>
      </div>
      {notice && (
        <div role="status" className="alert alert-info">
          {notice}
        </div>
      )}
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <ul className="list-rows" aria-label="Start the next step">
        {!flow && !error && <li className="muted">Loading…</li>}
        {flow?.rows.length === 0 && (
          <li className="muted">{flow.need ? 'Nobody is ready for this step yet.' : 'No candidates found in the open openings.'}</li>
        )}
        {flow?.rows.map((r) => (
          <li key={r.applicationId} className="list-row">
            <div>
              <Link className="list-name" to={`/candidates/${r.applicationId}`}>
                {r.name}
              </Link>
              <div className="muted">
                {[r.jobTitle, r.step, r.fit === null ? null : `Résumé match ${r.fit}%`, r.next || r.waitingOn === '—' ? null : `waiting on ${r.waitingOn}`]
                  .filter(Boolean)
                  .join(' · ')}
              </div>
            </div>
            <div className="row">
              <Button
                size="sm"
                variant="ghost"
                aria-expanded={expanded === r.applicationId}
                aria-label={`All steps for ${r.name}`}
                onClick={() => {
                  setExpanded(expanded === r.applicationId ? null : r.applicationId)
                  if (expanded) load()
                }}
              >
                All steps
              </Button>
              {r.next && (
                <Button size="sm" aria-label={`${START[r.next].button}: ${r.name}`} onClick={() => void start(r, r.next!)}>
                  {START[r.next].button}
                </Button>
              )}
            </div>
            {expanded === r.applicationId && (
              <div className="list-row-wide">
                {/* The list itself is read again when this closes, so the candidate doesn't vanish from under the result. */}
                <AllSteps canMessage={canMessage} applicationId={r.applicationId} onChanged={onStarted} />
              </div>
            )}
          </li>
        ))}
      </ul>
      {flow && flow.pages > 1 && (
        <nav className="row" aria-label="Pages" style={{ justifyContent: 'space-between', marginTop: 10 }}>
          <span className="muted">
            {flow.total} candidates · page {flow.page + 1} of {flow.pages}
          </span>
          <span className="row">
            <Button size="sm" variant="secondary" disabled={flow.page === 0} onClick={() => setPage(flow.page - 1)}>
              ‹ Previous
            </Button>
            <Button size="sm" variant="secondary" disabled={flow.page >= flow.pages - 1} onClick={() => setPage(flow.page + 1)}>
              Next ›
            </Button>
          </span>
        </nav>
      )}
      {starting && (
        <StartStep
          row={starting.row}
          step={starting.step}
          onDone={(message) => {
            setNotice(`${starting.row.name}: ${message}`)
            setStarting(null)
            changed()
          }}
          onSent={changed}
          onClose={() => setStarting(null)}
        />
      )}
    </Card>
  )
}

/** The same steps and buttons as the candidate's page, opened in the list. */
function AllSteps({ applicationId, canMessage, onChanged }: { applicationId: string; canMessage: boolean; onChanged: () => void }) {
  const [shown, setShown] = useState<{ row: ApplicationRow; steps: JourneyStep[] } | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    Promise.all([getApplication(applicationId), getJourney(applicationId)])
      .then(([row, journey]) => setShown({ row, steps: journey.steps }))
      .catch((e: unknown) => setError(failed(e, 'Could not load the steps')))
  }, [applicationId])
  useEffect(load, [load])

  if (error)
    return (
      <div role="alert" className="alert alert-error">
        {error}
      </div>
    )
  if (!shown) return <p className="muted">Loading…</p>
  return (
    <CandidateSteps
      row={shown.row}
      steps={shown.steps}
      canEdit
      canMessage={canMessage}
      onChanged={() => {
        load()
        onChanged()
      }}
    />
  )
}
