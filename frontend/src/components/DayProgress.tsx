import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { setStepStatus } from '../api/openingDashboard'
import { addNote, getDayProgress, moveStage, type DayProgress as Progress, type ProgressPerson, type Tone } from '../api/tracker'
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
  ['STOP', 'Not passed or rejected'],
]
const Dot = ({ tone }: { tone: Tone }) => (tone === 'PLAIN' ? null : <span className={`day-dot day-dot-${tone.toLowerCase()}`} aria-hidden="true" />)

/** PIPE-67: what a person's status can become in the row. Passed is about the step they are at. */
const STATUS = ['PASSED', 'ON_HOLD', 'REJECTED'] as const
type Status = (typeof STATUS)[number]

/** The day is a date without a time, so it reads the same wherever the browser is. */
const dayName = (day: string) =>
  new Date(`${day}T00:00:00Z`).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' })
const shortDay = (at: string) => new Date(at).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', timeZone: 'Asia/Kolkata' })

/**
 * PIPE-65: what happened today. PIPE-69: one numbered table: who waits for the hiring team's decision first, then everybody else who
 * is under way, each with a coloured status, what is next and notes. PIPE-67: a tracker: the status changes and a note is added in
 * the row. Looking at it sends nothing and changes nothing.
 * onSaved: something was saved, so the rest of Home can catch up.
 */
export function DayProgress({ onSaved }: { onSaved?: () => void }) {
  const [day, setDay] = useState<Progress | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [writing, setWriting] = useState(false)
  const asked = useRef(0)
  const synced = useSyncVersion()

  const load = useCallback(() => {
    const mine = ++asked.current
    getDayProgress()
      .then((d) => {
        if (mine !== asked.current) return
        setDay(d)
        setError(null)
      })
      .catch((e: unknown) => mine === asked.current && setError(e instanceof Error ? e.message : 'Could not load the progress of the day'))
  }, [])
  useEffect(load, [load, synced])

  function saved(message: string) {
    setNotice(message)
    load()
    onSaved?.()
  }

  return (
    <Card>
      <div className="row" style={{ justifyContent: 'space-between' }}>
        <h2 className="list-title">Progress of the day</h2>
        <Button size="sm" variant="secondary" onClick={() => setWriting(true)}>
          Daily updates by email
        </Button>
      </div>
      {writing && <DailyUpdates onClose={() => setWriting(false)} onSent={saved} />}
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
                [day.waiting.total, 'Waiting for your decision'],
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
          <People people={[...day.waiting.people, ...day.others.people]} total={day.waiting.total + day.others.total} onSaved={saved} />
        </>
      )}
    </Card>
  )
}

function People({ people, total, onSaved }: { people: ProgressPerson[]; total: number; onSaved: (message: string) => void }) {
  const [all, setAll] = useState(false)
  if (people.length === 0) return <p className="muted day-list">Nobody is under way yet.</p>
  return (
    <section className="day-list">
      <ul className="day-legend" aria-label="What the colours mean">
        {LEGEND.map(([tone, what]) => (
          <li key={tone}>
            <Dot tone={tone} />
            {what}
          </li>
        ))}
      </ul>
      <div className="day-table">
        <div className="day-row day-head" aria-hidden="true">
          <span>No.</span>
          <span>Candidate</span>
          <span>Status</span>
          <span>What next</span>
          <span>Notes</span>
        </div>
        <ol className="day-people" aria-label="Candidates">
          {(all ? people : people.slice(0, SHOWN)).map((p, i) => (
            <Row key={p.applicationId} no={i + 1} person={p} onSaved={onSaved} />
          ))}
        </ol>
      </div>
      {!all && people.length > SHOWN && (
        <Button size="sm" variant="secondary" onClick={() => setAll(true)}>
          Show all {people.length}
        </Button>
      )}
      {(all || people.length <= SHOWN) && total > people.length && <Link to="/candidates">See everyone on Candidates</Link>}
    </section>
  )
}

/** PIPE-67: choose a status, write a note, or both, and save. The candidate isn't told. */
function Row({ no, person: p, onSaved }: { no: number; person: ProgressPerson; onSaved: (message: string) => void }) {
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
      <textarea
        className="textarea form-text"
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
        {status !== '' && form}
      </div>
      <div className="day-next">
        <span className="day-label">What next</span>
        {(p.next.length ? p.next : ['None']).map((n) => (
          <div key={n}>{n}</div>
        ))}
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
