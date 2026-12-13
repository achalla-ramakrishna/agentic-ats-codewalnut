import { useCallback, useEffect, useState } from 'react'
import {
  addMaterials,
  addSession,
  draftQuiz,
  getInduction,
  localInput,
  markHeld,
  materialUrl,
  removeMaterial,
  removeSession,
  reviewExercise,
  scheduleSession,
  sendReminder,
  sessionTime,
  setMentor,
  unscheduleSession,
  updateSession,
  type Induction,
  type Question,
  type QuestionInput,
  type Session,
  type SessionUpdate,
} from '../api/induction'
import { connectGoogleUrl } from '../api/interviews'
import { formatDate, type Person } from '../api/onboarding'
import { FileChips, UploadButton } from './OnboardingWork'
import { Badge, Button } from './ui'
import './InductionPanel.css'

const personLabel = (p: Person) => p.name ?? p.email

/**
 * The Induction Program of one packet (ONB-29..33): the mentor, and each session with its trainer, Meet invite,
 * materials, recording, quiz and exercise. Coordinators, the mentor and each session's trainer work here.
 */
export function InductionPanel({
  packetId,
  people,
  mentors,
  locked = false,
  onChanged,
}: {
  packetId: string
  /** Who can be mentor or trainer; omit when the viewer can't choose (they see names only). */
  people?: Person[]
  /** ONB-35: who can be mentor (the Onboarding mentor role); omit when the viewer can't choose. */
  mentors?: Person[]
  locked?: boolean
  onChanged?: () => void
}) {
  const [induction, setInduction] = useState<Induction | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [newTitle, setNewTitle] = useState('')
  const [open, setOpen] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      setInduction(await getInduction(packetId))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not load the induction')
    }
  }, [packetId])

  useEffect(() => {
    void load()
  }, [load])

  async function run(action: () => Promise<unknown>) {
    setError(null)
    try {
      const result = await action()
      if (result && typeof result === 'object' && 'sessions' in result) setInduction(result as Induction)
      else await load()
      onChanged?.()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save')
    }
  }

  if (!induction) return error ? <p className="form-error">{error}</p> : <p className="muted">Loading the induction…</p>
  const canPlan = induction.canManage && !locked

  return (
    <section className="induction stack" aria-label="Induction program">
      <div className="induction-head">
        <div className="stack" style={{ gap: 'var(--space-1)' }}>
          <strong>
            {induction.done} of {induction.total} sessions done
          </strong>
          <div className="induction-bar" aria-hidden="true">
            <span style={{ width: `${induction.percent}%` }} />
          </div>
        </div>
        <label className="field induction-mentor">
          Mentor
          {induction.canSetMentor && mentors && !locked ? (
            <select
              className="input"
              aria-label="Mentor"
              value={induction.mentor?.id ?? ''}
              onChange={(e) => void run(() => setMentor(packetId, e.target.value || null))}
            >
              <option value="">Choose a mentor</option>
              {induction.mentor && !mentors.some((p) => p.id === induction.mentor?.id) && (
                <option value={induction.mentor.id}>{personLabel(induction.mentor)}</option>
              )}
              {mentors.map((p) => (
                <option key={p.id} value={p.id}>
                  {personLabel(p)}
                </option>
              ))}
            </select>
          ) : (
            <span>{induction.mentor ? personLabel(induction.mentor) : 'Not chosen yet'}</span>
          )}
          {induction.canSetMentor && mentors && mentors.length === 0 && (
            <span className="muted">Give someone the Onboarding mentor role under Users first.</span>
          )}
        </label>
      </div>
      {induction.notice && (
        <p className="muted" role="status">
          {induction.notice}
        </p>
      )}
      {error && (
        <p className="form-error" role="alert">
          {error}
          {error.toLowerCase().includes('google') && (
            <>
              {' '}
              <a href={connectGoogleUrl(window.location.pathname)}>Connect Google</a>
            </>
          )}
        </p>
      )}

      <ol className="induction-sessions">
        {induction.sessions.map((s) => (
          <SessionCard
            key={`${s.id}-${s.status}-${s.exerciseStatus}-${s.title}`}
            packetId={packetId}
            session={s}
            people={people}
            locked={locked || !s.canEdit}
            canRemove={canPlan}
            usesAi={induction.usesAi}
            open={open === s.id}
            onToggle={() => setOpen(open === s.id ? null : s.id)}
            run={run}
          />
        ))}
      </ol>

      {canPlan && (
        <form
          className="row induction-add"
          onSubmit={(e) => {
            e.preventDefault()
            if (!newTitle.trim()) return
            void run(() => addSession(packetId, newTitle.trim())).then(() => setNewTitle(''))
          }}
        >
          <input
            className="input"
            aria-label="New session"
            placeholder="Add a session, e.g. Sabre security rules"
            value={newTitle}
            onChange={(e) => setNewTitle(e.target.value)}
          />
          <Button type="submit" variant="secondary" size="sm" disabled={!newTitle.trim()}>
            + Add session
          </Button>
        </form>
      )}
    </section>
  )
}

