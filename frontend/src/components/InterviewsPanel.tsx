import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { ApiError } from '../api/client'
import {
  browserTimeZone,
  RECOMMENDATION_LABEL,
  cancelInterview,
  connectGoogleUrl,
  feedbackOpen,
  formatWhen,
  getGoogleStatus,
  listApplicationInterviews,
  logInterview,
  rescheduleInterview,
  listFeedbackSummaries,
  scheduleInterview,
  type FeedbackSummary,
  type GoogleStatus,
  ROUND_LABEL,
  type Interview,
  type InterviewRound,
} from '../api/interviews'
import { ConnectGoogle } from './ConnectGoogle'
import { AskFeedbackButton, EmailPackButton } from './InterviewEmailButton'
import { PackReadiness } from './PackReadiness'
import { Badge, Button } from './ui'

const DURATIONS = [15, 30, 45, 60, 90]
const USUAL_MINUTES: Record<InterviewRound, number> = { SCREENING: 15, IN_PERSON: 45, HR: 30 }

const pad2 = (n: number) => String(n).padStart(2, '0')

/** The next full hour today; after 11 pm, tomorrow at 10:00. Never a time already past. */
function defaultSlot(now = new Date()) {
  const next = new Date(now)
  next.setMinutes(0, 0, 0)
  next.setHours(next.getHours() + 1)
  if (next.getDate() !== now.getDate()) next.setHours(10)
  return {
    date: `${next.getFullYear()}-${pad2(next.getMonth() + 1)}-${pad2(next.getDate())}`,
    time: `${pad2(next.getHours())}:00`,
  }
}

const roundTitle = (round: InterviewRound | null, jobTitle: string) =>
  `CodeWalnut ${round === 'SCREENING' ? '15 min call' : round === 'IN_PERSON' ? 'in person interview' : round === 'HR' ? 'HR round' : 'interview'} – ${jobTitle}`

/** INT-40: which round this is. The HR round is suggested once there has been an in person interview. */
function RoundField({ value, onChange }: { value: InterviewRound | null; onChange: (r: InterviewRound | null) => void }) {
  return (
    <label className="field">
      Round
      <select className="select" value={value ?? ''} onChange={(e) => onChange((e.target.value || null) as InterviewRound | null)}>
        <option value="SCREENING">{ROUND_LABEL.SCREENING}</option>
        <option value="IN_PERSON">{ROUND_LABEL.IN_PERSON}</option>
        <option value="HR">{ROUND_LABEL.HR}</option>
        <option value="">Other interview</option>
      </select>
    </label>
  )
}

export function defaultMessage(candidateName: string, jobTitle: string) {
  const first = candidateName.trim().split(/\s+/)[0] ?? ''
  return (
    `Hi ${first},\n\n` +
    `Thank you for your interest in CodeWalnut. We'd like to invite you to an interview for the ${jobTitle} role.\n\n` +
    'Please join a few minutes early from a quiet place with a stable internet connection, and keep your camera on.'
  )
}

