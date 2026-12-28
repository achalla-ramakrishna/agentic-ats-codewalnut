import { useState } from 'react'
import { Link } from 'react-router-dom'
import { sendCoffeeChats } from '../api/aiInterviews'
import { formatWhen, type InterviewRound } from '../api/interviews'
import type { JourneyStep, StartKey, StepKey } from '../api/openingDashboard'
import type { ApplicationRow } from '../api/tracker'
import { ContactForm } from './ContactForm'
import { Dialog } from './Dialog'
import { ScheduleForm } from './InterviewsPanel'
import { RequestInterview } from './RequestInterview'
import { Scorecard } from './Scorecard'
import { SendAiInterview } from './SendAiInterview'
import { SendTakeHome } from './SendTakeHome'
import { StepNotes } from './StepNotes'
import { STEP_STATUS, StepStatusForm } from './StepStatusForm'
import { Badge, Button } from './ui'

const STATE: Record<JourneyStep['state'], string> = { DONE: 'Done', NOW: 'In progress', NEXT: 'Not started', SKIPPED: 'Skipped' }

const ROUND: Partial<Record<StartKey, InterviewRound>> = { CALL: 'SCREENING', IN_PERSON: 'IN_PERSON', HR: 'HR' }

/** What the hiring team can start from here; HR makes the offer and starts the onboarding. */
export const START: Record<StartKey, { button: string; title: string }> = {
  CALL: { button: 'Arrange the call', title: '15 min call' },
  AI_INTERVIEW: { button: 'Send AI interview', title: 'Send the AI interview' },
  CODING: { button: 'Send assignment', title: 'Send the coding assignment' },
  IN_PERSON: { button: 'Book interview', title: 'In person interview' },
  HR: { button: 'Book HR round', title: 'HR round' },
}

const startOf = (key: StepKey): StartKey | null => (key in START ? (key as StartKey) : null)

const day = (iso: string) =>
  new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' })

/**
 * PIPE-54: the hiring flow for one candidate: what each step gave, who did it, what was said and sent (PIPE-61), and the button that
 * starts the next one.
 */
export function CandidateSteps({
  row,
  steps,
  canEdit,
  canMessage,
  onChanged,
}: {
  row: ApplicationRow
  steps: JourneyStep[]
  canEdit: boolean
  /** May note a call or message with the candidate. */
  canMessage: boolean
  onChanged: () => void
}) {
  const [open, setOpen] = useState<StartKey | null>(null)
  const [updating, setUpdating] = useState<JourneyStep | null>(null)
  const [noting, setNoting] = useState<JourneyStep | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  // The next step stands out only when nothing is under way or waiting for a decision.
  const stuck = steps.some((s) => s.state === 'NOW') || steps.findLast((s) => s.state === 'DONE')?.mark === 'NOT_PASSED'
  const next = stuck ? undefined : steps.find((s) => s.state === 'NEXT')?.key
  const beforeOffer = steps.find((s) => s.key === 'OFFER')?.state === 'NEXT'
  const startable = canEdit && row.stage !== 'REJECTED' && row.stage !== 'JOINED'

  function done(message: string) {
    setOpen(null)
    setUpdating(null)
    setNoting(null)
    setNotice(message)
    onChanged()
  }

  return (
    <div className="stack" style={{ gap: 12 }}>
      {notice && (
        <div className="alert alert-info" role="status">
          {notice}
        </div>
      )}
      <ol className="hiring-steps" aria-label="Hiring steps">
        {steps.map((s, i) => (
          <li key={s.key} className={`hiring-step is-${s.state.toLowerCase()}`}>
            <span className="hiring-step-no" aria-hidden="true">
              {s.mark === 'NOT_PASSED' ? '✕' : s.state === 'DONE' ? '✓' : i + 1}
            </span>
            <div className="hiring-step-body">
              <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
                <strong>
                  Step {i + 1} - {s.label}
                </strong>
                <Badge tone={s.mark === 'NOT_PASSED' ? 'danger' : s.state === 'NOW' || s.mark === 'PASSED' ? 'primary' : 'neutral'}>
                  {s.mark ? STEP_STATUS[s.mark] : STATE[s.state]}
                </Badge>
              </div>
              {s.result && <div>{s.result}</div>}
              {(s.who || s.at) && <div className="muted">{[s.who, s.at && day(s.at)].filter(Boolean).join(' · ')}</div>}
              {s.key === 'OFFER' && s.state === 'NEXT' && <div className="muted">HR makes it once the HR round is accepted; Finance approves it.</div>}
              {s.scorecard && <Scorecard takeHomeId={s.scorecard} name={row.name} />}
              <StepNotes label={s.label} name={row.name} notes={s.notes} />
            </div>
            <div className="row hiring-step-links">
              {s.links.map((l) =>
                l.external ? (
                  <a key={l.href} href={l.href} target="_blank" rel="noreferrer">
                    {l.label}
                  </a>
                ) : (
                  <Link key={l.href} to={l.href}>
                    {l.label}
                  </Link>
                ),
              )}
              {canMessage && startOf(s.key) && (
                <Button size="sm" variant="ghost" aria-label={`Add note: ${s.label}`} onClick={() => setNoting(s)}>
                  Add note
                </Button>
              )}
              {startable && startOf(s.key) && beforeOffer && (
                <Button size="sm" variant="secondary" aria-label={`Update status: ${s.label}`} onClick={() => setUpdating(s)}>
                  Update status
                </Button>
              )}
              {startable && startOf(s.key) && (s.state === 'NEXT' || (s.state === 'SKIPPED' && beforeOffer)) && (
                <Button size="sm" variant={s.key === next ? 'primary' : 'secondary'} onClick={() => setOpen(startOf(s.key))}>
                  {START[startOf(s.key)!].button}
                </Button>
              )}
            </div>
          </li>
        ))}
      </ol>
      {updating && (
        <Dialog title={`${updating.label}: ${row.name}`} onClose={() => setUpdating(null)}>
          <StepStatusForm applicationId={row.id} step={updating} name={row.name} onDone={done} onClose={() => setUpdating(null)} />
        </Dialog>
      )}
      {noting && (
        <Dialog title={`${noting.label}: note about ${row.name}`} onClose={() => setNoting(null)}>
          <ContactForm
            applicationId={row.id}
            step={startOf(noting.key) ?? undefined}
            plainNote={canEdit}
            onSaved={() => done(`Saved under ${noting.label}.`)}
            onClose={() => setNoting(null)}
          />
        </Dialog>
      )}
      {open && <StartStep row={row} step={open} onDone={done} onSent={onChanged} onClose={() => setOpen(null)} />}
    </div>
  )
}

