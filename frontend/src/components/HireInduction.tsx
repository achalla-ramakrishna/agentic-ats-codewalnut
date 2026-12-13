import { useState } from 'react'
import {
  hireMaterialUrl,
  sessionTime,
  submitExercise,
  takeQuiz,
  type HireInduction,
  type HireSession,
} from '../api/induction'
import { formatDate } from '../api/onboarding'
import { FileChips } from './OnboardingWork'
import { Badge, Button, Card } from './ui'
import './InductionPanel.css'

/**
 * The new hire's Induction Program in their portal (ONB-29..33): each session with its time and Meet link, the
 * materials and recording, a quiz to pass and an exercise to hand in.
 */
export function HireInductionCard({ initial }: { initial: HireInduction }) {
  const [induction, setInduction] = useState(initial)
  const firstOpen = induction.sessions.find((s) => !s.done)?.id ?? null
  const [open, setOpen] = useState<string | null>(firstOpen)

  function changed(session: HireSession) {
    setInduction((i) => {
      const sessions = i.sessions.map((s) => (s.id === session.id ? session : s))
      return { ...i, sessions, done: sessions.filter((s) => s.done).length }
    })
  }

  const percent = induction.total ? Math.round((100 * induction.done) / induction.total) : 0
  return (
    <Card className="stack" aria-label="Your induction program">
      <div className="induction-head">
        <div>
          <h2 style={{ margin: 0 }}>Your induction program</h2>
          <p className="muted" style={{ margin: 0 }}>
            Live sessions with CodeWalnut trainers so you are ready from Day 1.
            {induction.mentorName && (
              <>
                {' '}
                Your mentor is <strong>{induction.mentorName}</strong>
                {induction.mentorEmail && (
                  <>
                    {' '}
                    (<a href={`mailto:${induction.mentorEmail}`}>{induction.mentorEmail}</a>)
                  </>
                )}
                .
              </>
            )}
          </p>
        </div>
        <div className="stack" style={{ gap: 'var(--space-1)' }}>
          <strong>
            {induction.done} of {induction.total} sessions done
          </strong>
          <div className="induction-bar" aria-hidden="true">
            <span style={{ width: `${percent}%` }} />
          </div>
        </div>
      </div>
      <ol className="induction-sessions">
        {induction.sessions.map((s, i) => (
          <li key={s.id} className={`induction-session${s.done ? ' is-done' : ''}`}>
            <button
              type="button"
              className="induction-summary"
              aria-expanded={open === s.id}
              onClick={() => setOpen(open === s.id ? null : s.id)}
            >
              <span className="induction-num" aria-hidden="true">
                {s.done ? '✓' : i + 1}
              </span>
              <span className="induction-title">
                <strong>{s.title}</strong>
                <span className="muted">
                  {s.startsAt
                    ? sessionTime(s.startsAt)
                    : s.plannedDate
                      ? `Around ${formatDate(s.plannedDate)} · time to be confirmed`
                      : 'Time to be confirmed'}
                  {s.trainer ? ` · with ${s.trainer}` : ''}
                </span>
              </span>
              <span className="induction-badges">
                <Badge tone={s.done ? 'primary' : 'neutral'}>{s.statusLabel}</Badge>
              </span>
            </button>
            {open === s.id && <SessionBody session={s} onChanged={changed} />}
          </li>
        ))}
      </ol>
    </Card>
  )
}

