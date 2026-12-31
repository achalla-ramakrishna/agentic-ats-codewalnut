import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { setStepStatus } from '../api/openingDashboard'
import type { StartKey } from '../api/openingDashboard'
import { addNote, getApplication, getDayProgress, moveStage, type ApplicationRow, type DayAction, type DayProgress as Progress, type ProgressPerson, type Tone, type Turn } from '../api/tracker'
import { StartStep } from './CandidateSteps'
import { DailyUpdates } from './DailyUpdates'
import { HIRING_STEPS } from './hiringSteps'
import { useSyncVersion } from './HiringSync'
import { Button, Card } from './ui'

/** How many are shown first. */
const SHOWN = 10

/** PIPE-69: what the colours mean, in the words of the daily update. */
const LEGEND: [Tone, string][] = [
  ['WORK', 'Under way'],
  ['GOOD', 'Work received or step passed'],
  ['DATE', 'Interview booked'],
  ['WAIT', 'Needs action or on hold'],
  ['STOP', 'Rejected'],
]
const Dot = ({ tone }: { tone: Tone }) => (tone === 'PLAIN' ? null : <span className={`day-dot day-dot-${tone.toLowerCase()}`} aria-hidden="true" />)

/** PIPE-67: what a person's status can become in the row. Passed is about the step they are at. */
const STATUS = ['PASSED', 'ON_HOLD', 'REJECTED'] as const
type Status = (typeof STATUS)[number]

/** PIPE-72: who has to act, as the filter says it. */
const TURNS: [Turn, string][] = [
  ['US', 'Needs you'],
  ['CANDIDATE', 'Waiting for the candidate'],
  ['BOOKED', 'Interview booked'],
  ['OUT', 'On hold or rejected'],
]

const time = (at: string | null) => (at ? new Date(at).getTime() : Number.MAX_SAFE_INTEGER)
const first = (a: boolean, b: boolean) => Number(b) - Number(a)
const byScore = (a: ProgressPerson, b: ProgressPerson) => (b.score ?? -1) - (a.score ?? -1)
/** PIPE-72: nearest to an offer first; at the same distance who needs us, who asked something, the best code, the longest wait. */
const nearest = (a: ProgressPerson, b: ProgressPerson) =>
  a.distance - b.distance || first(a.turn === 'US', b.turn === 'US') || first(a.asked, b.asked) || byScore(a, b) || time(a.since) - time(b.since)
const ORDER = {
  near: ['Closest to an offer', nearest],
  wait: ['Waiting longest', (a, b) => first(a.turn !== 'OUT', b.turn !== 'OUT') || time(a.since) - time(b.since)],
  score: ['Best coding score', (a, b) => byScore(a, b) || nearest(a, b)],
  name: ['Name', (a, b) => a.name.localeCompare(b.name)],
} as const satisfies Record<string, readonly [string, (a: ProgressPerson, b: ProgressPerson) => number]>
type Order = keyof typeof ORDER

const words = (p: ProgressPerson) =>
  [p.name, p.phone?.replace(/[\s-]/g, ''), p.phone, p.jobTitle, p.status, ...p.next, ...p.what, p.starts, p.note?.text].filter(Boolean).join(' ').toLowerCase()

const all = (d: Progress) => [...d.waiting.people, ...d.others.people, ...d.closest.people]

/** The day is a date without a time, so it reads the same wherever the browser is. */
const dayName = (day: string) =>
  new Date(`${day}T00:00:00Z`).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' })
const shortDay = (at: string) => new Date(at).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', timeZone: 'Asia/Kolkata' })

/**
 * PIPE-65: what happened today. PIPE-69, PIPE-72: one numbered table of everybody on the way to an offer, the nearest first, each with a
 * coloured status, the action that is needed with its button, and notes; with a search, two filters and the order. PIPE-67: a tracker: the
 * status changes and a note is added in the row. Looking at it sends nothing and changes nothing.
 * onSaved: something was saved, so the rest of Home can catch up. onNeeds: who needs the hiring team, the closest to an offer first, for
 * Scout (ASK-11). version: changes when something was done elsewhere on Home.
 */