/** Starts one step for one candidate, from their page or the Hiring steps page (INT-54). Nothing is sent until its button is clicked. */
export function StartStep({
  row,
  step,
  onDone,
  onSent,
  onClose,
}: {
  row: ApplicationRow
  step: StartKey
  onDone: (message: string) => void
  /** The AI interview's form stays open to show who it went to. */
  onSent: () => void
  onClose: () => void
}) {
  const round = ROUND[step]
  return (
    <Dialog title={`${START[step].title}: ${row.name}`} onClose={onClose} wide>
      {round ? (
        <BookRound row={row} round={round} onDone={onDone} onClose={onClose} />
      ) : step === 'AI_INTERVIEW' ? (
        <SendAiInterview jobId={row.jobId} recipients={[row]} allRows={[row]} onSent={onSent} />
      ) : (
        <SendTakeHome applicationIds={[row.id]} onDone={onDone} />
      )}
    </Dialog>
  )
}

type Way = 'AI' | 'BOOK' | 'ASK'

/** The 15 min call can be the AI Coffee Chat or a person (INT-52); a person's round is booked now or after asking for times. */
function BookRound({
  row,
  round,
  onDone,
  onClose,
}: {
  row: ApplicationRow
  round: InterviewRound
  onDone: (message: string) => void
  onClose: () => void
}) {
  const [way, setWay] = useState<Way>(round === 'SCREENING' ? 'AI' : 'BOOK')
  const ways: [Way, string][] = [
    ...(round === 'SCREENING' ? ([['AI', 'AI Coffee Chat']] as [Way, string][]) : []),
    ['BOOK', round === 'SCREENING' ? 'A person: pick a time' : 'Pick a time'],
    ['ASK', round === 'SCREENING' ? 'A person: ask the candidate for times' : 'Ask the candidate for times'],
  ]
  return (
    <div className="stack">
      <fieldset className="plain-fieldset row" style={{ flexWrap: 'wrap' }}>
        <legend>{round === 'SCREENING' ? 'Who makes the call?' : 'How do you want to book it?'}</legend>
        {ways.map(([key, label]) => (
          <label key={key} className="row" style={{ gap: 6 }}>
            <input type="radio" name="way" checked={way === key} onChange={() => setWay(key)} /> {label}
          </label>
        ))}
      </fieldset>
      {way === 'AI' && <SendOneCoffeeChat row={row} onDone={onDone} />}
      {way === 'BOOK' && (
        <ScheduleForm
          applicationId={row.id}
          candidateName={row.name}
          candidateEmail={row.email}
          jobTitle={row.jobTitle}
          suggestedRound={round}
          onCancel={onClose}
          onScheduled={(i) => onDone(`Booked for ${formatWhen(i)}. Google has emailed the invitation.${i.notice ? ` ${i.notice}` : ''}`)}
        />
      )}
      {way === 'ASK' && (
        <RequestInterview applicationIds={[row.id]} jobId={row.jobId} jobTitle={row.jobTitle} initialRound={round} onDone={onDone} />
      )}
    </div>
  )
}

function SendOneCoffeeChat({ row, onDone }: { row: ApplicationRow; onDone: (message: string) => void }) {
  const [days, setDays] = useState(2)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  if (!row.email) return <div className="alert alert-info">Add the candidate&apos;s email address first. The link is sent there.</div>

  async function send() {
    setBusy(true)
    setError(null)
    try {
      const r = await sendCoffeeChats([row.id], days, true)
      if (r.sent.length > 0) onDone(`Sent the AI Coffee Chat to ${row.name}. They have ${days} day${days === 1 ? '' : 's'} to take it.`)
      else setError(`Not sent: ${r.skipped.join('; ')}`)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="stack" style={{ gap: 10 }}>
      <p style={{ margin: 0 }}>
        {row.name} gets an email from your Gmail with a link to a 15 minute conversation with the AI, taken whenever it suits them.
      </p>
      <label className="field" style={{ maxWidth: 180 }}>
        Days to take it
        <select className="select" value={days} onChange={(e) => setDays(Number(e.target.value))}>
          {[1, 2, 3, 5, 7].map((d) => (
            <option key={d}>{d}</option>
          ))}
        </select>
      </label>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div>
        <Button disabled={busy} onClick={() => void send()}>
          {busy ? 'Sending…' : 'Send the Coffee Chat'}
        </Button>
      </div>
    </div>
  )
}
