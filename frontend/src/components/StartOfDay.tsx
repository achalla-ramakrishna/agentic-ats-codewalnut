import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { getApplication, getStartOfDay, type ApplicationRow, type DayPerson, type StartOfDay as Day } from '../api/tracker'
import type { StartKey } from '../api/openingDashboard'
import { ContactForm } from './ContactForm'
import { useCan } from '../auth/AuthContext'
import { StartStep } from './CandidateSteps'
import { Dialog } from './Dialog'
import { useSyncVersion } from './HiringSync'
import { Button, Card } from './ui'

const SHOWN = 5
const failed = (e: unknown, text: string) => (e instanceof Error ? e.message : text)

const daysSince = (at: string) => Math.max(0, Math.floor((Date.now() - new Date(at).getTime()) / 86_400_000))
const long = (days: number) => (days === 1 ? '1 day' : `${days} days`)
const ago = (days: number) => (days === 0 ? 'today' : `${long(days)} ago`)

/**
 * PIPE-59, PIPE-72: the new people who fit best and nobody has called, with one button to arrange it. Whoever is further is in the
 * progress of the day above. Nothing goes to a candidate until the form behind the button is sent. version: goes up when something
 * elsewhere on Home changed who is on it.
 */
export function StartOfDay({ openings, version = 0 }: { openings: { id: string; title: string }[]; version?: number }) {
  const [day, setDay] = useState<Day | null>(null)
  const [jobId, setJobId] = useState('')
  const [starting, setStarting] = useState<{ row: ApplicationRow; step: StartKey } | null>(null)
  const [spoke, setSpoke] = useState<DayPerson | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const canLog = useCan('MESSAGE_CANDIDATES')
  const asked = useRef(0)
  const synced = useSyncVersion()

  const load = useCallback(() => {
    const mine = ++asked.current
    getStartOfDay(jobId)
      .then((d) => {
        if (mine !== asked.current) return
        setDay(d)
        setError(null)
      })
      .catch((e: unknown) => mine === asked.current && setError(failed(e, 'Could not load who to contact')))
  }, [jobId])
  useEffect(load, [load, synced, version])

  async function start(p: DayPerson) {
    setError(null)
    setNotice(null)
    try {
      setStarting({ row: await getApplication(p.applicationId), step: p.next! })
    } catch (e) {
      setError(failed(e, 'Could not open this candidate'))
    }
  }

  return (
    <Card>
      <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
        <h2 className="list-title">
          New people to start with{day && day.fresh.total > 0 && <span className="muted"> ({day.fresh.total})</span>}
        </h2>
        {openings.length > 1 && (
          <select className="select" aria-label="Opening" value={jobId} onChange={(e) => setJobId(e.target.value)} style={{ maxWidth: '100%' }}>
            <option value="">All open openings</option>
            {openings.map((j) => (
              <option key={j.id} value={j.id}>
                {j.title}
              </option>
            ))}
          </select>
        )}
      </div>
      <p className="muted" style={{ margin: '4px 0 0' }}>
        Nothing was started with them yet. In order of résumé match, good projects and who can join soonest. Nothing goes to a candidate
        until you send it.
      </p>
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
      {day && <PeopleList key={jobId} people={day.fresh} onStart={(p) => void start(p)} onSpoke={canLog ? setSpoke : null} />}
      {starting && (
        <StartStep
          row={starting.row}
          step={starting.step}
          onDone={(message) => {
            setNotice(`${starting.row.name}: ${message}`)
            setStarting(null)
            load()
          }}
          onSent={load}
          onClose={() => setStarting(null)}
        />
      )}
      {spoke && (
        <Dialog title={`Spoke to ${spoke.name}`} onClose={() => setSpoke(null)}>
          <ContactForm
            applicationId={spoke.applicationId}
            onClose={() => setSpoke(null)}
            onSaved={() => {
              setNotice(`${spoke.name}: saved in their history. They come back to this list in two days if the next step hasn’t started.`)
              setSpoke(null)
              load()
            }}
          />
        </Dialog>
      )}
    </Card>
  )
}

function PeopleList({
  people: { total, people },
  onStart,
  onSpoke,
}: {
  people: Day['fresh']
  onStart: (p: DayPerson) => void
  onSpoke: ((p: DayPerson) => void) | null
}) {
  const [all, setAll] = useState(false)
  if (total === 0) return <p className="muted day-list">Nobody new with a good match.</p>
  return (
    <section className="day-list">
      <ol className="list-rows" aria-label="New people to start with">
        {(all ? people : people.slice(0, SHOWN)).map((p, i) => (
          <li key={p.applicationId} className="list-row">
            <span className="day-no" aria-hidden="true">
              {i + 1}
            </span>
            <div className="day-who">
              <Link className="list-name" to={`/candidates/${p.applicationId}`}>
                {p.name}
              </Link>
              <span className="muted"> · {p.jobTitle}</span>
              <div>
                {p.why[0]}
                {p.emailedAt && <span title={new Date(p.emailedAt).toLocaleString()}> · emailed {ago(daysSince(p.emailedAt))}</span>}
              </div>
              <div className="muted">
                {[...p.why.slice(1), p.since && `added ${ago(daysSince(p.since))}`].filter(Boolean).join(' · ')}
                {p.phone && (
                  <>
                    {' · '}
                    <a href={`tel:${p.phone.replace(/[^+\d]/g, '')}`}>{p.phone}</a>
                  </>
                )}
              </div>
            </div>
            <div className="row">
              {onSpoke && (
                <Button size="sm" variant="ghost" aria-label={`Spoke to them: ${p.name}`} onClick={() => onSpoke(p)}>
                  Spoke to them
                </Button>
              )}
              {p.next ? (
                <Button size="sm" aria-label={`${p.action}: ${p.name}`} onClick={() => onStart(p)}>
                  {p.action}
                </Button>
              ) : (
                <Link className="btn btn-primary btn-sm" aria-label={`${p.action}: ${p.name}`} to={p.link ?? `/candidates/${p.applicationId}`}>
                  {p.action}
                </Link>
              )}
            </div>
          </li>
        ))}
      </ol>
      {!all && people.length > SHOWN && (
        <Button size="sm" variant="secondary" onClick={() => setAll(true)}>
          Show {people.length - SHOWN} more
        </Button>
      )}
      {all && total > people.length && <Link to="/interviews">See everyone on Hiring steps</Link>}
    </section>
  )
}