function SessionBody({ session: s, onChanged }: { session: HireSession; onChanged: (s: HireSession) => void }) {
  return (
    <div className="induction-body stack">
      {s.description && <p style={{ margin: 0 }}>{s.description}</p>}
      {s.meetLink && s.status !== 'HELD' && (
        <div>
          <a className="btn btn-primary btn-sm" href={s.meetLink} target="_blank" rel="noreferrer">
            Join on Google Meet
          </a>{' '}
          <span className="muted">The invite is also in your calendar.</span>
        </div>
      )}
      {s.materials.length > 0 && (
        <div className="induction-block">
          <h4>Materials</h4>
          <FileChips files={s.materials} urlFor={(f) => hireMaterialUrl(s.id, f.id)} />
        </div>
      )}
      {(s.recordingUrl || s.earlier.length > 0) && (
        <div className="induction-block">
          <h4>Recording</h4>
          {s.recordingUrl && (
            <a href={s.recordingUrl} target="_blank" rel="noreferrer">
              Watch the recording of your session
            </a>
          )}
          {s.recordingSummary && (
            <div className="induction-summary-text">
              <p style={{ whiteSpace: 'pre-line' }}>{s.recordingSummary}</p>
            </div>
          )}
          {s.earlier.length > 0 && (
            <div>
              <span className="muted">
                {s.recordingUrl ? 'Earlier sessions' : 'Watch an earlier session to get ahead'}
              </span>
              <ul className="induction-earlier">
                {s.earlier.map((e) => (
                  <li key={e.recordingUrl}>
                    <a href={e.recordingUrl} target="_blank" rel="noreferrer">
                      {e.clientName ?? 'Recording'}
                      {e.heldAt ? ` · ${formatDate(e.heldAt.slice(0, 10))}` : ''}
                    </a>
                    {e.summary && <p className="muted" style={{ whiteSpace: 'pre-line', margin: 0 }}>{e.summary}</p>}
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      )}
      {s.quiz && <Quiz session={s} onChanged={onChanged} />}
      {s.exercise && <Exercise session={s} onChanged={onChanged} />}
    </div>
  )
}

function Quiz({ session: s, onChanged }: { session: HireSession; onChanged: (s: HireSession) => void }) {
  const quiz = s.quiz!
  const [answers, setAnswers] = useState<(number | null)[]>(quiz.questions.map(() => null))
  const [result, setResult] = useState<{ score: number; passed: boolean; wrong: string[] } | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [retaking, setRetaking] = useState(false)

  async function submit() {
    setBusy(true)
    setError(null)
    try {
      const r = await takeQuiz(s.id, answers as number[])
      setResult(r)
      setRetaking(false)
      onChanged(r.session)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send your answers')
    } finally {
      setBusy(false)
    }
  }

  if (quiz.passed && !retaking) {
    return (
      <div className="induction-block">
        <h4>Quiz</h4>
        <p>
          ✓ Passed with {quiz.score}%.{' '}
          {result === null && (
            <button type="button" className="link-button" onClick={() => setRetaking(true)}>
              Take it again
            </button>
          )}
        </p>
      </div>
    )
  }

  return (
    <div className="induction-block">
      <h4>Quiz</h4>
      <p className="muted">
        {quiz.questions.length} questions · pass mark {quiz.passMark}%
        {quiz.attempts > 0 && !quiz.passed && ` · last score ${quiz.score}%, try again`}
      </p>
      {quiz.questions.map((q, i) => (
        <fieldset key={q.id} className="induction-question" aria-label={`Question ${i + 1}`}>
          <strong>
            {i + 1}. {q.question}
            {result?.wrong.includes(q.id) && <span className="welcome-wrong"> · not quite</span>}
          </strong>
          {q.options.map((o, k) => (
            <label key={k} className="row induction-option">
              <input
                type="radio"
                name={`${s.id}-${q.id}`}
                checked={answers[i] === k}
                onChange={() => setAnswers(answers.map((a, j) => (j === i ? k : a)))}
              />
              <span>{o}</span>
            </label>
          ))}
        </fieldset>
      ))}
      {result && !result.passed && (
        <p role="status">
          You scored {result.score}%. Have another look at the questions marked “not quite” and try again.
        </p>
      )}
      {error && (
        <p className="form-error" role="alert">
          {error}
        </p>
      )}
      <div>
        <Button size="sm" disabled={busy || answers.some((a) => a === null)} onClick={() => void submit()}>
          {busy ? 'Checking…' : 'Check my answers'}
        </Button>
      </div>
    </div>
  )
}

function Exercise({ session: s, onChanged }: { session: HireSession; onChanged: (s: HireSession) => void }) {
  const exercise = s.exercise!
  const [answer, setAnswer] = useState(exercise.answer ?? '')
  const [link, setLink] = useState(exercise.link ?? '')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const editable = exercise.status !== 'ACCEPTED' && exercise.status !== 'SUBMITTED'

  async function submit() {
    setBusy(true)
    setError(null)
    try {
      onChanged(await submitExercise(s.id, answer, link))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send your exercise')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="induction-block">
      <h4>Exercise</h4>
      <p style={{ whiteSpace: 'pre-line' }}>{exercise.prompt}</p>
      {exercise.status && (
        <p>
          <Badge tone={exercise.status === 'ACCEPTED' ? 'primary' : exercise.status === 'SENT_BACK' ? 'danger' : 'neutral'}>
            {exercise.statusLabel}
          </Badge>
          {exercise.comment && <span> · {exercise.comment}</span>}
        </p>
      )}
      {editable ? (
        <>
          <label className="field">
            Your answer
            <textarea className="input" rows={4} value={answer} onChange={(e) => setAnswer(e.target.value)} />
          </label>
          <label className="field">
            Link (optional), e.g. your pull request
            <input
              className="input"
              placeholder="https://…"
              value={link}
              onChange={(e) => setLink(e.target.value)}
            />
          </label>
          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}
          <div>
            <Button size="sm" disabled={busy || (!answer.trim() && !link.trim())} onClick={() => void submit()}>
              {busy ? 'Sending…' : exercise.status === 'SENT_BACK' ? 'Send again' : 'Hand it in'}
            </Button>
          </div>
        </>
      ) : (
        <>
          {exercise.answer && <p className="muted" style={{ whiteSpace: 'pre-line' }}>{exercise.answer}</p>}
          {exercise.link && (
            <a href={exercise.link} target="_blank" rel="noreferrer">
              {exercise.link}
            </a>
          )}
        </>
      )}
    </div>
  )
}
