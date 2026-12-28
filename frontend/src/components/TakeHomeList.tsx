import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useCan } from '../auth/AuthContext'
import { cancelTakeHome, listTakeHomes, reviewStuck, runAllCodeReviews, TAKE_HOME_VERDICT, workLabel, type TakeHome } from '../api/takeHome'
import { CodeReviewPanel } from './CodeReviewPanel'
import { CodingReviewForm } from './CodingReviewForm'
import { Badge, Button, Card } from './ui'

const when = (iso: string) =>
  new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit', timeZone: 'Asia/Kolkata' })

/** ASMT-52: take-home coding assignments with their status, pull request and the reviewer's scores. */
export function TakeHomeList({ jobId }: { jobId?: string }) {
  const [rows, setRows] = useState<TakeHome[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const opensJobs = useCan('VIEW_JOBS')
  const team = useCan('MANAGE_JOBS')

  const load = useCallback(() => {
    listTakeHomes(jobId)
      .then(setRows)
      .catch((e: Error) => setError(e.message))
  }, [jobId])
  useEffect(load, [load])
  // ASMT-58: a review takes minutes; look again until it is done.
  const reading = rows?.some((r) => r.codeReview?.status === 'RUNNING') ?? false
  useEffect(() => {
    if (!reading) return
    const timer = window.setInterval(load, 15_000)
    return () => window.clearInterval(timer)
  }, [reading, load])

  if (error)
    return (
      <p role="alert" className="alert alert-error">
        {error}
      </p>
    )
  if (!rows) return <p className="muted">Loading…</p>
  const waiting = rows.filter((r) => r.status === 'SUBMITTED')
  const toReview = waiting.length
  const unread = waiting.filter((r) => !r.codeReview || (reviewStuck(r.codeReview) && r.codeReview.score === null)).length

  function readAll() {
    if (!window.confirm(`Have the AI review the code of everyone waiting (${unread}${jobId ? ' on this opening, and those on other openings' : ''})? Each review costs about one to one and a half dollars and takes a few minutes. Nothing is sent to the candidates.`)) return
    runAllCodeReviews()
      .then((x) => {
        setNotice(`The AI is reading ${x.started} ${x.started === 1 ? "person's" : "people's"} code, two at a time. The scores show here as they are done.`)
        load()
      })
      .catch((e: Error) => setNotice(e.message))
  }
  return (
    <div className="stack">
      {notice && <div className="alert alert-info">{notice}</div>}
      {rows.length === 0 ? (
        <p className="muted" style={{ margin: 0 }}>
          {opensJobs ? (
            <>
              No coding assignments sent yet. On an opening's Candidates tab, tick candidates and click{' '}
              <strong>💻 Send coding assignment</strong>.
            </>
          ) : (
            'No pull requests for you to review yet.'
          )}
        </p>
      ) : (
        toReview > 0 && (
          <div className="row" style={{ justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
            <p style={{ margin: 0 }}>
              {toReview} coding assignment{toReview === 1 ? '' : 's'} waiting for a review.
            </p>
            {team && unread > 0 && (
              <Button size="sm" variant="secondary" onClick={readAll}>
                Review everyone waiting with AI ({unread})
              </Button>
            )}
          </div>
        )
      )}
      {rows.map((r) => (
        <Row
          key={r.id}
          r={r}
          showJob={!jobId}
          opensJobs={opensJobs}
          onChange={(m) => {
            setNotice(m)
            load()
          }}
        />
      ))}
    </div>
  )
}

function Row({ r, showJob, opensJobs, onChange }: { r: TakeHome; showJob: boolean; opensJobs: boolean; onChange: (message: string) => void }) {
  const [open, setOpen] = useState(false)
  const avg = Object.values(r.scores)
  const average = avg.length ? (avg.reduce((a, b) => a + b, 0) / avg.length).toFixed(1) : null

  return (
    <Card>
      <div className="stack" style={{ gap: 6 }} aria-label={`Coding assignment for ${r.candidateName}`}>
        <div className="row" style={{ justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
          <div>
            <strong>{r.candidateName}</strong> <span className="muted">· {r.templateTitle}</span>
            {showJob && (
              <>
                {' · '}
                {opensJobs ? <Link to={`/jobs/${r.jobId}`}>{r.jobTitle}</Link> : r.jobTitle}
              </>
            )}
          </div>
          <Badge tone={r.status === 'SUBMITTED' ? 'primary' : r.status === 'CANCELLED' || r.statusLabel === 'Past the deadline' ? 'danger' : 'neutral'}>
            {r.statusLabel}
          </Badge>
        </div>
        <div className="muted" style={{ fontSize: 13 }}>
          {r.outside ? (
            <>Sent by email {when(r.sentAt)}</>
          ) : (
            <>
              Up to {r.effortHours} h · due {when(r.dueAt)} · from <code>{r.revision}</code>
            </>
          )}
          {r.reviewerName && <> · reviewer {r.reviewerName}</>}
          {!r.outside && <> · sent {when(r.sentAt)}</>}
          {r.openedAt && <> · opened {when(r.openedAt)}</>}
        </div>
        {r.prUrl && (
          <div>
            {workLabel(r.prUrl)}:{' '}
            <a href={r.prUrl} target="_blank" rel="noreferrer">
              {r.prUrl.replace('https://github.com/', '')}
            </a>{' '}
            <span className="muted">· handed in {when(r.submittedAt ?? r.sentAt)}</span>
            {r.candidateNotes && <div className="muted">“{r.candidateNotes}”</div>}
          </div>
        )}
        {r.prUrl && r.canReview && <CodeReviewPanel r={r} onChange={onChange} />}
        {r.status === 'REVIEWED' && (
          <div className="stack" style={{ gap: 4 }}>
            <div>
              <strong>{r.verdict ? TAKE_HOME_VERDICT[r.verdict] : 'Reviewed'}</strong>
              {average && <> · average {average}/5</>}
              {r.review && <> · {r.review.reason}</>}
              {!r.review && r.reviewNotes && <span className="muted"> · {r.reviewNotes}</span>}
            </div>
            {r.review?.good && <div>What was good: {r.review.good}</div>}
            {r.review?.improve && <div>What needs improving: {r.review.improve}</div>}
            {r.review?.ask && <div>Ask in the interview: {r.review.ask}</div>}
          </div>
        )}
        <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
          {r.canReview && (
            <Button size="sm" variant={r.status === 'SUBMITTED' ? 'primary' : 'secondary'} onClick={() => setOpen(!open)}>
              {r.status === 'REVIEWED' ? 'Edit review' : r.draft ? 'Continue review' : 'Accept or reject'}
            </Button>
          )}
          {r.link && r.status !== 'REVIEWED' && r.status !== 'CANCELLED' && (
            <>
              <Button
                size="sm"
                variant="secondary"
                onClick={() => {
                  void navigator.clipboard?.writeText(r.link ?? '')
                  onChange(`Copied ${r.candidateName}'s link: paste it in WhatsApp or email.`)
                }}
              >
                🔗 Copy candidate's link
              </Button>
              <Button
                size="sm"
                variant="ghost"
                onClick={() => {
                  if (!window.confirm(`Cancel ${r.candidateName}'s coding assignment? Their link stops working.`)) return
                  cancelTakeHome(r.id)
                    .then(() => onChange(`Cancelled ${r.candidateName}'s coding assignment.`))
                    .catch((e: Error) => onChange(e.message))
                }}
              >
                Cancel
              </Button>
            </>
          )}
        </div>
        {open && (
          <CodingReviewForm
            r={r}
            onDraft={() => onChange(`Draft saved. Only you can see it until you save the review of ${r.candidateName}.`)}
            onSaved={() => {
              setOpen(false)
              onChange(`Saved your review of ${r.candidateName}. The interviewer and the hiring team can see it.`)
            }}
          />
        )}
      </div>
    </Card>
  )
}