export function DayProgress({ onSaved, onNeeds, version }: { onSaved?: () => void; onNeeds?: (people: ProgressPerson[]) => void; version?: number }) {
  const [day, setDay] = useState<Progress | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [writing, setWriting] = useState(false)
  const [starting, setStarting] = useState<{ row: ApplicationRow; step: StartKey } | null>(null)
  const asked = useRef(0)
  const synced = useSyncVersion()

  const load = useCallback(() => {
    const mine = ++asked.current
    getDayProgress()
      .then((d) => {
        if (mine !== asked.current) return
        setDay(d)
        setError(null)
        onNeeds?.(all(d).filter((p) => p.turn === 'US').sort(nearest))
      })
      .catch((e: unknown) => mine === asked.current && setError(e instanceof Error ? e.message : 'Could not load the progress of the day'))
  }, [onNeeds])
  useEffect(load, [load, synced, version])

  function saved(message: string) {
    setNotice(message)
    load()
    onSaved?.()
  }

  async function start(p: ProgressPerson, step: StartKey) {
    setError(null)
    setNotice(null)
    try {
      setStarting({ row: await getApplication(p.applicationId), step })
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not open this candidate')
    }
  }

  const everybody = day ? all(day) : []

  return (
    <Card>
      <div className="row" style={{ justifyContent: 'space-between' }}>
        <h2 className="list-title">Progress of the day</h2>
        <Button size="sm" variant="secondary" onClick={() => setWriting(true)}>
          Daily updates by email
        </Button>
      </div>
      {writing && <DailyUpdates onClose={() => setWriting(false)} onSent={saved} />}
      {starting && (
        <StartStep
          row={starting.row}
          step={starting.step}
          onDone={(message) => {
            setStarting(null)
            saved(`${starting.row.name}: ${message}`)
          }}
          onSent={() => {
            load()
            onSaved?.()
          }}
          onClose={() => setStarting(null)}
        />
      )}
      {day && (
        <p className="muted" style={{ margin: '4px 0 12px' }}>
          {dayName(day.day)}
        </p>
      )}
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
      {!day && !error && <p className="muted">Loading…</p>}
      {day && (
        <>
          <ul className="day-counts" aria-label="Today in numbers">
            {(
              [
                [everybody.filter((p) => p.turn === 'US').length, 'Needs you'],
                [day.calls, 'Calls and interviews held'],
                [day.aiInterviews, 'AI interviews taken'],
                [day.assignmentsSent, 'Assignments sent'],
                [day.handedIn, 'Assignments handed in'],
                [day.rejected, 'Rejected'],
              ] as const
            ).map(([n, what]) => (
              <li key={what}>
                {what}: <strong>{n}</strong>
              </li>
            ))}
          </ul>
          <People people={everybody} total={day.waiting.total + day.others.total + day.closest.total} onSaved={saved} onStart={(p, step) => void start(p, step)} />
        </>
      )}
    </Card>
  )
}

