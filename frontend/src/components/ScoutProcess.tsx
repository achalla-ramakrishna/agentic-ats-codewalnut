import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { previewScout, type ScoutPreview } from '../api/autopilot'
import { stepName } from './hiringSteps'
import { Badge, Button, Card } from './ui'

/** So many names stand in the line itself; the whole list is one press away. */
const A_FEW = 5

/**
 * INT-61: Scout runs the hiring process of this opening: the rules of every step, what it would do now, and one button to turn it on or
 * off. Looking at it changes and sends nothing.
 */
export function ScoutProcess({
  jobId,
  on,
  busy,
  canStart,
  version,
  onSwitch,
}: {
  jobId: string
  on: boolean
  busy: boolean
  /** It has a Google account to send from. */
  canStart: boolean
  /** Goes up when something was saved or done, so the list is read again. */
  version: number
  onSwitch: (on: boolean) => void
}) {
  const [preview, setPreview] = useState<ScoutPreview | null>(null)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => {
    previewScout(jobId).then(
      (p) => {
        setPreview(p)
        setError(null)
      },
      (e: unknown) => setError(e instanceof Error ? e.message : 'Could not load what Scout would do'),
    )
  }, [jobId, version])

  return (
    <Card>
      <div className="stack" style={{ gap: 10 }}>
        <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
          <h3 style={{ margin: 0 }}>Scout runs the hiring process</h3>
          <Badge tone={on ? 'primary' : 'neutral'}>{on ? 'On' : 'Off'}</Badge>
        </div>
        <p style={{ margin: 0 }}>
          From the résumé to the 15 min call, Scout does everything by itself: nobody has to press anything. Whoever passes both tests comes to
          you for the call. Nobody is rejected: who scores too low, or doesn’t
          answer a reminder, leaves the ladder for the talent pool.
        </p>
        {error && (
          <p role="alert" className="alert alert-error">
            {error}
          </p>
        )}
        {!preview && !error && <p className="muted">Loading…</p>}
        {preview && (
          <>
            <ol className="scout-rules" aria-label="The rules">
              {preview.rules.map((r) => (
                <li key={r.step}>
                  <strong>{stepName(r.step)}</strong>
                  <span>{r.text}</span>
                </li>
              ))}
            </ol>
            <strong>{on ? 'What Scout does next' : 'What Scout would do now'}</strong>
            {preview.doing.length === 0 ? (
              <p className="muted" style={{ margin: 0 }}>
                Nothing: everyone waits for a test, or for you.
              </p>
            ) : (
              <ul className="scout-doing" aria-label="What Scout does">
                {preview.doing.map((d) => (
                  <li key={d.kind}>
                    <details>
                      <summary>
                        {d.label}: <strong>{d.who.length}</strong>{' '}
                        <span className="muted">
                          {d.who
                            .slice(0, A_FEW)
                            .map((w) => w.name)
                            .join(', ')}
                          {d.who.length > A_FEW && ` and ${d.who.length - A_FEW} more`}
                        </span>
                      </summary>
                      <ul className="scout-who" aria-label={d.label}>
                        {d.who.map((w) => (
                          <li key={w.applicationId}>
                            <Link to={`/candidates/${w.applicationId}`}>{w.name}</Link>
                            {w.why && <span className="muted"> {w.why}</span>}
                          </li>
                        ))}
                      </ul>
                    </details>
                  </li>
                ))}
              </ul>
            )}
            <p className="muted" style={{ margin: 0 }}>
              {preview.emails} {preview.emails === 1 ? 'email' : 'emails'} to candidates, at most {preview.perDay} a day, Monday to Friday from 9 AM to 6 PM.
            </p>
          </>
        )}
        <div className="row">
          {on ? (
            <Button variant="secondary" disabled={busy} onClick={() => onSwitch(false)}>
              Turn Scout off
            </Button>
          ) : (
            <Button
              disabled={busy || !canStart || !preview}
              onClick={() => {
                if (window.confirm('Scout will email candidates of this opening from now on, without asking you each time. Turn it on?')) onSwitch(true)
              }}
            >
              Turn Scout on
            </Button>
          )}
          {!on && !canStart && <span className="muted">Connect the account it sends from first.</span>}
        </div>
      </div>
    </Card>
  )
}
