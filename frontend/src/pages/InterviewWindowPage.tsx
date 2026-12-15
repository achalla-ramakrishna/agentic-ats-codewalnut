import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { giveInterviewWindows, openInterviewWindow, type IrPublic, type IrWindow } from '../api/interviewRequests'
import { Button, Card } from '../components/ui'

/**
 * PIPE-40: the candidate's private link (no sign-in) to give up to three time windows for their personal interview.
 * The team then picks a time inside one and the Google Meet invite arrives by email.
 */
export function InterviewWindowPage() {
  const { token = '' } = useParams()
  const [data, setData] = useState<IrPublic | null>(null)
  const [windows, setWindows] = useState<IrWindow[]>([{ date: '', from: '10:00', to: '13:00' }])
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [editing, setEditing] = useState(false)

  useEffect(() => {
    openInterviewWindow(token)
      .then((d) => {
        setData(d)
        if (d.windows.length) setWindows(d.windows.map((w) => ({ date: w.date, from: w.from.slice(0, 5), to: w.to.slice(0, 5) })))
        setNote(d.note ?? '')
      })
      .catch((e: Error) => setError(e.message))
  }, [token])

  function update(i: number, patch: Partial<IrWindow>) {
    setWindows((ws) => ws.map((w, j) => (j === i ? { ...w, ...patch } : w)))
  }

  async function submit() {
    setBusy(true)
    setError(null)
    try {
      setData(await giveInterviewWindows(token, windows, note))
      setEditing(false)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save your windows')
    } finally {
      setBusy(false)
    }
  }

  const today = new Date().toISOString().slice(0, 10)
  const complete = windows.every((w) => w.date && w.from && w.to && w.from < w.to)

  return (
    <main style={{ maxWidth: 640, margin: '32px auto', padding: '0 16px' }} className="stack">
      <h1 style={{ margin: 0 }}>Your interview with CodeWalnut</h1>
      {error && (
        <p role="alert" className="alert alert-error">
          {error}
        </p>
      )}
      {!data && !error && <p className="muted">Loading…</p>}
      {data && (
        <Card>
          <div className="stack">
            <p style={{ margin: 0 }}>
              Hi {data.firstName}, thank you for your interest in the <strong>{data.jobTitle}</strong> role. We'd like to meet you for
              a personal interview of about {data.durationMinutes} minutes on Google Meet.
            </p>
            {data.status === 'SCHEDULED' && data.scheduledAt ? (
              <div className="alert alert-info">
                📅 Confirmed for{' '}
                <strong>
                  {new Date(data.scheduledAt).toLocaleString('en-IN', { dateStyle: 'full', timeStyle: 'short', timeZone: 'Asia/Kolkata' })}
                </strong>{' '}
                (India time). The calendar invite is in your email.
                {data.meetLink && (
                  <>
                    {' '}
                    <a href={data.meetLink} target="_blank" rel="noreferrer">
                      Join on Google Meet
                    </a>
                  </>
                )}
              </div>
            ) : data.status === 'CANCELLED' ? (
              <p className="muted">This interview request has been closed. If you have questions, reply to our email.</p>
            ) : data.status === 'WINDOWS_GIVEN' && !editing ? (
              <>
                <div className="alert alert-info">
                  Thanks! We have your times and will confirm one with a calendar invite by email.
                  <ul style={{ margin: '6px 0 0 18px' }}>
                    {data.windows.map((w) => (
                      <li key={`${w.date}${w.from}`}>
                        {new Date(`${w.date}T00:00`).toLocaleDateString('en-IN', { weekday: 'long', day: 'numeric', month: 'long' })},{' '}
                        {w.from.slice(0, 5)}–{w.to.slice(0, 5)}
                      </li>
                    ))}
                  </ul>
                </div>
                <div>
                  <Button variant="secondary" onClick={() => setEditing(true)}>
                    Change my times
                  </Button>
                </div>
              </>
            ) : (
              <>
                <p style={{ margin: 0 }}>
                  <strong>When suits you?</strong> Give up to three time windows over the next few days, India time. We'll pick a time
                  inside one of them.
                </p>
                {windows.map((w, i) => (
                  <div key={i} className="row" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                    <input type="date" min={today} value={w.date} onChange={(e) => update(i, { date: e.target.value })} aria-label={`Day ${i + 1}`} />
                    <span>from</span>
                    <input type="time" value={w.from} onChange={(e) => update(i, { from: e.target.value })} aria-label={`From ${i + 1}`} />
                    <span>to</span>
                    <input type="time" value={w.to} onChange={(e) => update(i, { to: e.target.value })} aria-label={`To ${i + 1}`} />
                    {windows.length > 1 && (
                      <Button size="sm" variant="ghost" onClick={() => setWindows((ws) => ws.filter((_, j) => j !== i))}>
                        Remove
                      </Button>
                    )}
                  </div>
                ))}
                {windows.length < 3 && (
                  <div>
                    <Button size="sm" variant="secondary" onClick={() => setWindows((ws) => [...ws, { date: '', from: '14:00', to: '17:00' }])}>
                      + Add another window
                    </Button>
                  </div>
                )}
                <label className="stack" style={{ gap: 4 }}>
                  <span>Anything we should know? (optional)</span>
                  <textarea rows={2} maxLength={1000} value={note} onChange={(e) => setNote(e.target.value)} aria-label="Note" />
                </label>
                <div>
                  <Button disabled={busy || !complete} onClick={submit}>
                    {busy ? 'Saving…' : 'Send my times'}
                  </Button>
                </div>
              </>
            )}
          </div>
        </Card>
      )}
    </main>
  )
}
