import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { setStepStatus } from '../api/openingDashboard'
import { addNote, getDayProgress, moveStage, type DayProgress as Progress, type ProgressPeople, type ProgressPerson } from '../api/tracker'
import { DailyUpdates } from './DailyUpdates'
import { useSyncVersion } from './HiringSync'
import { Badge, Button, Card } from './ui'

const SHOWN = 5

/** PIPE-67: what a person's status can become in the row. */
const STATUS = [
  { key: 'PASSED', label: 'Passed' },
  { key: 'ON_HOLD', label: 'On hold' },
  { key: 'REJECTED', label: 'Rejected' },
] as const
type Status = (typeof STATUS)[number]['key']

/** The day is a date without a time, so it reads the same wherever the browser is. */
const dayName = (day: string) =>
  new Date(`${day}T00:00:00Z`).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' })
const shortDay = (at: string) => new Date(at).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', timeZone: 'Asia/Kolkata' })

/**
 * PIPE-65: what happened today, and first who waits for the hiring team's decision. PIPE-66: with what has to happen next and who
 * does it. PIPE-67: a tracker: the status changes and a note is added in the row. Looking at it sends nothing and changes nothing.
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
          <People title="Waiting for your decision" people={day.waiting} empty="Nobody waits for a decision." onSaved={saved} />
          {day.others.total > 0 && <People title="Also today" people={day.others} empty="" onSaved={saved} />}
        </>
      )}
    </Card>
  )
}

function People({ title, people, empty, onSaved }: { title: string; people: ProgressPeople; empty: string; onSaved: (message: string) => void }) {
  const [all, setAll] = useState(false)
  const shown = all ? people.people : people.people.slice(0, SHOWN)
  return (
    <section className="day-list">
      <h3 className="day-title">
        {title} {people.total > 0 && <span className="muted">({people.total})</span>}
      </h3>
      {people.total === 0 ? (
        <p className="muted" style={{ margin: 0 }}>
          {empty}
        </p>
      ) : (
        <>
          <div className="day-row day-head" aria-hidden="true">
            <span>Candidate</span>
            <span>Next step</span>
            <span>Status</span>
          </div>
          <ul className="list-rows" aria-label={title}>
            {shown.map((p) => (
              <li key={p.applicationId} className="list-row day-row">
                <div className="day-who">
                  <Link className="list-name" to={`/candidates/${p.applicationId}`}>
                    {p.name}
                  </Link>
                  <span className="muted"> · {p.jobTitle}</span>
                  {p.what.map((w) => (
                    <div key={w}>{w}</div>
                  ))}
                  {p.note && (
                    <div className="day-note">
                      Note: {p.note.text}{' '}
                      <span className="muted">
                        ({p.note.by ? `${p.note.by.split('@')[0]}, ` : ''}
                        {shortDay(p.note.at)})
                      </span>
                    </div>
                  )}
                </div>
                <div className="day-next">
                  <span className="day-next-label">Next step</span>
                  {(p.next.length ? p.next : ['None']).map((n) => (
                    <div key={n}>{n}</div>
                  ))}
                </div>
                <Update person={p} onSaved={onSaved} />
              </li>
            ))}
          </ul>
        </>
      )}
      {!all && people.people.length > SHOWN && (
        <Button size="sm" variant="secondary" onClick={() => setAll(true)} aria-label={`Show more: ${title}`}>
          Show {people.people.length - SHOWN} more
        </Button>
      )}
      {(all || people.people.length <= SHOWN) && people.total > people.people.length && <Link to="/candidates">See everyone on Candidates</Link>}
    </section>
  )
}

/** PIPE-67: choose a status, write a note, or both, and save. The candidate isn't told. */
function Update({ person: p, onSaved }: { person: ProgressPerson; onSaved: (message: string) => void }) {
  const [status, setStatus] = useState<Status | ''>('')
  const [noting, setNoting] = useState(false)
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const open = noting || status !== ''
  const label = STATUS.find((s) => s.key === status)?.label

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
      onSaved(`${p.name}: ${label ? `${label.toLowerCase()}. The candidate isn’t told.` : 'note saved.'}`)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save this')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="day-update" onSubmit={(e) => void save(e)}>
      {p.step ? (
        <select className="input" aria-label={`Status of ${p.name}`} value={status} onChange={(e) => setStatus(e.target.value as Status | '')}>
          <option value="">{p.outcome ?? 'Waiting'}</option>
          {STATUS.filter((s) => s.label !== p.outcome).map((s) => (
            <option key={s.key} value={s.key}>
              {s.label}
            </option>
          ))}
        </select>
      ) : (
        p.outcome && <Badge>{p.outcome}</Badge>
      )}
      {open ? (
        <>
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
        </>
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
    </form>
  )
}
