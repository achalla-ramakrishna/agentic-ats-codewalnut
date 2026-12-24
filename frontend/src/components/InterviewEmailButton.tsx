import { useState } from 'react'
import { ApiError } from '../api/client'
import { askForFeedback, connectGoogleUrl, emailPack } from '../api/interviews'
import { Button } from './ui'

/** A button that emails an interview's interviewers from the sender's Gmail, then says who got it. */
function InterviewEmailButton({ label, about, send }: { label: string; about: string; send: () => Promise<{ message: string }> }) {
  const [busy, setBusy] = useState(false)
  const [done, setDone] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [needsGoogle, setNeedsGoogle] = useState(false)

  async function run() {
    setBusy(true)
    setError(null)
    setNeedsGoogle(false)
    try {
      setDone((await send()).message)
    } catch (e) {
      if (e instanceof ApiError && e.status === 428) setNeedsGoogle(true)
      setError(e instanceof Error ? e.message : 'Could not send the email')
    } finally {
      setBusy(false)
    }
  }

  if (done) {
    return (
      <span className="muted" role="status" style={{ fontSize: 13 }}>
        {done}
      </span>
    )
  }
  return (
    <>
      <Button size="sm" variant="ghost" disabled={busy} onClick={() => void run()} aria-label={`${label} ${about}`}>
        {busy ? 'Sending…' : label}
      </Button>
      {error && (
        <span role="alert" className="alert alert-error" style={{ fontSize: 13 }}>
          {error}{' '}
          {needsGoogle && <a href={connectGoogleUrl(`${window.location.pathname}${window.location.search}`)}>Connect Google</a>}
        </span>
      )}
    </>
  )
}

/** INT-41: asks the interviewers who haven't given feedback, with a link to the form. */
export function AskFeedbackButton({ interviewId, candidateName }: { interviewId: string; candidateName: string }) {
  return <InterviewEmailButton label="Ask for feedback" about={`on ${candidateName}`} send={() => askForFeedback(interviewId)} />
}

/** INT-47: emails the interviewers their link (Meet, candidate details and feedback form) again. */
export function EmailPackButton({ interviewId, candidateName }: { interviewId: string; candidateName: string }) {
  return <InterviewEmailButton label="Email the interviewers" about={`for ${candidateName}`} send={() => emailPack(interviewId)} />
}
