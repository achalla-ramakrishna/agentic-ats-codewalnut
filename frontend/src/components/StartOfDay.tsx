import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { getApplication, getStartOfDay, type ApplicationRow, type DayPeople, type DayPerson, type StartOfDay as Day } from '../api/tracker'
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

/** "waiting 12 days"; someone new isn't waiting for an answer, they were added. */
function wait(p: DayPerson, isNew: boolean): string | null {
  if (!p.since) return null
  const days = daysSince(p.since)
  if (isNew) return `added ${ago(days)}`
  return days === 0 ? 'since today' : `waiting ${long(days)}`
}

/**
 * PIPE-59: the hiring team's day starts here: who to contact first, why, and one button for what comes next. Nothing goes to
 * a candidate until the form behind the button is sent. version: goes up when something elsewhere on Home changed who is on it.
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

  const list = (title: string, hint: string, people: DayPeople, empty: string, isNew = false) => (
    <PeopleList key={`${title} ${jobId}`} title={title} hint={hint} people={people} empty={empty} isNew={isNew} onStart={(p) => void start(p)} onSpoke={canLog ? setSpoke : null} />
  )

  return (
    <Card>
      <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
        <h2 className="list-title">Start your day: who to contact first</h2>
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
        Nothing goes to a candidate until you send it.
        {day && day.contacted > 0 && ` ${day.contacted} contacted in the last two days ${day.contacted === 1 ? 'isn’t' : 'aren’t'} listed.`}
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
      {day && (
        <>
          {list('Closest to an offer', 'They wait for us.', day.closest, 'Nobody is waiting for you.')}
          {list('New people who fit best', 'Nobody has called them yet. Those we never wrote to come first.', day.fresh, 'Nobody new with a good match.', true)}
        </>
      )}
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
  title,
  hint,
  people,
  empty,
  isNew,
  onStart,
  onSpoke,
}: {
  title: string
  hint: string
  people: DayPeople
  empty: string
  isNew: boolean
  onStart: (p: DayPerson) => void
  onSpoke: ((p: DayPerson) => void) | null
}) {
  const [all, setAll] = useState(false)
  const shown = all ? people.people : people.people.slice(0, SHOWN)
  return (
    <section className="day-list">
      <h3 className="day-title">
        {title} {people.total > 0 && <span className="muted">({people.total})</span>}
        {people.total > 0 && <span className="day-hint muted"> {hint}</span>}
      </h3>
      {people.total === 0 ? (
        <p className="muted" style={{ margin: 0 }}>
          {empty}
        </p>
      ) : (
        <ol className="list-rows" aria-label={title}>
          {shown.map((p, i) => (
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
                  {[...p.why.slice(1), wait(p, isNew)].filter(Boolean).join(' · ')}
                  {p.phone && (
                    <>
                      {' · '}
                      <a href={`tel:${p.phone.replace(/[^+\d]/g, '')}`}>{p.phone}</a>
                    </>
                  )}
                </div>
              </div>
              <div className="row">
                {p.next && onSpoke && (
                  <Button size="sm" variant="ghost" aria-label={`Spoke to them: ${p.name}`} onClick={() => onSpoke(p)}>
                    Spoke to them
                  </Button>
                )}
                {p.next ? (
                  <Button size="sm" aria-label={`${p.action}: ${p.name}`} onClick={() => onStart(p)}>
                    {p.action}
                  </Button>
                ) : (
                  <Link className="btn btn-sm btn-primary" to={p.link!} aria-label={`${p.action}: ${p.name}`}>
                    {p.action}
                  </Link>
                )}
              </div>
            </li>
          ))}
        </ol>
      )}
      {!all && people.people.length > SHOWN && (
        <Button size="sm" variant="secondary" onClick={() => setAll(true)} aria-label={`Show more: ${title}`}>
          Show {people.people.length - SHOWN} more
        </Button>
      )}
      {all && people.total > people.people.length && <Link to="/interviews">See everyone on Hiring steps</Link>}
    </section>
  )
}