function People({
  people,
  total,
  onSaved,
  onStart,
}: {
  people: ProgressPerson[]
  total: number
  onSaved: (message: string) => void
  onStart: (p: ProgressPerson, step: StartKey) => void
}) {
  const [all, setAll] = useState(false)
  const [search, setSearch] = useState('')
  const [jobId, setJobId] = useState('')
  const [turn, setTurn] = useState<Turn | ''>('')
  const [order, setOrder] = useState<Order>('near')
  if (people.length === 0) return <p className="muted day-list">Nobody is under way yet.</p>

  const openings = [...new Map(people.map((p) => [p.jobId, p.jobTitle]))].sort((a, b) => a[1].localeCompare(b[1]))
  const asked = search.trim().toLowerCase()
  const inOpening = people.filter((p) => !jobId || p.jobId === jobId)
  const found = inOpening
    .filter((p) => (!turn || p.turn === turn) && asked.split(/\s+/).every((w) => words(p).includes(w)))
    .sort(ORDER[order][1])
  const count = (t: Turn) => inOpening.filter((p) => p.turn === t).length

  return (
    <section className="day-list">
      <div className="day-tools" role="search" aria-label="Find in this table">
        <input className="input" type="search" aria-label="Search" placeholder="Search name, phone, status or note" value={search} onChange={(e) => setSearch(e.target.value)} />
        {openings.length > 1 && (
          <select className="select" aria-label="Opening" value={jobId} onChange={(e) => setJobId(e.target.value)}>
            <option value="">All openings</option>
            {openings.map(([id, title]) => (
              <option key={id} value={id}>
                {title}
              </option>
            ))}
          </select>
        )}
        <select className="select" aria-label="Who has to act" value={turn} onChange={(e) => setTurn(e.target.value as Turn | '')}>
          <option value="">Everyone ({inOpening.length})</option>
          {TURNS.map(([key, label]) => (
            <option key={key} value={key}>
              {label} ({count(key)})
            </option>
          ))}
        </select>
        <select className="select" aria-label="Order" value={order} onChange={(e) => setOrder(e.target.value as Order)}>
          {(Object.keys(ORDER) as Order[]).map((key) => (
            <option key={key} value={key}>
              {ORDER[key][0]}
            </option>
          ))}
        </select>
      </div>
      <ul className="day-legend" aria-label="What the colours mean">
        {LEGEND.map(([tone, what]) => (
          <li key={tone}>
            <Dot tone={tone} />
            {what}
          </li>
        ))}
      </ul>
      {found.length === 0 ? (
        <p className="muted" role="status">
          Nobody in this table fits. {asked && <Link to={`/candidates?q=${encodeURIComponent(search.trim())}`}>Search all candidates</Link>}
        </p>
      ) : (
        <div className="day-table">
          <div className="day-row day-head" aria-hidden="true">
            <span>No.</span>
            <span>Candidate</span>
            <span>Status</span>
            <span>Action</span>
            <span>Notes</span>
          </div>
          <ol className="day-people" aria-label="Candidates">
            {(all ? found : found.slice(0, SHOWN)).map((p, i) => (
              <Row key={p.applicationId} no={i + 1} person={p} onSaved={onSaved} onStart={onStart} />
            ))}
          </ol>
        </div>
      )}
      {!all && found.length > SHOWN && (
        <Button size="sm" variant="secondary" onClick={() => setAll(true)}>
          Show all {found.length}
        </Button>
      )}
      {(all || people.length <= SHOWN) && total > people.length && <Link to="/candidates">See everyone on Candidates</Link>}
    </section>
  )
}

