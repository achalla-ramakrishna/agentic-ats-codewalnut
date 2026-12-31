import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { answerJoining, giveInterviewWindows, openInterviewWindow, type IrPublic, type IrWindow } from '../api/interviewRequests'
import type { JoiningPart } from '../api/joining'
import { Button, Card } from '../components/ui'

/** CAND-14: what tells us whether they will join, asked once, so the call can be about them. */
const QUESTIONS: { key: JoiningPart; ask: string; example?: string; most: number; optional?: boolean; type?: 'date' | 'long' }[] = [
  { key: 'availableFrom', ask: 'From which day can you join us?', most: 10, type: 'date' },
  { key: 'noticePeriod', ask: 'What is your notice period?', example: '30 days, or None', most: 200 },
  { key: 'currentPay', ask: 'What is your salary now, per year?', most: 200, optional: true },
  { key: 'expectedPay', ask: 'What salary do you expect, per year?', most: 200 },
  { key: 'otherOffers', ask: 'Do you have other offers?', example: 'None, or from whom and until when you have to answer', most: 500, type: 'long' },
  { key: 'goodToKnow', ask: 'Why are you looking for a change, and where do you want to work?', most: 1000, optional: true, type: 'long' },
]
const NO_ANSWERS = Object.fromEntries(QUESTIONS.map((q) => [q.key, ''])) as Record<JoiningPart, string>

/**
 * PIPE-40: the candidate's private link (no sign-in) to give up to three time windows for their call or interview, and to answer a few
 * questions about joining us. The team then picks a time inside one and the Google Meet invite arrives by email.
 */
export function InterviewWindowPage() {
  const { token = '' } = useParams()
  const [data, setData] = useState<IrPublic | null>(null)
  const [windows, setWindows] = useState<IrWindow[]>([{ date: '', from: '10:00', to: '13:00' }])
  const [note, setNote] = useState('')
  const [answers, setAnswers] = useState(NO_ANSWERS)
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

  /** The answers first: once they are kept they aren't asked again, also when a time has to be put right. */
  async function submit(times: boolean) {
    setBusy(true)
    setError(null)
    try {
      if (data?.asksJoining) setData(await answerJoining(token, answers))
      if (times) setData(await giveInterviewWindows(token, windows, note))
      setEditing(false)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save this')
    } finally {
      setBusy(false)
    }
  }

  const today = new Date().toISOString().slice(0, 10)
  const answered = !data?.asksJoining || QUESTIONS.every((q) => q.optional || answers[q.key].trim())
  const complete = windows.every((w) => w.date && w.from && w.to && w.from < w.to) && answered
  const call = data?.round === 'SCREENING'
  const questions = data?.asksJoining && (
    <Questions today={today} answers={answers} onChange={(key, text) => setAnswers((all) => ({ ...all, [key]: text }))} />
  )

  return (
    <main style={{ maxWidth: 640, margin: '32px auto', padding: '0 16px' }} className="stack">
      <h1 style={{ margin: 0 }}>Your {call ? 'call' : 'interview'} with CodeWalnut</h1>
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
              Hi {data.firstName}, thank you for your interest in the <strong>{data.jobTitle}</strong> role. We'd like to meet you for{' '}
              {call ? 'an introductory call' : data.round === 'HR' ? 'a conversation with our HR team' : 'a personal interview'} of about{' '}
              {data.durationMinutes} minutes on Google Meet.
            </p>
            {data.status === 'SCHEDULED' && data.scheduledAt ? (
              <>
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
              {questions && (
                <>
                  {questions}
                  <div>
                    <Button disabled={busy || !answered} onClick={() => void submit(false)}>
                      {busy ? 'Saving…' : 'Send my answers'}
                    </Button>
                  </div>
                </>
              )}
              </>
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
                {questions && (
                  <>
                    {questions}
                    <div>
                      <Button disabled={busy || !answered} onClick={() => void submit(false)}>
                        {busy ? 'Saving…' : 'Send my answers'}
                      </Button>
                    </div>
                  </>
                )}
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
                {questions}
                <div>
                  <Button disabled={busy || !complete} onClick={() => void submit(true)}>
                    {busy ? 'Saving…' : questions ? 'Send my times and answers' : 'Send my times'}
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

function Questions({ today, answers, onChange }: { today: string; answers: Record<JoiningPart, string>; onChange: (key: JoiningPart, text: string) => void }) {
  return (
    <section className="stack" aria-labelledby="joining-questions">
      <div>
        <h2 id="joining-questions" style={{ margin: 0 }}>
          A few questions before we speak
        </h2>
        <p className="muted" style={{ margin: '4px 0 0' }}>
          So we can use the time to get to know you. Only the people who hire at CodeWalnut see your answers.
        </p>
      </div>
      {QUESTIONS.map(({ key, ask, example, most, optional, type }) => {
        const shared = { value: answers[key], maxLength: most, placeholder: example, onChange: (e: { target: { value: string } }) => onChange(key, e.target.value) }
        return (
          <label className="field" key={key}>
            <span>
              {ask}
              {optional && ' (optional)'}
            </span>
            {type === 'long' ? (
              <textarea className="textarea" rows={2} style={{ minHeight: 0, font: 'inherit' }} required={!optional} {...shared} />
            ) : (
              <input className="input" type={type ?? 'text'} min={type && today} required={!optional} {...shared} />
            )}
          </label>
        )
      })}
    </section>
  )
}
