import { useCallback, useEffect, useRef, useState } from 'react'
import {
  acceptTime,
  addMaterials,
  addSession,
  declineTimes,
  proposeTimes,
  sendAcceptedInvites,
  slotLabel,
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
  type PlanResult,
  type Question,
  type QuestionInput,
  type Session,
  type SessionUpdate,
} from '../api/induction'
import { connectGoogleUrl, getGoogleStatus } from '../api/interviews'
import { formatDate, type Person } from '../api/onboarding'
import { FileChips, UploadButton } from './OnboardingWork'
import { Badge, Button } from './ui'
import './InductionPanel.css'

const personLabel = (p: Person) => p.name ?? p.email

/** ONB-45: why a session's Meet invite can't go yet (the server refuses it too); null when it can. */
function inviteProblem(induction: Induction, trainer: Person | null): string | null {
  const { newHireName, newHireEmail, mentor, canSetMentor } = induction
  if (!newHireEmail)
    return canSetMentor
      ? `Add ${newHireName}’s email first (Edit details at the top of the packet): the Meet invite goes to them.`
      : `${newHireName}’s email isn’t on the packet yet. Ask HR to add it: the Meet invite goes to them.`
  if (!trainer && !mentor) return 'Choose the trainer first: the Meet invite goes to them too.'
  return null
}

