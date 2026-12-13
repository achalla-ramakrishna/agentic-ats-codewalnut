import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { myInduction, sessionTime, type MyInduction, type MySession } from '../api/induction'
import { formatDate } from '../api/onboarding'
import { Badge, Card, PageHeader } from '../components/ui'
import './Onboarding.css'
import '../components/InductionPanel.css'

/** The next session still to happen, or the first one not done. */
function nextSession(sessions: MySession[]): MySession | undefined {
  const now = Date.now()
  return (
    sessions.find((s) => s.startsAt && new Date(s.startsAt).getTime() > now && !s.done) ??
    sessions.find((s) => !s.done)
  )
}

/** What the mentor should do next for this new hire, in a few words. */
function nextStep(i: MyInduction): string {
  const toReview = i.sessions.filter((s) => s.reviewWaiting).length
  if (toReview) return toReview === 1 ? '1 exercise to review' : `${toReview} exercises to review`
  const unscheduled = i.sessions.filter((s) => !s.done && s.status === 'PLANNED').length
  if (unscheduled) return unscheduled === 1 ? '1 session to schedule' : `${unscheduled} sessions to schedule`
  if (i.total > 0 && i.done === i.total) return 'Induction done'
  return 'On track'
}

/**
 * ONB-35: the new hires someone mentors, with how far their induction is and what to do next. Mentors schedule the
 * sessions, share materials and review the quizzes and exercises from each new hire's induction.
 */
export function MyNewHiresPage() {
  const [items, setItems] = useState<MyInduction[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    myInduction()
      .then((all) => setItems(all.filter((i) => i.mentor)))
      .catch((e) => setError(e instanceof Error ? e.message : 'Could not load your new hires'))
  }, [])

  return (
    <div className="stack">
      <PageHeader
        title="My new hires"
        description="New joinees you mentor. Schedule their induction sessions, share materials and review their work, so they're ready on Day 1."
      />
      {error && (
        <p className="form-error" role="alert">
          {error}
        </p>
      )}
      {items && items.length === 0 && (
        <Card>
          <p className="muted">No one yet. When HR names you as a new hire's mentor, they appear here and you get an email.</p>
        </Card>
      )}
      {items?.map((i) => {
        const percent = i.total ? Math.round((100 * i.done) / i.total) : 0
        const next = nextSession(i.sessions)
        const step = nextStep(i)
        return (
          <Card key={i.packetId}>
            <div className="stack">
              <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap', gap: 'var(--space-2)' }}>
                <div>
                  <h2 style={{ margin: 0 }}>{i.newHireName}</h2>
                  <span className="muted">
                    {[i.clientName, i.joiningDate ? `joins ${formatDate(i.joiningDate)}` : null].filter(Boolean).join(' · ')}
                  </span>
                </div>
                <Link className="btn btn-primary btn-sm" to={`/onboarding/induction/${i.packetId}?from=mentoring`}>
                  Open induction
                </Link>
              </div>
              <div
                className="onb-progress"
                role="meter"
                aria-valuemin={0}
                aria-valuemax={100}
                aria-valuenow={percent}
                aria-label={`${i.done} of ${i.total} sessions done`}
              >
                <div className="onb-progress-bar">
                  <span style={{ width: `${percent}%` }} />
                </div>
                <span className="muted">
                  {i.done} of {i.total} sessions done
                </span>
              </div>
              <p style={{ margin: 0 }}>
                <Badge tone={step === 'On track' || step === 'Induction done' ? 'neutral' : 'primary'}>{step}</Badge>
                {next && (
                  <span className="muted">
                    {' '}
                    Next: {next.title}
                    {next.startsAt ? ` · ${sessionTime(next.startsAt)}` : ' · not scheduled yet'}
                  </span>
                )}
              </p>
              <ul className="induction-mine">
                {i.sessions.map((s) => (
                  <li key={s.id}>
                    {s.done ? '✓ ' : ''}
                    {s.title}
                    <span className="muted">
                      {' · '}
                      {s.startsAt ? sessionTime(s.startsAt) : s.statusLabel}
                    </span>
                    {s.reviewWaiting && <Badge tone="primary">Exercise to review</Badge>}
                  </li>
                ))}
              </ul>
            </div>
          </Card>
        )
      })}
    </div>
  )
}