/** PIPE-67: choose a status, write a note, or both, and save. The candidate isn't told. */
function Row({
  no,
  person: p,
  onSaved,
  onStart,
}: {
  no: number
  person: ProgressPerson
  onSaved: (message: string) => void
  onStart: (p: ProgressPerson, step: StartKey) => void
}) {
  const [status, setStatus] = useState<Status | ''>('')
  const [noting, setNoting] = useState(false)
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const step = HIRING_STEPS.find((s) => s.key === p.step)?.label
  const label = (key: Status) => (key === 'PASSED' ? `${step} passed` : key === 'ON_HOLD' ? 'On hold' : 'Rejected')

  function close() {
    setStatus('')
    setNoting(false)
    setNote('')
    setError(null)
  }

  async function save(e: FormEvent) {
    e.preventDefault()
    const text = note.trim()
    setBusy(true)
    setError(null)
    try {
      if (status === '') await addNote(p.applicationId, text, p.step ?? undefined)
      else if (status === 'PASSED') await setStepStatus(p.applicationId, p.step!, status, text || undefined)
      else await moveStage(p.applicationId, status, text || undefined)
      close()
      onSaved(`${p.name}: ${status === '' ? 'note saved.' : `${label(status)}. The candidate isn’t told.`}`)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save this')
    } finally {
      setBusy(false)
    }
  }

  const form = (
    <form className="day-update" onSubmit={(e) => void save(e)}>
      {status !== '' && <strong>{label(status)}</strong>}
      <textarea
        className="textarea form-text"
        autoFocus
        rows={2}
        maxLength={2000}
        required={status === '' || status === 'REJECTED'}
        aria-label={`Note about ${p.name}`}
        placeholder={status === 'REJECTED' ? 'Why? (needed)' : status === '' ? 'Your note' : 'Your note (optional)'}
        value={note}
        onChange={(e) => setNote(e.target.value)}
      />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div className="row">
        <Button size="sm" type="submit" disabled={busy} aria-label={`Save: ${p.name}`}>
          Save
        </Button>
        <Button size="sm" type="button" variant="ghost" onClick={close}>
          Cancel
        </Button>
      </div>
    </form>
  )

  return (
    <li className="day-row">
      <div className="day-no" aria-hidden="true">
        {no}
      </div>
      <div className="day-who">
        <Link className="day-name" to={`/candidates/${p.applicationId}`}>
          {p.name}
        </Link>
        {p.phone && (
          <div>
            <a href={`tel:${p.phone.replace(/[^+\d]/g, '')}`}>{p.phone}</a>
          </div>
        )}
        <div className="muted">{p.jobTitle}</div>
      </div>
      <div className={`day-status day-status-${p.tone.toLowerCase()}`}>
        <strong>
          <Dot tone={p.tone} />
          {p.status}
        </strong>
        {p.step && (
          <select className="input" aria-label={`Change the status of ${p.name}`} value={status} onChange={(e) => setStatus(e.target.value as Status | '')}>
            <option value="">Change status</option>
            {STATUS.map((key) => (
              <option key={key} value={key}>
                {label(key)}
              </option>
            ))}
          </select>
        )}
      </div>
      <div className="day-next">
        <span className="day-label">Action</span>
        {(p.next.length ? p.next : ['None']).map((n) => (
          <div key={n}>{n}</div>
        ))}
        {status !== '' ? (
          form
        ) : (
          (p.actions.length > 0 || p.reject) && (
            <div className="row day-actions">
              {p.actions.map((a, i) => (
                <Action key={a.label} action={a} name={p.name} main={i === 0 && p.turn === 'US'} onStart={(step) => onStart(p, step)} onPassed={() => setStatus('PASSED')} />
              ))}
              {p.reject && p.step && (
                <Button size="sm" variant="secondary" className="day-reject" aria-label={`Reject: ${p.name}`} onClick={() => setStatus('REJECTED')}>
                  Reject
                </Button>
              )}
            </div>
          )
        )}
      </div>
      <div className="day-notes">
        <span className="day-label">Notes</span>
        {p.what.map((w) => (
          <div key={w}>{w}</div>
        ))}
        {p.outcome && p.step && p.what.length > 0 && <div>Result: {p.outcome}</div>}
        {p.starts && <div>{p.starts}</div>}
        {p.note && (
          <div>
            Note: {p.note.text}{' '}
            <span className="muted">
              ({p.note.by ? `${p.note.by.split('@')[0]}, ` : ''}
              {shortDay(p.note.at)})
            </span>
          </div>
        )}
        {noting && status === '' ? (
          form
        ) : (
          <div className="row">
            <Button size="sm" type="button" variant="ghost" onClick={() => setNoting(true)} aria-label={`Add a note: ${p.name}`}>
              Add a note
            </Button>
            {p.feedback && (
              <Link className="btn btn-ghost btn-sm" to={p.feedback} aria-label={`Feedback form: ${p.name}`}>
                Feedback form
              </Link>
            )}
          </div>
        )}
      </div>
    </li>
  )
}

/** PIPE-72: one button for what comes next. Nothing is sent or changed before the form behind it is sent. */
function Action({ action: a, name, main, onStart, onPassed }: { action: DayAction; name: string; main: boolean; onStart: (step: StartKey) => void; onPassed: () => void }) {
  const look = main ? 'primary' : 'secondary'
  const label = `${a.label}: ${name}`
  return a.link ? (
    <Link className={`btn btn-sm btn-${look}`} to={a.link} aria-label={label}>
      {a.label}
    </Link>
  ) : (
    <Button size="sm" variant={look} aria-label={label} onClick={() => (a.start ? onStart(a.start) : onPassed())}>
      {a.label}
    </Button>
  )
}
