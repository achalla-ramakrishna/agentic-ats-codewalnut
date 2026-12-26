import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { ApiError } from '../api/client'
import { browserTimeZone, connectGoogleUrl, scheduleInterview, type HrRoundToBook, type Interview } from '../api/interviews'
import { useMe } from '../auth/AuthContext'
import { Button } from './ui'

const DURATIONS = [30, 45, 60]
const pad = (n: number) => String(n).padStart(2, '0')

/** Tomorrow at 11:00. */
function tomorrow(now = new Date()) {
  const d = new Date(now)
  d.setDate(d.getDate() + 1)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

/** INT-51: one candidate the interviewers accepted, with the HR round booked from here. */
export function HrRoundToBookRow({ row, onBooked }: { row: HrRoundToBook; onBooked: (i: Interview) => void }) {
  const [open, setOpen] = useState(false)
  return (
    <li className="list-row">
      <div>
        <strong>{row.candidateName}</strong>
        <div className="muted">
          {row.jobTitle} · accepted by {row.acceptedBy.join(', ')}
        </div>
      </div>
      <div className="row">
        {row.interviewId && (
          <Link className="btn btn-sm btn-secondary" to={`/interviews/${row.interviewId}/feedback`}>
            Interviewer’s feedback
          </Link>
        )}
        {!open && (
          <Button size="sm" onClick={() => setOpen(true)}>
            Book the HR round
          </Button>
        )}
      </div>
      {open && <BookHrRound row={row} onBooked={onBooked} onCancel={() => setOpen(false)} />}
    </li>
  )
}

function BookHrRound({ row, onBooked, onCancel }: { row: HrRoundToBook; onBooked: (i: Interview) => void; onCancel: () => void }) {
  const me = useMe()
  const [date, setDate] = useState(() => tomorrow())
  const [time, setTime] = useState('11:00')
  const [duration, setDuration] = useState(30)
  const [interviewers, setInterviewers] = useState(me.email)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [needsGoogle, setNeedsGoogle] = useState(false)

  async function submit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    const start = new Date(`${date}T${time}`)
    if (Number.isNaN(start.getTime())) {
      setError('Pick a date and time')
      return
    }
    const emails = interviewers
      .split(/[,;\s]+/)
      .map((s) => s.trim())
      .filter(Boolean)
    if (emails.length === 0) {
      setError('Say who holds the HR round')
      return
    }
    setBusy(true)
    try {
      onBooked(
        await scheduleInterview(row.applicationId, {
          title: `CodeWalnut HR round – ${row.jobTitle}`,
          startAt: start.toISOString(),
          durationMinutes: duration,
          timeZone: browserTimeZone(),
          interviewerEmails: emails,
          message: `Hi ${row.candidateName.trim().split(/\s+/)[0]},\n\nYou're through to the HR round for the ${row.jobTitle} role. We'd like to talk about the role, your joining date and any questions you have.`,
          round: 'HR',
        }),
      )
    } catch (e) {
      if (e instanceof ApiError && e.status === 428) setNeedsGoogle(true)
      setError(e instanceof Error ? e.message : 'Could not book the HR round')
      setBusy(false)
    }
  }

  return (
    <form className="stack list-row-wide" aria-label={`Book the HR round with ${row.candidateName}`} onSubmit={submit}>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
          {needsGoogle && (
            <>
              {' '}
              <a href={connectGoogleUrl('/interviews')}>Connect Google</a>
            </>
          )}
        </div>
      )}
      <div className="row" style={{ alignItems: 'flex-end' }}>
        <label className="field">
          Date
          <input className="input" type="date" required value={date} onChange={(e) => setDate(e.target.value)} />
        </label>
        <label className="field">
          Time
          <input className="input" type="time" required value={time} onChange={(e) => setTime(e.target.value)} />
        </label>
        <label className="field">
          Length
          <select className="select" value={duration} onChange={(e) => setDuration(Number(e.target.value))}>
            {DURATIONS.map((d) => (
              <option key={d} value={d}>
                {d} min
              </option>
            ))}
          </select>
        </label>
        <label className="field" style={{ flex: '1 1 220px' }}>
          Who holds it (emails)
          <input className="input" value={interviewers} onChange={(e) => setInterviewers(e.target.value)} />
        </label>
      </div>
      <p className="muted" style={{ margin: 0 }}>
        Google emails the invite with the Google Meet link to the candidate and to whoever holds the round.
      </p>
      <div className="row">
        <Button type="submit" disabled={busy}>
          {busy ? 'Booking…' : 'Book and send the invite'}
        </Button>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  )
}
