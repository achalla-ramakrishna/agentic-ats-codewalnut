import { useState } from 'react'
import { Link } from 'react-router-dom'
import {
  cancelInterviewRequest,
  remindInterviewRequest,
  scheduleInterviewRequest,
  type InterviewRequest,
  type IrWindow,
} from '../api/interviewRequests'
import { ROUND_LABEL } from '../api/interviews'
import { Badge, Button, Card } from './ui'

const TONE: Record<string, 'neutral' | 'primary' | 'danger'> = {
  WAITING: 'neutral',
  WINDOWS_GIVEN: 'primary',
  SCHEDULED: 'primary',
  CANCELLED: 'danger',
}

function fmtWindow(w: IrWindow) {
  const d = new Date(`${w.date}T00:00`)
  return `${d.toLocaleDateString('en-IN', { weekday: 'short', day: 'numeric', month: 'short' })}, ${w.from.slice(0, 5)}–${w.to.slice(0, 5)}`
}

/**
 * PIPE-40: one interview being arranged. The candidate gives time windows from their link; an interviewer or the scheduler
 * picks a time inside one, and Grove sends the Google Meet invite to the candidate and the interviewers.
 */
export function InterviewRequestCard({ r, onChange }: { r: InterviewRequest; onChange: (message: string) => void }) {
  const [startsAt, setStartsAt] = useState(r.windows[0] ? `${r.windows[0].date}T${r.windows[0].from.slice(0, 5)}` : '')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const open = r.status === 'WAITING' || r.status === 'WINDOWS_GIVEN'

  async function run(action: () => Promise<string>) {
    setBusy(true)
    setError(null)
    try {
      onChange(await action())
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card>
      <div className="stack" style={{ gap: 8 }}>
        <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
          <div>
            <strong>{r.candidateName}</strong> <span className="muted">
              · {r.jobTitle}
              {r.round ? ` · ${ROUND_LABEL[r.round]}` : ''}
            </span>{' '}
            {r.aiScore != null && <span className="muted">· AI score {r.aiScore}</span>}
            {r.aiReviewId && (
              <>
                {' · '}
                <Link to={`/ai-reviews/${r.aiReviewId}`}>AI interview</Link>
              </>
            )}
          </div>
          <Badge tone={TONE[r.status] ?? 'neutral'}>{r.statusLabel}</Badge>
        </div>
        <div className="muted" style={{ fontSize: 13 }}>
          {r.durationMinutes} min with {r.interviewers.map((p) => p.name).join(', ')}
          {r.scheduler && <> · scheduled by {r.scheduler.name}</>}
        </div>
        {r.status === 'SCHEDULED' && r.scheduledAt && (
          <div>
            📅 {new Date(r.scheduledAt).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Kolkata' })} (India
            time)
            {r.meetLink && (
              <>
                {' · '}
                <a href={r.meetLink} target="_blank" rel="noreferrer">
                  Google Meet
                </a>
              </>
            )}
            {r.interviewId && (
              <>
                {' · '}
                <Link to={`/interviews/${r.interviewId}/feedback`}>Open interview</Link>
              </>
            )}
          </div>
        )}
        {r.status === 'WAITING' && <div className="muted">Waiting for the candidate to give their time windows.</div>}
        {r.windows.length > 0 && r.status !== 'SCHEDULED' && (
          <div>
            <strong>Their windows (India time):</strong>
            <ul style={{ margin: '4px 0 0 18px' }}>
              {r.windows.map((w) => (
                <li key={`${w.date}${w.from}`}>{fmtWindow(w)}</li>
              ))}
            </ul>
            {r.candidateNote && <div className="muted">“{r.candidateNote}”</div>}
          </div>
        )}
        {error && (
          <p role="alert" className="alert alert-error">
            {error}
          </p>
        )}
        {open && (
          <div className="row" style={{ gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
            {r.status === 'WINDOWS_GIVEN' && r.canSchedule && (
              <>
                <input
                  type="datetime-local"
                  value={startsAt}
                  onChange={(e) => setStartsAt(e.target.value)}
                  aria-label={`Interview time for ${r.candidateName}`}
                />
                <Button
                  size="sm"
                  disabled={busy || !startsAt}
                  onClick={() =>
                    run(async () => {
                      const booked = await scheduleInterviewRequest(r.id, startsAt)
                      return `Scheduled ${r.candidateName}: the Google Meet invite went to the candidate and the interviewers.${booked.notice ? ` ${booked.notice}` : ''}`
                    })
                  }
                >
                  📅 Schedule Google Meet
                </Button>
              </>
            )}
            {r.candidateLink && (
              <>
                <Button size="sm" variant="secondary" disabled={busy} onClick={() => run(async () => (await remindInterviewRequest(r.id)).message)}>
                  ✉️ Remind
                </Button>
                <Button
                  size="sm"
                  variant="secondary"
                  onClick={() => {
                    void navigator.clipboard?.writeText(r.candidateLink ?? '')
                    onChange(`Copied ${r.candidateName}'s link: paste it in WhatsApp or email.`)
                  }}
                >
                  🔗 Copy candidate's link
                </Button>
                <Button
                  size="sm"
                  variant="ghost"
                  disabled={busy}
                  onClick={() => {
                    if (!window.confirm(`Cancel the interview request for ${r.candidateName}?`)) return
                    void run(async () => {
                      await cancelInterviewRequest(r.id)
                      return `Cancelled the request for ${r.candidateName}.`
                    })
                  }}
                >
                  Cancel
                </Button>
              </>
            )}
          </div>
        )}
      </div>
    </Card>
  )
}
