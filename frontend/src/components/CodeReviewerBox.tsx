import { useEffect, useState } from 'react'
import { codeReviewers } from '../api/takeHome'
import { updateJob, type Job } from '../api/tracker'

/** ASMT-54: who reviews this opening's coding assignments, unless someone else is picked when sending one. */
export function CodeReviewerBox({ job, onSaved }: { job: Job; onSaved: (job: Job) => void }) {
  const [people, setPeople] = useState<{ name: string; email: string }[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)
  const now = job.codeReviewerEmail ?? ''

  useEffect(() => {
    codeReviewers().then(setPeople).catch((e: Error) => setError(e.message))
  }, [])

  async function choose(email: string) {
    setBusy(true)
    setError(null)
    setSaved(false)
    try {
      onSaved(await updateJob(job.id, { codeReviewerEmail: email }))
      setSaved(true)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="stack" style={{ gap: 8 }}>
      <label className="field" style={{ maxWidth: 360 }}>
        Code reviewer
        <select className="select" value={now} disabled={busy} onChange={(e) => void choose(e.target.value)}>
          <option value="">Nobody yet: the hiring team reviews</option>
          {now && !people.some((p) => p.email.toLowerCase() === now.toLowerCase()) && <option value={now}>{now}</option>}
          {people.map((p) => (
            <option key={p.email} value={p.email}>
              {p.name}
            </option>
          ))}
        </select>
      </label>
      <span className="muted" style={{ fontSize: 13 }}>
        They get the pull request and the coding feedback form when a candidate hands in. Add people with the Reviewer role under Settings, Users.
      </span>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {saved && <span role="status">Saved.</span>}
    </div>
  )
}
