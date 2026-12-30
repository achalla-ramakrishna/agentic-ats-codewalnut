import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { getDayProgress, type DayProgress as Progress, type ProgressPeople, type ProgressPerson } from '../api/tracker'
import { Dialog } from './Dialog'
import { useSyncVersion } from './HiringSync'
import { HIRING_STEPS } from './hiringSteps'
import { StepStatusForm } from './StepStatusForm'
import { Badge, Button, Card } from './ui'

const SHOWN = 5

/** The day is a date without a time, so it reads the same wherever the browser is. */
const dayName = (day: string) =>
  new Date(`${day}T00:00:00Z`).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'UTC' })

/**
 * PIPE-65: what happened today, and first who waits for the hiring team's decision, each with one button for it. Looking at it
 * sends nothing and changes nothing. onSaved: a result was saved, so the rest of Home can catch up.
 */
export function DayProgress({ onSaved }: { onSaved?: () => void }) {
  const [day, setDay] = useState<Progress | null>(null)
  const [saying, setSaying] = useState<ProgressPerson | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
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

  const step = saying && HIRING_STEPS.find((s) => s.key === saying.step)
  return (
    <Card>
      <h2 className="list-title">Progress of the day</h2>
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
          <People title="Waiting for your decision" people={day.waiting} empty="Nobody from today waits for a decision." onSay={setSaying} />
          {day.others.total > 0 && <People title="Also today" people={day.others} empty="" onSay={setSaying} />}
        </>
      )}
      {saying && step && (
        <Dialog title={`${step.label}: ${saying.name}`} onClose={() => setSaying(null)}>
          <StepStatusForm
            applicationId={saying.applicationId}
            step={{ key: step.key, label: step.label, mark: null }}
            name={saying.name}
            onClose={() => setSaying(null)}
            onDone={(message) => {
              setNotice(`${saying.name}: ${message}`)
              setSaying(null)
              load()
              onSaved?.()
            }}
          />
        </Dialog>
      )}
    </Card>
  )
}

function People({ title, people, empty, onSay }: { title: string; people: ProgressPeople; empty: string; onSay: (p: ProgressPerson) => void }) {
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
        <ul className="list-rows" aria-label={title}>
          {shown.map((p) => (
            <li key={p.applicationId} className="list-row">
              <div className="day-who">
                <Link className="list-name" to={`/candidates/${p.applicationId}`}>
                  {p.name}
                </Link>
                <span className="muted"> · {p.jobTitle}</span>
                {p.what.map((w) => (
                  <div key={w}>{w}</div>
                ))}
              </div>
              <div className="row">
                {p.outcome && <Badge>{p.outcome}</Badge>}
                {p.action &&
                  (p.link ? (
                    <Link className="btn btn-sm btn-primary" to={p.link} aria-label={`${p.action}: ${p.name}`}>
                      {p.action}
                    </Link>
                  ) : (
                    <Button size="sm" aria-label={`${p.action}: ${p.name}`} onClick={() => onSay(p)}>
                      {p.action}
                    </Button>
                  ))}
              </div>
            </li>
          ))}
        </ul>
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
