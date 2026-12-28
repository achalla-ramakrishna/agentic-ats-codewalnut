import { useState, type FormEvent } from 'react'
import { setStepStatus, type JourneyStep, type StartKey, type StepStatus } from '../api/openingDashboard'
import { Button } from './ui'

export const STEP_STATUS: Record<StepStatus, string> = { PASSED: 'Passed', NOT_PASSED: 'Not passed', SKIPPED: 'Skipped' }

const CHOICES: { status: StepStatus; title: string; what: string }[] = [
  { status: 'PASSED', title: 'Passed', what: 'It took place and they go on to the next step.' },
  { status: 'NOT_PASSED', title: 'Not passed', what: 'It took place and they don’t go on. Nothing is sent, and their stage stays as it is.' },
  { status: 'SKIPPED', title: 'Skip this step', what: 'It isn’t needed. Go on to the next step without it.' },
]

/** PIPE-58: the hiring team says how a step went, for example after a call by phone. The candidate isn't told. */
export function StepStatusForm({
  applicationId,
  step,
  name,
  onDone,
  onClose,
}: {
  applicationId: string
  step: Pick<JourneyStep, 'key' | 'label' | 'mark'>
  name: string
  onDone: (message: string) => void
  onClose: () => void
}) {
  const [status, setStatus] = useState<StepStatus>(step.mark ?? 'PASSED')
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  // HR makes the offer after the HR round, so it can't be skipped.
  const choices = step.key === 'HR' ? CHOICES.filter((c) => c.status !== 'SKIPPED') : CHOICES

  async function save(next: StepStatus | null) {
    setBusy(true)
    setError(null)
    try {
      await setStepStatus(applicationId, step.key as StartKey, next, note.trim() || undefined)
      onDone(
        next === null
          ? `${step.label}: the status now follows what happened in the app.`
          : next === 'NOT_PASSED'
            ? `${step.label}: not passed. When you have decided, set ${name.split(' ')[0]}’s stage to Rejected, or start another step.`
            : `${step.label}: ${STEP_STATUS[next].toLowerCase()}. ${name.split(' ')[0]} can go on to the next step.`,
      )
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not update the status')
      setBusy(false)
    }
  }

  return (
    <form
      className="stack"
      onSubmit={(e: FormEvent) => {
        e.preventDefault()
        void save(status)
      }}
    >
      <fieldset className="plain-fieldset stack" style={{ gap: 10 }}>
        <legend>How did it go?</legend>
        {choices.map((c) => (
          <label key={c.status} className="row" style={{ gap: 8, alignItems: 'flex-start' }}>
            <input type="radio" name="step-status" checked={status === c.status} onChange={() => setStatus(c.status)} />
            <span>
              {c.title}
              <span className="muted" style={{ display: 'block' }}>
                {c.what}
              </span>
            </span>
          </label>
        ))}
      </fieldset>
      <label className="field">
        Note for the team (optional, kept in History)
        <textarea className="textarea form-text" rows={3} maxLength={2000} value={note} onChange={(e) => setNote(e.target.value)} />
      </label>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div className="row" style={{ flexWrap: 'wrap' }}>
        <Button type="submit" disabled={busy}>
          Save
        </Button>
        <Button type="button" variant="ghost" onClick={onClose}>
          Cancel
        </Button>
        {step.mark && (
          <Button type="button" variant="ghost" disabled={busy} onClick={() => void save(null)}>
            Clear this status
          </Button>
        )}
      </div>
    </form>
  )
}