/** Who a session's Meet invite goes to: the new hire, the trainer, the mentor and any guests (ONB-47), each once. */
function inviteGoesTo(induction: Induction, session: Session): string {
  const staff = [session.trainer, induction.mentor, ...session.guests].filter((p) => p !== null).map(personLabel)
  const names = [induction.newHireName, ...new Set(staff)]
  return names.length > 1 ? `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}` : names[0]
}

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
  const [message, setMessage] = useState<string | null>(null)
  /** ONB-47: Google is set up but not connected for this sign-in, so an invite can't go. */
  const [needsGoogle, setNeedsGoogle] = useState(false)
  const errorRef = useRef<HTMLParagraphElement>(null)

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

  useEffect(() => {
    getGoogleStatus()
      .then((g) => setNeedsGoogle(g.available && !g.calendarConnected))
      .catch(() => setNeedsGoogle(false))
  }, [])

  // The error shows above the sessions: bring it into view, or a click further down seems to do nothing.
  useEffect(() => {
    if (error) errorRef.current?.scrollIntoView?.({ block: 'center' })
  }, [error])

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

  /** ONB-39: propose, accept, decline: show what happened in a sentence, then refresh. */
  async function plan(action: () => Promise<PlanResult | { message: string }>) {
    setError(null)
    try {
      const r = await action()
      setMessage(r.message)
      await load()
      onChanged?.()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save')
    }
  }

  if (!induction) return error ? <p className="form-error">{error}</p> : <p className="muted">Loading the induction…</p>
  const canPlan = induction.canManage && !locked
  const toInvite = induction.sessions.filter((s) => s.proposal?.waitingForInvite).length
  const noEmail = induction.newHireEmail ? null : inviteProblem(induction, null)

  /** ONB-47: the same guests on every session that hasn't been held. */
  async function copyGuests(from: Session) {
    const guestIds = from.guests.map((g) => g.id)
    for (const s of induction?.sessions ?? []) {
      if (s.id !== from.id && s.canEdit && s.status !== 'HELD') await updateSession(packetId, s.id, { guestIds })
    }
  }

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
      {message && (
        <p className="alert alert-info" role="status">
          {message}
          {message.includes('Connect Google') && (
            <>
              {' '}
              <a href={connectGoogleUrl(window.location.pathname)}>Connect Google</a>
            </>
          )}
        </p>
      )}
      {canPlan && toInvite > 0 && (
        <div className="row" style={{ gap: 'var(--space-2)', alignItems: 'center' }}>
          <Button size="sm" disabled={noEmail !== null} onClick={() => void plan(() => sendAcceptedInvites(packetId))}>
            📅 Send Meet invites for accepted times ({toInvite})
          </Button>
          {noEmail ? (
            <span className="alert alert-error">{noEmail}</span>
          ) : (
            <span className="muted">From your Google calendar, to the new hire, the trainer and the mentor.</span>
          )}
        </div>
      )}
      {error && (
        <p className="form-error" role="alert" ref={errorRef}>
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
            inviteProblem={inviteProblem(induction, s.trainer)}
            inviteGoesTo={inviteGoesTo(induction, s)}
            needsGoogle={needsGoogle}
            mentor={induction.mentor}
            copyGuests={induction.sessions.length > 1 ? copyGuests : undefined}
            people={people}
            locked={locked || !s.canEdit}
            canRemove={canPlan}
            usesAi={induction.usesAi}
            open={open === s.id}
            onToggle={() => setOpen(open === s.id ? null : s.id)}
            run={run}
            plan={plan}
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

/** ONB-47: colleagues also invited to a session's Meet. Without `people` (locked, held, or not theirs to change) it only lists them. */
function MeetGuests({
  session: s,
  mentor,
  people,
  onChange,
  onCopy,
}: {
  session: Session
  mentor: Person | null
  people?: Person[]
  onChange: (guestIds: string[]) => void
  /** Puts these guests on the other sessions too; omit when there are none. */
  onCopy?: () => void
}) {
  const ids = s.guests.map((g) => g.id)
  if (!people) return ids.length > 0 ? <p className="muted">Also invited: {s.guests.map(personLabel).join(', ')}</p> : null
  const already = new Set([...ids, s.trainer?.id, mentor?.id])
  return (
    <>
      <div className="row induction-guests">
        <span>Also invite</span>
        {s.guests.map((g) => (
          <span key={g.id} className="induction-guest">
            {personLabel(g)}
            <button
              type="button"
              aria-label={`Don’t invite ${personLabel(g)}`}
              onClick={() => onChange(ids.filter((id) => id !== g.id))}
            >
              ×
            </button>
          </span>
        ))}
        <select
          className="input"
          aria-label={`Also invite to ${s.title}`}
          value=""
          onChange={(e) => e.target.value && onChange([...ids, e.target.value])}
        >
          <option value="">Add a colleague</option>
          {people
            .filter((p) => !already.has(p.id))
            .map((p) => (
              <option key={p.id} value={p.id}>
                {personLabel(p)}
              </option>
            ))}
        </select>
        {ids.length > 0 && onCopy && (
          <Button size="sm" variant="ghost" onClick={onCopy}>
            Use for all sessions
          </Button>
        )}
      </div>
      {s.meetLink && ids.length > 0 && (
        <p className="muted">Added someone after the invite went? Click Move the invite to send it to them too.</p>
      )}
    </>
  )
}

function SessionCard({
  packetId,
  session: s,
  inviteProblem,
  inviteGoesTo,
  needsGoogle,
  mentor,
  copyGuests,
  people,
  locked,
  canRemove,
  usesAi,
  open,
  onToggle,
  run,
  plan,
}: {
  packetId: string
  session: Session
  /** ONB-45: what is missing before the Meet invite can go; null when it can. */
  inviteProblem: string | null
  inviteGoesTo: string
  needsGoogle: boolean
  mentor: Person | null
  copyGuests?: (from: Session) => Promise<void>
  people?: Person[]
  locked: boolean
  canRemove: boolean
  usesAi: boolean
  open: boolean
  onToggle: () => void
  run: (action: () => Promise<unknown>) => Promise<void>
  plan: (action: () => Promise<PlanResult | { message: string }>) => Promise<void>
}) {
  const save = (update: SessionUpdate) => run(() => updateSession(packetId, s.id, update))
  const p = s.proposal
  const planBadge = !p
    ? null
    : p.waitingForInvite
      ? 'Time accepted · invite to send'
      : p.reply
        ? 'Trainer asked for another time'
        : p.slots.length > 0 && !p.accepted
          ? p.canAnswer
            ? 'Pick a time'
            : 'Waiting for the trainer to pick'
          : null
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
          {planBadge && <Badge tone={planBadge === 'Pick a time' ? 'primary' : 'neutral'}>{planBadge}</Badge>}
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

          {/* ONB-39: HR proposes times, the trainer picks one */}
          {p && (p.canPropose || p.slots.length > 0) && (
            <PlanTimes packetId={packetId} session={s} plan={plan} />
          )}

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
              <p className="muted">
                No invite yet. Pick a time; the invite goes from your Google calendar
                {inviteProblem ? '' : ` to ${inviteGoesTo}`}.
              </p>
            )}
            {!locked && inviteProblem && <p className="alert alert-error">{inviteProblem}</p>}
            {!locked && needsGoogle && s.status !== 'HELD' && (
              <p className="alert alert-error">
                Google Calendar isn’t connected for this sign-in, so the invite can’t go.{' '}
                <a href={connectGoogleUrl(window.location.pathname)}>Connect Google</a>
              </p>
            )}
            <MeetGuests
              session={s}
              mentor={mentor}
              people={locked || s.status === 'HELD' ? undefined : people}
              onChange={(guestIds) => void save({ guestIds })}
              onCopy={copyGuests && (() => void run(() => copyGuests(s)))}
            />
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
                  disabled={!when || inviteProblem !== null || needsGoogle}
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

/**
 * ONB-39: HR proposes up to three times; the trainer is emailed and picks one here (or says none work). The accepted
 * time becomes the Google Meet invite: at once from the trainer's calendar, or HR sends it.
 */
function PlanTimes({
  packetId,
  session: s,
  plan,
}: {
  packetId: string
  session: Session
  plan: (action: () => Promise<PlanResult | { message: string }>) => Promise<void>
}) {
  const p = s.proposal!
  const [slots, setSlots] = useState<string[]>(['', '', ''])
  const [note, setNote] = useState('')
  const [declining, setDeclining] = useState(false)
  const chosen = slots.filter(Boolean)
  return (
    <div className="induction-block stack" style={{ gap: 'var(--space-2)' }}>
      <h4>Plan the time</h4>
      {p.slots.length > 0 && (
        <div className="stack" style={{ gap: 'var(--space-1)' }}>
          <span className="muted">
            {p.accepted
              ? `Accepted: ${slotLabel(p.accepted)}${p.waitingForInvite ? ' · the Meet invite is still to send' : ' · invite sent'}`
              : p.reply
                ? `${s.trainer ? personLabel(s.trainer) : 'The trainer'} can’t make these times: “${p.reply}”`
                : p.canAnswer
                  ? `${p.proposedBy ?? 'HR'} proposed these times. Pick the one that works for you (India time); the Google Meet invite then goes out:`
                  : `Proposed${p.proposedBy ? ` by ${p.proposedBy}` : ''}; waiting for ${s.trainer ? personLabel(s.trainer) : 'the trainer'} to pick (India time):`}
          </span>
          <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
            {p.slots.map((t) =>
              p.canAnswer && !p.accepted ? (
                <Button key={t} size="sm" onClick={() => void plan(() => acceptTime(packetId, s.id, t))}>
                  ✓ {slotLabel(t)}
                </Button>
              ) : (
                <Badge key={t} tone={p.accepted === t ? 'primary' : 'neutral'}>
                  {slotLabel(t)}
                </Badge>
              ),
            )}
            {p.canAnswer && !p.accepted && !declining && (
              <Button size="sm" variant="ghost" onClick={() => setDeclining(true)}>
                None of these work
              </Button>
            )}
          </div>
          {declining && (
            <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
              <input
                className="input"
                aria-label="When suits you instead"
                placeholder="When suits you instead? e.g. mornings next week"
                value={note}
                onChange={(e) => setNote(e.target.value)}
                style={{ flex: '1 1 260px' }}
              />
              <Button size="sm" onClick={() => void plan(() => declineTimes(packetId, s.id, note)).then(() => setDeclining(false))}>
                Tell HR
              </Button>
            </div>
          )}
        </div>
      )}
      {p.canPropose && (
        <div className="stack" style={{ gap: 'var(--space-1)' }}>
          <span className="muted">
            {p.slots.length > 0 ? 'Propose different times' : 'Propose up to three times'}; {s.trainer ? personLabel(s.trainer) : 'the trainer'} is emailed to pick one.
          </span>
          <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
            {slots.map((v, i) => (
              <input
                key={i}
                className="input"
                type="datetime-local"
                aria-label={`Proposed time ${i + 1} for ${s.title}`}
                value={v}
                onChange={(e) => setSlots(slots.map((x, j) => (j === i ? e.target.value : x)))}
                style={{ maxWidth: 220 }}
              />
            ))}
            <Button
              size="sm"
              disabled={chosen.length === 0 || !s.trainer}
              onClick={() => void plan(() => proposeTimes(packetId, s.id, chosen, s.durationMinutes)).then(() => setSlots(['', '', '']))}
            >
              Ask {s.trainer ? personLabel(s.trainer).split(' ')[0] : 'the trainer'} to pick
            </Button>
          </div>
          {!s.trainer && <span className="muted">Choose who runs the session first.</span>}
        </div>
      )}
    </div>
  )
}
