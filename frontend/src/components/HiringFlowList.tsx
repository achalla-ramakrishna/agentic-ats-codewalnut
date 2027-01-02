import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  getHiringFlow,
  getJourney,
  type FlowNeed,
  type FlowRow,
  type HiringFlow,
  type JourneyStep,
  type PlaceKey,
  type StartKey,
} from '../api/openingDashboard'
import { getApplication, moveStage, type ApplicationRow } from '../api/tracker'
import { CandidateSteps, START, StartStep } from './CandidateSteps'
import { HIRING_STEPS, stepName } from './hiringSteps'
import { useSyncVersion } from './HiringSync'
import { Button, Card } from './ui'

const failed = (e: unknown, text: string) => (e instanceof Error ? e.message : text)
const daysHere = (since: string) => {
  const days = Math.max(0, Math.floor((Date.now() - new Date(since).getTime()) / 86_400_000))
  return `here ${days === 1 ? '1 day' : `${days} days`}`
}

/**
 * INT-54, INT-56: the hiring steps, of one opening or all open ones: pick a step, see everyone who is at it, and start it with one
 * button. The search finds anyone in the open openings; All steps shows one candidate's whole flow in place.
 */
export function HiringFlowList({
  jobId,
  canStart,
  canMessage,
  onStarted,
}: {
  /** Empty: all open openings. */
  jobId: string
  canStart: boolean
  canMessage: boolean
  onStarted: () => void
}) {
  const [flow, setFlow] = useState<HiringFlow | null>(null)
  /** The numbers on the ladder; a search only counts whom it found, so it doesn't change these. */
  const [totals, setTotals] = useState<HiringFlow | null>(null)
  const [need, setNeed] = useState<FlowNeed | null>(null)
  const [typed, setTyped] = useState('')
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [starting, setStarting] = useState<{ row: ApplicationRow; step: StartKey } | null>(null)
  const [expanded, setExpanded] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const asked = useRef(0)
  const synced = useSyncVersion()

  useEffect(() => setPage(0), [jobId])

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
        if (!q) setTotals(f)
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

  /** INT-66: out of the talent pool, to the step they were at. */
  async function putBack(r: FlowRow) {
    setError(null)
    setNotice(null)
    try {
      await moveStage(r.applicationId, 'SOURCED', 'Back on the ladder')
      setNotice(`${r.name} is back on the ladder.`)
      changed()
    } catch (e) {
      setError(failed(e, 'Could not put this candidate back'))
    }
  }
  const chosen = flow?.need ?? null
  const coding = totals?.coding

  return (
    <Card>
      <StepLadder
        totals={totals}
        chosen={q ? null : chosen}
        onChoose={(key) => {
          setTyped('')
          setQ('')
          setNeed(key)
          setPage(0)
        }}
      />
      {flow?.rule && (
        <p className="ladder-rule">
          <strong>{chosen === 'POOL' ? 'Talent pool' : stepName(chosen)}:</strong> {flow.rule}{' '}
          {flow.late > 0 && (
            <strong className="late">
              {flow.late} {flow.late === 1 ? 'is' : 'are'} over the limit.
            </strong>
          )}
        </p>
      )}
      {chosen === 'CODING' && !!coding?.sent && (
        <p style={{ margin: '10px 0 0' }}>
          <strong>{coding.sent}</strong> sent · <strong>{coding.handedIn}</strong> handed in · <strong>{coding.toReview}</strong> to review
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
          placeholder="Find anyone by name, email or phone"
          value={typed}
          onChange={(e) => setTyped(e.target.value)}
          style={{ width: 'min(100%, 340px)' }}
        />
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
      <ul className="list-rows" aria-label="Candidates">
        {!flow && !error && <li className="muted">Loading…</li>}
        {flow?.rows.length === 0 && (
          <li className="muted">{flow.need === 'POOL' ? 'Nobody is in the talent pool.' : flow.need ? 'Nobody is at this step.' : jobId ? 'No candidates found in this opening.' : 'No candidates found in the open openings.'}</li>
        )}
        {flow?.rows.map((r) => (
          <li key={r.applicationId} className="list-row">
            <div>
              <Link className="list-name" to={`/candidates/${r.applicationId}`}>
                {r.name}
              </Link>
              <div className="muted">
                {[jobId ? null : r.jobTitle, r.step, r.fit === null ? null : `Résumé match ${r.fit}%`, r.next || r.waitingOn === '—' ? null : `waiting on ${r.waitingOn}`]
                  .filter(Boolean)
                  .join(' · ')}
                {r.since && (
                  <>
                    {' · '}
                    <span className={r.late ? 'late' : undefined}>
                      {daysHere(r.since)}
                      {r.late && ', over the limit'}
                    </span>
                  </>
                )}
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
              {canStart && r.next && (
                <Button size="sm" aria-label={`${START[r.next].button}: ${r.name}`} onClick={() => void start(r, r.next!)}>
                  {START[r.next].button}
                </Button>
              )}
              {canStart && chosen === 'POOL' && (
                <Button size="sm" variant="secondary" aria-label={`Put back on the ladder: ${r.name}`} onClick={() => void putBack(r)}>
                  Put back on the ladder
                </Button>
              )}
            </div>
            {expanded === r.applicationId && (
              <div className="list-row-wide">
                {/* The list itself is read again when this closes, so the candidate doesn't vanish from under the result. */}
                <AllSteps canEdit={canStart} canMessage={canMessage} applicationId={r.applicationId} onChanged={onStarted} />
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

/** What finishing each step is called on the ladder. */
const FINISHED: Record<PlaceKey, string> = {
  RESUME: 'checked',
  AI_INTERVIEW: 'taken',
  CODING: 'handed in',
  CALL: 'done',
  IN_PERSON: 'held',
  HR: 'held',
  OFFER: 'sent',
}

/** So few people per figure that a step never shows more than 60 of them. */
const PER_FIGURE = [1, 2, 5, 10, 20, 50, 100, 200, 500, 1000]

/**
 * INT-59: the steps as a ladder people stand on, the goal at the top: how many are on each one now, and how many finished it. Beside its
 * foot the talent pool (INT-66), for who stepped off it.
 */
function StepLadder({ totals, chosen, onChoose }: { totals: HiringFlow | null; chosen: FlowNeed | null; onChoose: (key: FlowNeed) => void }) {
  const ladder = totals?.ladder
  const pool = totals?.pool ?? 0
  const most = totals ? Math.max(pool, ...HIRING_STEPS.map((s) => totals.counts[s.key])) : 0
  const each = PER_FIGURE.find((n) => most / n <= 60) ?? Math.ceil(most / 60)
  const figures = (count: number) => Array.from({ length: Math.ceil(count / each) }, (_, i) => <i key={i} />)
  // The ladder is wider at the foot: 36% of its column at the goal, 96% at the first step.
  const width = (rung: number) => ({ width: `${36 + (60 * rung) / HIRING_STEPS.length}%` })
  return (
    <>
      <div className="ladder" role="group" aria-label="Steps">
        <svg className="ladder-rails" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
          <line x1="32" y1="0" x2="2" y2="100" />
          <line x1="68" y1="0" x2="98" y2="100" />
        </svg>
        <div className="ladder-rung goal">
          <div className="ladder-row">
            <span>
              Goal - Joined{' '}
              <span className="ladder-count">
                <strong>{ladder ? ladder.joined : '…'}</strong>
              </span>
            </span>
            <span className="ladder-stand" style={width(0)} aria-hidden="true">
              <svg className="ladder-flag" viewBox="0 0 30 40">
                <line x1="3" y1="2" x2="3" y2="40" />
                <path d="M4 3 L29 11 L4 19 Z" />
              </svg>
              {ladder && figures(ladder.joined)}
            </span>
          </div>
          <span>{ladder && ladder.seats !== null && `of ${ladder.seats} to fill`}</span>
        </div>
        {[...HIRING_STEPS].reverse().map(({ key, name }, i) => (
          <div key={key} className="ladder-rung">
            <button type="button" className="ladder-row" aria-pressed={chosen === key} onClick={() => onChoose(key)}>
              <span>
                {name}{' '}
                <span className="ladder-count">
                  <strong>{totals ? totals.counts[key] : '…'}</strong>
                  <small aria-hidden="true"> here now</small>
                </span>
              </span>
              <span className="ladder-stand" style={width(i + 1)} aria-hidden="true">
                {totals && figures(totals.counts[key])}
              </span>
            </button>
            <span>{ladder && `${ladder.finished[key]} ${FINISHED[key]}`}</span>
          </div>
        ))}
      </div>
      <button type="button" className="ladder-row ladder-pool" aria-pressed={chosen === 'POOL'} onClick={() => onChoose('POOL')}>
        <span>
          Talent pool{' '}
          <span className="ladder-count">
            <strong>{totals ? pool : '…'}</strong>
            <small aria-hidden="true"> off the ladder</small>
          </span>
        </span>
        <span className="ladder-stand" aria-hidden="true">
          {figures(pool)}
        </span>
        <small aria-hidden="true">not rejected</small>
      </button>
      {most > 0 && (
        <p className="muted ladder-note">{each === 1 ? 'Each figure is one person.' : `Each figure is up to ${each} people.`}</p>
      )}
    </>
  )
}

/** The same steps and buttons as the candidate's page, opened in the list. */
function AllSteps({
  applicationId,
  canEdit,
  canMessage,
  onChanged,
}: {
  applicationId: string
  canEdit: boolean
  canMessage: boolean
  onChanged: () => void
}) {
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
      canEdit={canEdit}
      canMessage={canMessage}
      onChanged={() => {
        load()
        onChanged()
      }}
    />
  )
}