function SessionCard({
  packetId,
  session: s,
  people,
  locked,
  canRemove,
  usesAi,
  open,
  onToggle,
  run,
}: {
  packetId: string
  session: Session
  people?: Person[]
  locked: boolean
  canRemove: boolean
  usesAi: boolean
  open: boolean
  onToggle: () => void
  run: (action: () => Promise<unknown>) => Promise<void>
}) {
  const save = (update: SessionUpdate) => run(() => updateSession(packetId, s.id, update))
  const [description, setDescription] = useState(s.description ?? '')
  const [when, setWhen] = useState(s.startsAt ? localInput(s.startsAt) : s.plannedDate ? `${s.plannedDate}T10:00` : '')
  const [recording, setRecording] = useState(s.recordingUrl ?? '')
  const [transcript, setTranscript] = useState('')
  const [prompt, setPrompt] = useState(s.exercisePrompt ?? '')
  const [good, setGood] = useState(s.exerciseGood ?? '')
  const [comment, setComment] = useState('')

  const whenLabel = s.startsAt
    ? sessionTime(s.startsAt)
    : s.plannedDate
      ? `Planned ${formatDate(s.plannedDate)}`
      : 'No date yet'

  return (
    <li className={`induction-session${s.done ? ' is-done' : ''}`}>
      <button type="button" className="induction-summary" aria-expanded={open} onClick={onToggle}>
        <span className="induction-num" aria-hidden="true">
          {s.done ? '✓' : s.position}
        </span>
        <span className="induction-title">
          <strong>{s.title}</strong>
          <span className="muted">
            {s.trainer ? personLabel(s.trainer) : 'No trainer yet'} · {whenLabel}
          </span>
        </span>
        <span className="induction-badges">
          {s.exerciseStatus === 'SUBMITTED' && <Badge tone="primary">Exercise to review</Badge>}
          <Badge tone={s.done ? 'primary' : 'neutral'}>{s.statusLabel}</Badge>
        </span>
      </button>

      {open && (
        <div className="induction-body stack">
          <div className="onb-grid">
            <label className="field">
              Session
              <input
                className="input"
                defaultValue={s.title}
                disabled={locked}
                onBlur={(e) => e.target.value.trim() && e.target.value !== s.title && void save({ title: e.target.value })}
              />
            </label>
            <label className="field">
              Trainer
              {people && !locked ? (
                <select
                  className="input"
                  aria-label={`Trainer for ${s.title}`}
                  value={s.trainer?.id ?? ''}
                  onChange={(e) =>
                    void save(e.target.value ? { trainerId: e.target.value } : { clearTrainer: true })
                  }
                >
                  <option value="">No trainer yet</option>
                  {s.trainer && !people.some((p) => p.id === s.trainer?.id) && (
                    <option value={s.trainer.id}>{personLabel(s.trainer)}</option>
                  )}
                  {people.map((p) => (
                    <option key={p.id} value={p.id}>
                      {personLabel(p)}
                    </option>
                  ))}
                </select>
              ) : (
                <span>{s.trainer ? personLabel(s.trainer) : 'No trainer yet'}</span>
              )}
            </label>
            <label className="field">
              Length (minutes)
              <input
                className="input"
                type="number"
                min={15}
                max={480}
                step={15}
                defaultValue={s.durationMinutes}
                disabled={locked}
                onBlur={(e) => {
                  const v = Number(e.target.value)
                  if (v && v !== s.durationMinutes) void save({ durationMinutes: v })
                }}
              />
            </label>
          </div>
          <label className="field">
            What it covers
            <textarea
              className="input"
              rows={2}
              value={description}
              disabled={locked}
              onChange={(e) => setDescription(e.target.value)}
              onBlur={() => description !== (s.description ?? '') && void save({ description })}
            />
          </label>

          {/* Google Meet */}
          <div className="induction-block">
            <h4>Google Meet</h4>
            {s.meetLink ? (
              <p>
                <a href={s.meetLink} target="_blank" rel="noreferrer">
                  Join the Meet
                </a>{' '}
                <span className="muted">
                  · {s.startsAt && sessionTime(s.startsAt)} · invite sent{s.scheduledBy ? ` by ${s.scheduledBy}` : ''} to
                  the new hire, the trainer and the mentor
                </span>
              </p>
            ) : (
              <p className="muted">No invite yet. Pick a time; the invite goes from your Google calendar.</p>
            )}
            {!locked && (
              <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
                <input
                  className="input"
                  type="datetime-local"
                  aria-label={`Time for ${s.title}`}
                  value={when}
                  onChange={(e) => setWhen(e.target.value)}
                  style={{ maxWidth: 240 }}
                />
                <Button
                  size="sm"
                  disabled={!when}
                  onClick={() => void run(() => scheduleSession(packetId, s.id, when, s.durationMinutes))}
                >
                  {s.meetLink ? 'Move the invite' : 'Send Meet invite'}
                </Button>
                {s.meetLink && (
                  <Button size="sm" variant="ghost" onClick={() => void run(() => unscheduleSession(packetId, s.id))}>
                    Cancel the invite
                  </Button>
                )}
                <label className="row induction-held">
                  <input
                    type="checkbox"
                    checked={s.status === 'HELD'}
                    onChange={(e) => void run(() => markHeld(packetId, s.id, e.target.checked))}
                  />
                  The session was held
                </label>
              </div>
            )}
          </div>

          {s.reminders && s.status === 'SCHEDULED' && s.startsAt && new Date(s.startsAt) > new Date() && (
            <SessionReminders packetId={packetId} session={s} locked={locked} run={run} />
          )}

          {/* Materials */}
          <div className="induction-block">
            <h4>Materials</h4>
            {s.materials.length === 0 && <p className="muted">Slides, docs or exercises for the new hire.</p>}
            <FileChips
              files={s.materials}
              urlFor={(f) => materialUrl(packetId, s.id, f.id)}
              canRemove={() => !locked}
              onRemove={(f) => void run(() => removeMaterial(packetId, s.id, f.id))}
            />
            {!locked && (
              <div>
                <UploadButton
                  label="+ Add material"
                  onError={(m) => void run(() => Promise.reject(new Error(m)))}
                  onUploaded={(files) => run(() => addMaterials(packetId, s.id, files.map((f) => f.id)))}
                />
              </div>
            )}
          </div>

          {/* Recording */}
          <div className="induction-block">
            <h4>Recording</h4>
            <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
              <input
                className="input"
                aria-label={`Recording link for ${s.title}`}
                placeholder="Paste the Fathom share link (https://…)"
                value={recording}
                disabled={locked}
                onChange={(e) => setRecording(e.target.value)}
                onBlur={() => recording !== (s.recordingUrl ?? '') && void save({ recordingUrl: recording })}
                style={{ flex: 1, minWidth: 240 }}
              />
              {s.recordingUrl && (
                <a className="btn btn-ghost btn-sm" href={s.recordingUrl} target="_blank" rel="noreferrer">
                  Watch
                </a>
              )}
            </div>
            {!locked && (
              <details>
                <summary>{s.hasTranscript ? 'Replace the transcript' : 'Add the transcript for an AI summary'}</summary>
                <textarea
                  className="input"
                  rows={4}
                  aria-label={`Transcript for ${s.title}`}
                  placeholder="Paste the transcript from Fathom"
                  value={transcript}
                  onChange={(e) => setTranscript(e.target.value)}
                />
                <Button
                  size="sm"
                  variant="secondary"
                  disabled={!transcript.trim()}
                  onClick={() => void save({ transcript }).then(() => setTranscript(''))}
                >
                  Save and summarise
                </Button>
              </details>
            )}
            {s.recordingSummary && (
              <div className="induction-summary-text">
                <span className="muted">Summary{usesAi ? ' by AI' : ''}</span>
                <p style={{ whiteSpace: 'pre-line' }}>{s.recordingSummary}</p>
              </div>
            )}
            {s.earlier.length > 0 && (
              <div>
                <span className="muted">Earlier recordings of this session</span>
                <ul className="induction-earlier">
                  {s.earlier.map((e) => (
                    <li key={e.recordingUrl}>
                      <a href={e.recordingUrl} target="_blank" rel="noreferrer">
                        {e.clientName ?? 'Recording'}
                        {e.heldAt ? ` · ${formatDate(e.heldAt.slice(0, 10))}` : ''}
                      </a>
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </div>

          <QuizEditor packetId={packetId} session={s} locked={locked} run={run} />

          {/* Exercise */}
          <div className="induction-block">
            <h4>Exercise</h4>
            <label className="field">
              What to do
              <textarea
                className="input"
                rows={2}
                value={prompt}
                disabled={locked}
                placeholder="e.g. Raise a practice pull request and share the link"
                onChange={(e) => setPrompt(e.target.value)}
                onBlur={() => prompt !== (s.exercisePrompt ?? '') && void save({ exercisePrompt: prompt })}
              />
            </label>
            {(prompt || s.exercisePrompt) && (
              <label className="field">
                What a good answer has (one per line, for the AI's first review)
                <textarea
                  className="input"
                  rows={2}
                  value={good}
                  disabled={locked}
                  onChange={(e) => setGood(e.target.value)}
                  onBlur={() => good !== (s.exerciseGood ?? '') && void save({ exerciseGood: good })}
                />
              </label>
            )}
            {s.exerciseStatus && (
              <div className="induction-submission stack">
                <strong>
                  {s.exerciseStatus === 'SUBMITTED'
                    ? 'Submitted, waiting for review'
                    : s.exerciseStatus === 'ACCEPTED'
                      ? `Accepted${s.exerciseReviewedBy ? ` by ${personLabel(s.exerciseReviewedBy)}` : ''}`
                      : 'Sent back'}
                </strong>
                {s.exerciseAnswer && <p style={{ whiteSpace: 'pre-line' }}>{s.exerciseAnswer}</p>}
                {s.exerciseLink && (
                  <a href={s.exerciseLink} target="_blank" rel="noreferrer">
                    {s.exerciseLink}
                  </a>
                )}
                {s.exerciseReview && (
                  <ul className="induction-checks" aria-label="AI review">
                    {s.exerciseReview.checks.map((c) => (
                      <li key={c.check}>
                        <span aria-hidden="true">{c.passed ? '✓' : '✗'}</span> {c.check}{' '}
                        <span className="muted">· {c.reason}</span>
                      </li>
                    ))}
                    <li className="muted">{s.exerciseReview.verdict}</li>
                  </ul>
                )}
                {s.exerciseComment && <p className="muted">Comment: {s.exerciseComment}</p>}
                {!locked && s.exerciseStatus === 'SUBMITTED' && (
                  <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
                    <Button size="sm" onClick={() => void run(() => reviewExercise(packetId, s.id, true, comment))}>
                      Accept
                    </Button>
                    <input
                      className="input"
                      aria-label={`Comment on the exercise for ${s.title}`}
                      placeholder="What to change (needed to send back)"
                      value={comment}
                      onChange={(e) => setComment(e.target.value)}
                      style={{ flex: 1, minWidth: 200 }}
                    />
                    <Button
                      size="sm"
                      variant="secondary"
                      disabled={!comment.trim()}
                      onClick={() => void run(() => reviewExercise(packetId, s.id, false, comment))}
                    >
                      Send back
                    </Button>
                  </div>
                )}
              </div>
            )}
          </div>

          {canRemove && (
            <div>
              <Button size="sm" variant="ghost" onClick={() => void run(() => removeSession(packetId, s.id))}>
                Remove this session
              </Button>
            </div>
          )}
        </div>
      )}
    </li>
  )
}

const blankQuestion = (): QuestionInput => ({ question: '', options: ['', '', ''], answer: 0 })
const toInput = (q: Question): QuestionInput => ({ question: q.question, options: [...q.options], answer: q.answer ?? 0 })

function QuizEditor({
  packetId,
  session: s,
  locked,
  run,
}: {
  packetId: string
  session: Session
  locked: boolean
  run: (action: () => Promise<unknown>) => Promise<void>
}) {
  const [questions, setQuestions] = useState<QuestionInput[]>(s.quiz.map(toInput))
  const [passMark, setPassMark] = useState(s.passMark)
  const [dirty, setDirty] = useState(false)
  const [drafting, setDrafting] = useState(false)
  const [note, setNote] = useState<string | null>(null)

  function change(next: QuestionInput[]) {
    setQuestions(next)
    setDirty(true)
  }

  async function draft() {
    setDrafting(true)
    setNote(null)
    try {
      const result = await draftQuiz(packetId, s.id)
      change(result.questions.map(toInput))
      setNote(result.ai ? 'Drafted by AI. Check the questions, then save.' : 'Starter questions. Edit them, then save.')
    } catch (e) {
      setNote(e instanceof Error ? e.message : 'Could not draft a quiz')
    } finally {
      setDrafting(false)
    }
  }

  const complete = questions.every((q) => q.question.trim() && q.options.filter((o) => o.trim()).length >= 2)

  return (
    <div className="induction-block">
      <h4>Quiz</h4>
      <p className="muted">
        {s.quiz.length === 0
          ? 'No quiz.'
          : `${s.quiz.length} questions · pass mark ${s.passMark}%`}
        {s.quizAttempts > 0 &&
          ` · the new hire scored ${s.quizScore}% after ${s.quizAttempts} ${s.quizAttempts === 1 ? 'try' : 'tries'}${
            s.quizPassedAt ? ' (passed)' : ''
          }`}
      </p>
      {questions.map((q, i) => (
        <fieldset key={i} className="induction-question" disabled={locked} aria-label={`Question ${i + 1}`}>
          <div className="row" style={{ gap: 'var(--space-2)' }}>
            <input
              className="input"
              aria-label={`Question ${i + 1} text`}
              placeholder="The question"
              value={q.question}
              onChange={(e) => change(questions.map((x, j) => (j === i ? { ...x, question: e.target.value } : x)))}
              style={{ flex: 1 }}
            />
            {!locked && (
              <button
                type="button"
                className="onb-file-remove"
                aria-label={`Remove question ${i + 1}`}
                onClick={() => change(questions.filter((_, j) => j !== i))}
              >
                ×
              </button>
            )}
          </div>
          {q.options.map((o, k) => (
            <label key={k} className="row induction-option">
              <input
                type="radio"
                name={`${s.id}-q${i}`}
                aria-label={`Right answer for question ${i + 1}: option ${k + 1}`}
                checked={q.answer === k}
                onChange={() => change(questions.map((x, j) => (j === i ? { ...x, answer: k } : x)))}
              />
              <input
                className="input"
                aria-label={`Question ${i + 1} option ${k + 1}`}
                placeholder={k === 0 ? 'An option (tick the right one)' : 'Another option'}
                value={o}
                onChange={(e) =>
                  change(
                    questions.map((x, j) =>
                      j === i ? { ...x, options: x.options.map((y, m) => (m === k ? e.target.value : y)) } : x,
                    ),
                  )
                }
              />
            </label>
          ))}
        </fieldset>
      ))}
      {!locked && (
        <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
          <Button size="sm" variant="ghost" onClick={() => change([...questions, blankQuestion()])}>
            + Question
          </Button>
          <Button size="sm" variant="secondary" disabled={drafting} onClick={() => void draft()}>
            {drafting ? 'Drafting…' : '✨ Draft questions with AI'}
          </Button>
          <label className="row" style={{ gap: 'var(--space-1)' }}>
            Pass mark
            <input
              className="input"
              type="number"
              min={10}
              max={100}
              step={5}
              value={passMark}
              aria-label="Pass mark"
              onChange={(e) => {
                setPassMark(Number(e.target.value))
                setDirty(true)
              }}
              style={{ width: 80 }}
            />
            %
          </label>
          {dirty && (
            <Button
              size="sm"
              disabled={!complete}
              onClick={() =>
                void run(() =>
                  updateSession(packetId, s.id, {
                    quiz: questions.map((q) => ({ ...q, options: q.options.filter((o) => o.trim()) })),
                    passMark,
                  }),
                ).then(() => setDirty(false))
              }
            >
              Save quiz
            </Button>
          )}
        </div>
      )}
      {note && <p className="muted">{note}</p>}
    </div>
  )
}

/** ONB-34: what reminders go out for a scheduled session, and "Send reminder". */
function SessionReminders({
  packetId,
  session: s,
  locked,
  run,
}: {
  packetId: string
  session: Session
  locked: boolean
  run: (action: () => Promise<unknown>) => Promise<void>
}) {
  const r = s.reminders
  const [sending, setSending] = useState(false)
  if (!r) return null
  const auto = r.autoWhatsApp
    ? [
        r.dayAt ? `day-before WhatsApp sent ${sessionTime(r.dayAt)}` : 'WhatsApp a day before',
        r.hourAt ? `hour-before WhatsApp sent ${sessionTime(r.hourAt)}` : 'WhatsApp an hour before',
      ].join(' · ')
    : r.autoProblem
  return (
    <div className="induction-block">
      <h4>Reminders</h4>
      <p className="muted">
        {r.autoWhatsApp ? 'Automatic: ' : ''}
        {auto} Everyone invited also gets Google Calendar's own reminders.
      </p>
      {r.lastAt && (
        <p className="muted">
          Last message {sessionTime(r.lastAt)}
          {r.lastBy ? ` by ${r.lastBy.name ?? r.lastBy.email}` : ''}: {r.lastNote}
        </p>
      )}
      {!locked && (
        <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
          <Button
            size="sm"
            variant="secondary"
            disabled={sending}
            onClick={async () => {
              setSending(true)
              await run(() => sendReminder(packetId, s.id))
              setSending(false)
            }}
          >
            {sending ? 'Sending…' : 'Send reminder now'}
          </Button>
          {!r.autoWhatsApp && r.whatsAppLink && (
            <a className="btn btn-ghost btn-sm" href={r.whatsAppLink} target="_blank" rel="noreferrer">
              Remind on WhatsApp
            </a>
          )}
          <span className="muted">Emails the new hire, trainer and mentor from your Gmail{r.autoWhatsApp ? ' and WhatsApps the new hire' : ''}.</span>
        </div>
      )}
    </div>
  )
}