/** Books an interview on Google Meet; the round decides its usual length and title. */
export function ScheduleForm({
  applicationId,
  candidateName,
  candidateEmail,
  jobTitle,
  suggestedRound,
  onScheduled,
  onCancel,
}: {
  applicationId: string
  candidateName: string
  candidateEmail: string | null
  jobTitle: string
  suggestedRound: InterviewRound
  onScheduled: (i: Interview) => void
  onCancel: () => void
}) {
  const [status, setStatus] = useState<GoogleStatus | null>(null)
  const [round, setRound] = useState<InterviewRound | null>(suggestedRound)
  const [title, setTitle] = useState(roundTitle(suggestedRound, jobTitle))
  const [slot] = useState(() => defaultSlot())
  const [date, setDate] = useState(slot.date)
  const [time, setTime] = useState(slot.time)
  const [duration, setDuration] = useState(USUAL_MINUTES[suggestedRound])
  const [interviewers, setInterviewers] = useState('')
  const [message, setMessage] = useState(defaultMessage(candidateName, jobTitle))
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const timeZone = browserTimeZone()

  /** The title and length follow the round until someone changes the title. */
  function pickRound(next: InterviewRound | null) {
    if (title === roundTitle(round, jobTitle)) setTitle(roundTitle(next, jobTitle))
    setDuration(next ? USUAL_MINUTES[next] : 45)
    setRound(next)
  }

  useEffect(() => {
    getGoogleStatus()
      .then(setStatus)
      .catch(() => setStatus(null))
  }, [])

  if (!candidateEmail) {
    return <div className="alert alert-info">Add the candidate's email address first. The invitation is sent there.</div>
  }
  if (status && (!status.available || !status.calendarConnected)) {
    return (
      <ConnectGoogle
        status={status}
        purpose="Interviews are created on your Google Calendar with a Google Meet link, and Google emails the invitation to the candidate and interviewers."
        returnTo={`/candidates/${applicationId}`}
      />
    )
  }

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    const start = new Date(`${date}T${time}`)
    if (Number.isNaN(start.getTime())) {
      setError('Pick a date and time')
      return
    }
    setBusy(true)
    try {
      const created = await scheduleInterview(applicationId, {
        title,
        startAt: start.toISOString(),
        durationMinutes: duration,
        timeZone,
        interviewerEmails: interviewers
          .split(/[,;\s]+/)
          .map((s) => s.trim())
          .filter(Boolean),
        message,
        round,
      })
      onScheduled(created)
    } catch (e) {
      if (e instanceof ApiError && e.status === 428) {
        setStatus((s) => ({ available: true, redirectUri: s?.redirectUri ?? '', calendarConnected: false, mailConnected: s?.mailConnected ?? false }))
      } else {
        setError(e instanceof Error ? e.message : 'Could not schedule the interview')
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="stack" onSubmit={onSubmit} aria-label="Schedule interview" style={{ gap: 12 }}>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <RoundField value={round} onChange={pickRound} />
      <PackReadiness applicationIds={[applicationId]} round={round} />
      <label className="field">
        Title (the candidate sees this)
        <input className="input" required value={title} onChange={(e) => setTitle(e.target.value)} maxLength={200} />
      </label>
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
          Duration
          <select className="select" value={duration} onChange={(e) => setDuration(Number(e.target.value))}>
            {DURATIONS.map((d) => (
              <option key={d} value={d}>
                {d} min
              </option>
            ))}
          </select>
        </label>
      </div>
      <span className="muted" style={{ fontSize: 12 }} aria-live="polite">
        {(() => {
          const when = new Date(`${date}T${time}`)
          return Number.isNaN(when.getTime())
            ? `Time zone: ${timeZone}`
            : `${when.toLocaleDateString('en-IN', { weekday: 'long', day: 'numeric', month: 'long' })} at ${when.toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit' })} · ${timeZone}`
        })()}
      </span>
      <label className="field">
        Interviewers (emails, comma-separated; optional)
        <input
          className="input"
          value={interviewers}
          onChange={(e) => setInterviewers(e.target.value)}
          placeholder="e.g. priya@codewalnut.com, arjun@codewalnut.com"
        />
      </label>
      <label className="field">
        Message to the candidate
        <textarea
          className="textarea"
          style={{ minHeight: 120, fontFamily: 'inherit', fontSize: 14 }}
          value={message}
          onChange={(e) => setMessage(e.target.value)}
          maxLength={5000}
        />
      </label>
      <span className="muted" style={{ fontSize: 12 }}>
        Google emails the invitation, with the Meet link, to {candidateEmail}
        {interviewers.trim() ? ' and the interviewers' : ''}.
        {interviewers.trim() &&
          " The interviewers also get their own email with a link to the candidate's details and the feedback form; the candidate never gets that link."}
      </span>
      <div className="row">
        <Button type="submit" disabled={busy || !title.trim()}>
          {busy ? 'Scheduling…' : 'Schedule & send invite'}
        </Button>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  )
}

function FeedbackLine({
  interview,
  summary,
  canAsk,
}: {
  interview: Interview
  summary: FeedbackSummary | undefined
  canAsk: boolean
}) {
  if (interview.status !== 'SCHEDULED') return null
  if (!feedbackOpen(interview)) {
    return <span className="meta">Feedback form opens when the interview starts.</span>
  }
  const submitted = summary?.submitted ?? 0
  const recommendations = summary?.visible ? summary.recommendations : []
  return (
    <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
      <span className="meta">
        Feedback: {submitted} of {summary?.panelSize ?? interview.interviewers.length + 1}
        {recommendations.length > 0 && ` · ${recommendations.map((r) => RECOMMENDATION_LABEL[r]).join(', ')}`}
        {summary && !summary.visible && submitted > 0 && ' · give yours to see theirs'}
      </span>
      <Link to={`/interviews/${interview.id}/feedback`}>{summary?.mineSubmitted ? 'View feedback' : 'Open interview and feedback form'}</Link>
      {canAsk && summary && submitted < summary.panelSize && new Date(interview.startAt) <= new Date() && (
        <AskFeedbackButton interviewId={interview.id} candidateName={interview.candidateName} />
      )}
    </div>
  )
}

/** An interview that happened outside the app (e.g. a Meet set up by hand), so the panel can give feedback (INT-33). */
function LogInterviewForm({
  applicationId,
  jobTitle,
  suggestedRound,
  onLogged,
  onCancel,
}: {
  applicationId: string
  jobTitle: string
  suggestedRound: InterviewRound
  onLogged: (i: Interview) => void
  onCancel: () => void
}) {
  const [round, setRound] = useState<InterviewRound | null>(suggestedRound)
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  const [date, setDate] = useState(`${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`)
  const [time, setTime] = useState(`${pad(now.getHours())}:00`)
  const [duration, setDuration] = useState(45)
  const [interviewers, setInterviewers] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    const start = new Date(`${date}T${time}`)
    if (Number.isNaN(start.getTime())) {
      setError('Pick a date and time')
      return
    }
    setBusy(true)
    try {
      onLogged(
        await logInterview(applicationId, {
          title: roundTitle(round, jobTitle),
          startAt: start.toISOString(),
          durationMinutes: duration,
          timeZone: browserTimeZone(),
          interviewerEmails: interviewers
            .split(/[,;\s]+/)
            .map((s) => s.trim())
            .filter(Boolean),
          round,
        }),
      )
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not log the interview')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="stack" onSubmit={onSubmit} aria-label="Log an interview held elsewhere" style={{ gap: 12 }}>
      <span className="muted" style={{ fontSize: 13 }}>
        For an interview that already happened (or is happening now) on a Meet or call set up outside the app. Nothing is sent to
        anyone; it just adds the interview so the panel can fill in the feedback form.
      </span>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <RoundField value={round} onChange={setRound} />
      <div className="row" style={{ alignItems: 'flex-end' }}>
        <label className="field">
          Date
          <input className="input" type="date" required value={date} onChange={(e) => setDate(e.target.value)} />
        </label>
        <label className="field">
          Started at
          <input className="input" type="time" required value={time} onChange={(e) => setTime(e.target.value)} />
        </label>
        <label className="field">
          Duration
          <select className="select" value={duration} onChange={(e) => setDuration(Number(e.target.value))}>
            {DURATIONS.map((d) => (
              <option key={d} value={d}>
                {d} min
              </option>
            ))}
          </select>
        </label>
      </div>
      <label className="field">
        Interviewers (emails, comma-separated; you are added as organiser)
        <input className="input" value={interviewers} onChange={(e) => setInterviewers(e.target.value)} placeholder="e.g. priya@codewalnut.com" />
      </label>
      <div className="row">
        <Button type="submit" disabled={busy}>
          {busy ? 'Saving…' : 'Log interview'}
        </Button>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  )
}

/** Move an interview to a new time, e.g. after a missed slot (INT-20). */
function RescheduleForm({ interview, onDone, onCancel }: { interview: Interview; onDone: (i: Interview) => void; onCancel: () => void }) {
  const pad = (n: number) => String(n).padStart(2, '0')
  // The next time this slot comes round: today if it's still ahead, otherwise tomorrow.
  const [date, setDate] = useState(() => {
    const slot = new Date(interview.startAt)
    const next = new Date()
    next.setHours(slot.getHours(), slot.getMinutes(), 0, 0)
    if (next.getTime() <= Date.now()) next.setDate(next.getDate() + 1)
    return `${next.getFullYear()}-${pad(next.getMonth() + 1)}-${pad(next.getDate())}`
  })
  const [time, setTime] = useState(() => {
    const d = new Date(interview.startAt)
    return `${pad(d.getHours())}:${pad(d.getMinutes())}`
  })
  const minutes = Math.round((new Date(interview.endAt).getTime() - new Date(interview.startAt).getTime()) / 60000)
  const [duration, setDuration] = useState(DURATIONS.includes(minutes) ? minutes : 45)
  const [interviewers, setInterviewers] = useState(interview.interviewers.join(', '))
  const [reason, setReason] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [needsGoogle, setNeedsGoogle] = useState(false)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    const start = new Date(`${date}T${time}`)
    if (Number.isNaN(start.getTime())) {
      setError('Pick a date and time')
      return
    }
    setBusy(true)
    try {
      onDone(
        await rescheduleInterview(interview.id, {
          startAt: start.toISOString(),
          durationMinutes: duration,
          timeZone: browserTimeZone(),
          interviewerEmails: interviewers
            .split(/[,;\s]+/)
            .map((s) => s.trim())
            .filter(Boolean),
          reason: reason.trim(),
        }),
      )
    } catch (e) {
      if (e instanceof ApiError && e.status === 428) setNeedsGoogle(true)
      setError(e instanceof Error ? e.message : 'Could not reschedule')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="stack" onSubmit={onSubmit} aria-label="Reschedule interview" style={{ gap: 10 }}>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
          {needsGoogle && (
            <>
              {' '}
              <a href={connectGoogleUrl(`${window.location.pathname}${window.location.search}`)}>Connect Google</a>
            </>
          )}
        </div>
      )}
      <div className="row" style={{ alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <label className="field">
          New date
          <input className="input" type="date" required value={date} onChange={(e) => setDate(e.target.value)} />
        </label>
        <label className="field">
          New time
          <input className="input" type="time" required value={time} onChange={(e) => setTime(e.target.value)} />
        </label>
        <label className="field">
          Duration
          <select className="select" value={duration} onChange={(e) => setDuration(Number(e.target.value))}>
            {DURATIONS.map((d) => (
              <option key={d} value={d}>
                {d} min
              </option>
            ))}
          </select>
        </label>
      </div>
      <label className="field">
        Interviewers (emails, comma-separated)
        <input className="input" value={interviewers} onChange={(e) => setInterviewers(e.target.value)} />
      </label>
      <label className="field">
        Reason (optional, internal)
        <input className="input" value={reason} maxLength={500} onChange={(e) => setReason(e.target.value)} placeholder="e.g. Candidate missed the 11 am slot" />
      </label>
      <span className="muted" style={{ fontSize: 12 }}>
        {interview.meetLink
          ? 'Google moves the calendar event and emails the candidate and interviewers the new time. The Meet link stays the same.'
          : 'This interview was logged in the app, so only the time here changes; no email is sent.'}
      </span>
      <div className="row">
        <Button type="submit" size="sm" disabled={busy}>
          {busy ? 'Moving…' : 'Reschedule'}
        </Button>
        <Button size="sm" variant="ghost" onClick={onCancel}>
          Keep current time
        </Button>
      </div>
    </form>
  )
}

function InterviewItem({
  interview,
  summary,
  canEdit,
  onCancelled,
  onRescheduled,
}: {
  interview: Interview
  summary: FeedbackSummary | undefined
  canEdit: boolean
  onCancelled: () => void
  onRescheduled: (i: Interview) => void
}) {
  const [cancelling, setCancelling] = useState(false)
  const [moving, setMoving] = useState(false)
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null)
  const upcoming = interview.status === 'SCHEDULED' && new Date(interview.endAt) > new Date()

  async function onConfirm() {
    setError(null)
    try {
      await cancelInterview(interview.id, reason.trim())
      setCancelling(false)
      onCancelled()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not cancel')
    }
  }

  return (
    <li>
      <div className="row" style={{ justifyContent: 'space-between' }}>
        <span>
          <strong>{interview.title}</strong> {interview.round && <Badge>{ROUND_LABEL[interview.round]}</Badge>}
        </span>
        {interview.status === 'CANCELLED' ? <Badge>Cancelled</Badge> : upcoming ? <Badge tone="primary">Scheduled</Badge> : <Badge>Done</Badge>}
      </div>
      <div>{formatWhen(interview)}</div>
      {interview.status === 'SCHEDULED' && (
        <div className="row" style={{ gap: 12 }}>
          {interview.meetLink && (
            <a href={interview.meetLink} target="_blank" rel="noreferrer">
              Join Google Meet
            </a>
          )}
          {interview.calendarLink && (
            <a href={interview.calendarLink} target="_blank" rel="noreferrer">
              Open in Google Calendar
            </a>
          )}
        </div>
      )}
      {interview.interviewers.length > 0 && <div className="meta">Interviewers: {interview.interviewers.join(', ')}</div>}
      <div className="meta">
        Organiser: {interview.organizerEmail}
        {interview.cancelReason ? ` · Cancelled: ${interview.cancelReason}` : ''}
      </div>
      <FeedbackLine interview={interview} summary={summary} canAsk={canEdit} />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {canEdit && interview.status === 'SCHEDULED' && !cancelling && !moving && (
        <div className="row" style={{ gap: 8 }}>
          <Button size="sm" variant="ghost" onClick={() => setMoving(true)}>
            Reschedule
          </Button>
          {interview.interviewers.length > 0 && <EmailPackButton interviewId={interview.id} candidateName={interview.candidateName} />}
          {upcoming && (
            <Button size="sm" variant="ghost" onClick={() => setCancelling(true)}>
              Cancel interview
            </Button>
          )}
        </div>
      )}
      {moving && (
        <RescheduleForm
          interview={interview}
          onCancel={() => setMoving(false)}
          onDone={(moved) => {
            setMoving(false)
            onRescheduled(moved)
          }}
        />
      )}
      {cancelling && (
        <div className="row" style={{ alignItems: 'flex-end' }}>
          <label className="field">
            Reason (optional, internal)
            <input className="input" value={reason} onChange={(e) => setReason(e.target.value)} />
          </label>
          <Button size="sm" variant="secondary" onClick={() => void onConfirm()}>
            Cancel & notify everyone
          </Button>
          <Button size="sm" variant="ghost" onClick={() => setCancelling(false)}>
            Keep
          </Button>
        </div>
      )}
    </li>
  )
}

