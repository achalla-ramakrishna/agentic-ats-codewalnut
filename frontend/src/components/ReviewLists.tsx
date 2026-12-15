import { useEffect, useState } from 'react'
import { assignReviews, listReviewers, type Reviewer } from '../api/aiReviews'
import { Button, Card } from './ui'

/**
 * Review lists (AINT-39): who reviews AI interviews, how many are on each list, and "Assign the next N waiting" to a
 * reviewer. Each interview is on one list only; the reviewer is emailed theirs with links.
 */
export function ReviewLists({
  jobs,
  jobId,
  version,
  onChanged,
}: {
  jobs: [string, string][]
  jobId: string
  /** Bumped when interviews are assigned elsewhere on the page, to refresh the counts. */
  version: number
  onChanged: () => void
}) {
  const [reviewers, setReviewers] = useState<Reviewer[] | null>(null)
  const [who, setWho] = useState('')
  const [count, setCount] = useState(10)
  const [job, setJob] = useState(jobId)
  const [email, setEmail] = useState(true)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = () =>
    listReviewers()
      .then((r) => {
        setReviewers(r)
        setWho((w) => w || r[0]?.email || '')
      })
      .catch((e: Error) => setError(e.message))
  useEffect(() => {
    void load()
  }, [version])
  useEffect(() => setJob(jobId), [jobId])

  async function assign() {
    setBusy(true)
    setError(null)
    setNotice(null)
    try {
      const r = await assignReviews({ reviewerEmail: who, count, jobId: job || undefined, email })
      const name = reviewers?.find((x) => x.email === who)?.name ?? who
      setNotice(
        r.assigned === 0
          ? 'Nothing waiting to assign: every taken interview is already on someone’s list or reviewed.'
          : `Put ${r.assigned} on ${name}’s list.${r.emailResult ? ` ${r.emailResult}` : ''}`,
      )
      await load()
      onChanged()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not assign')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card className="stack" style={{ gap: 8 }}>
      <h2 className="aii-h2" style={{ margin: 0 }}>
        👥 Review lists
      </h2>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {reviewers && reviewers.length === 0 && (
        <p className="muted" style={{ margin: 0 }}>
          Nobody reviews AI interviews yet. Give people the AI interview reviewer or Hiring manager role under Users.
        </p>
      )}
      {reviewers && reviewers.length > 0 && (
        <>
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            {reviewers.map((r) => (
              <span key={r.email} className="aii-step" style={{ minWidth: 0 }}>
                <strong>{r.name}</strong>
                <span className="aii-tile-label">
                  {r.toReview} to review · {r.reviewed} reviewed
                </span>
              </span>
            ))}
          </div>
          <div className="aii-actions" role="group" aria-label="Assign interviews">
            <span>
              Assign the next{' '}
              <input type="number" min={1} max={200} aria-label="How many to assign" value={count} onChange={(e) => setCount(Number(e.target.value))} style={{ width: 56 }} />{' '}
              waiting to
            </span>
            <select aria-label="Reviewer" value={who} onChange={(e) => setWho(e.target.value)}>
              {reviewers.map((r) => (
                <option key={r.email} value={r.email}>
                  {r.name}
                </option>
              ))}
            </select>
            <select aria-label="From opening" value={job} onChange={(e) => setJob(e.target.value)}>
              <option value="">from any opening</option>
              {jobs.map(([id, title]) => (
                <option key={id} value={id}>
                  from {title}
                </option>
              ))}
            </select>
            <label>
              <input type="checkbox" checked={email} onChange={(e) => setEmail(e.target.checked)} /> Email them their list
            </label>
            <Button size="sm" disabled={busy || !who || count < 1} onClick={() => void assign()}>
              Assign
            </Button>
          </div>
          <span className="muted" style={{ fontSize: 13 }}>
            Oldest finished first; each interview goes on one list only, and reviewers see only theirs. To pick by hand, tick
            candidates below and use Assign ticked.
          </span>
        </>
      )}
      {notice && (
        <div role="status" className="alert alert-info">
          {notice}
        </div>
      )}
    </Card>
  )
}