/** Interviews for one application, inside the candidate drawer (docs/features/interviews-and-scorecards.md). */
export function InterviewsPanel({
  applicationId,
  candidateName,
  candidateEmail,
  jobTitle,
  canEdit,
  onChanged,
}: {
  applicationId: string
  candidateName: string
  candidateEmail: string | null
  jobTitle: string
  canEdit: boolean
  onChanged: () => void
}) {
  const [interviews, setInterviews] = useState<Interview[]>([])
  const [summaries, setSummaries] = useState<FeedbackSummary[]>([])
  const [scheduling, setScheduling] = useState(false)
  const [logging, setLogging] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)

  const load = useCallback(() => {
    listApplicationInterviews(applicationId).then(setInterviews).catch(() => undefined)
    listFeedbackSummaries(applicationId).then(setSummaries).catch(() => undefined)
  }, [applicationId])
  useEffect(load, [load])
  const suggestedRound: InterviewRound = interviews.some(
    (i) => i.round === 'IN_PERSON' && i.status === 'SCHEDULED' && new Date(i.startAt) <= new Date(),
  )
    ? 'HR'
    : 'IN_PERSON'

  return (
    <div className="stack" style={{ gap: 8 }}>
      <div className="row" style={{ justifyContent: 'space-between' }}>
        <strong>Interviews</strong>
        {canEdit && !scheduling && !logging && (
          <div className="row" style={{ gap: 8 }}>
            <Button size="sm" variant="ghost" onClick={() => setLogging(true)}>
              Log an interview held elsewhere
            </Button>
            <Button size="sm" onClick={() => setScheduling(true)}>
              Schedule interview
            </Button>
          </div>
        )}
      </div>
      {notice && <div className="alert alert-info">{notice}</div>}
      {scheduling && (
        <ScheduleForm
          applicationId={applicationId}
          candidateName={candidateName}
          candidateEmail={candidateEmail}
          jobTitle={jobTitle}
          suggestedRound={suggestedRound}
          onCancel={() => setScheduling(false)}
          onScheduled={(i) => {
            setScheduling(false)
            setNotice(`Scheduled for ${formatWhen(i)}. Google has emailed the invitation.${i.notice ? ` ${i.notice}` : ''}`)
            load()
            onChanged()
          }}
        />
      )}
      {logging && (
        <LogInterviewForm
          applicationId={applicationId}
          jobTitle={jobTitle}
          suggestedRound={suggestedRound}
          onCancel={() => setLogging(false)}
          onLogged={() => {
            setLogging(false)
            setNotice('Interview logged. Open it below to fill in feedback.')
            load()
            onChanged()
          }}
        />
      )}
      {interviews.length === 0 && !scheduling && !logging && <span className="muted">No interviews yet.</span>}
      {interviews.length > 0 && (
        <ul className="timeline">
          {interviews.map((i) => (
            <InterviewItem
              key={i.id}
              interview={i}
              summary={summaries.find((f) => f.interviewId === i.id)}
              canEdit={canEdit}
              onCancelled={() => {
                setNotice('Interview cancelled. Google has emailed everyone.')
                load()
                onChanged()
              }}
              onRescheduled={(moved) => {
                setNotice(
                  `Rescheduled to ${formatWhen(moved)}.${moved.meetLink ? ' Google has emailed everyone; the Meet link is the same.' : ''}${moved.notice ? ` ${moved.notice}` : ''}`,
                )
                load()
                onChanged()
              }}
            />
          ))}
        </ul>
      )}
    </div>
  )
}
