import { useState } from 'react'
import { reviewStuck, runCodeReview, scoreSheetUrl, scoreText, type CodeReview, type TakeHome } from '../api/takeHome'
import { ScorecardPreview } from './Scorecard'
import { Badge, Button } from './ui'

/** ASMT-58: the score sheet itself: open it in a new tab, or save it. */
export function ScoreSheetLinks({ url, name }: { url: string; name: string }) {
  return (
    <>
      <a className="btn btn-sm btn-secondary" href={url} target="_blank" rel="noreferrer" aria-label={`View ${name}'s scorecard`}>
        View scorecard
      </a>
      <a className="btn btn-sm btn-ghost" href={`${url}?download=true`} download aria-label={`Download ${name}'s scorecard`}>
        Download PDF
      </a>
    </>
  )
}

/** The score, the points per area and the AI's two sentences. */
export function CodeReviewSummary({ review }: { review: CodeReview }) {
  if (review.score === null) return null
  return (
    <div className="stack code-review" style={{ gap: 4 }}>
      <div className="row" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'baseline' }}>
        <strong className="code-review-score">{scoreText(review.score, review.most)}</strong>
        <span className="muted">AI code review, to check before you decide</span>
        {review.most !== null && review.most !== 100 && <Badge>No full score</Badge>}
        {review.warnings > 0 && <Badge>{review.warnings === 1 ? '1 thing' : `${review.warnings} things`} to check, at the top of the scorecard</Badge>}
        {review.outdated && <Badge tone="danger">They sent another link since</Badge>}
      </div>
      <div>{review.summary}</div>
      <div className="row muted code-review-areas">
        {review.scores.map((s) => (
          <span key={s.label} title={s.reason}>
            {s.label} {s.most === 0 ? 'not asked' : `${s.points}/${s.most}`}
          </span>
        ))}
      </div>
    </div>
  )
}

/** ASMT-58: on an assignment that was handed in: have the AI read the code, then open or save its score sheet. */
export function CodeReviewPanel({ r, onChange }: { r: TakeHome; onChange: (message: string) => void }) {
  const review = r.codeReview ?? null
  const [asking, setAsking] = useState(false)
  const [previewing, setPreviewing] = useState(false)
  const [note, setNote] = useState(review?.note ?? '')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const running = review?.status === 'RUNNING'

  function start() {
    setBusy(true)
    setError(null)
    runCodeReview(r.id, note)
      .then(() => {
        setAsking(false)
        onChange(`The AI is reading ${r.candidateName}'s code. It takes a few minutes; the score shows here when it's done.`)
      })
      .catch((e: Error) => setError(e.message))
      .finally(() => setBusy(false))
  }

  return (
    <div className="stack" style={{ gap: 8 }}>
      {review && <CodeReviewSummary review={review} />}
      {running && <div role="status">The AI is reading the code. This takes a few minutes.</div>}
      {review && reviewStuck(review) && <div className="alert alert-error">No AI review{review.score !== null ? ' of the newest work' : ''}: {review.problem}</div>}
      <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
        {review && review.score !== null && (
          <>
            <ScoreSheetLinks url={scoreSheetUrl(r.id)} name={r.candidateName} />
            <Button size="sm" variant="ghost" aria-expanded={previewing} aria-label={`Preview ${r.candidateName}'s scorecard`} onClick={() => setPreviewing(!previewing)}>
              {previewing ? 'Close preview' : 'Preview'}
            </Button>
          </>
        )}
        {!running && !asking && (
          <Button size="sm" variant={review ? 'ghost' : 'secondary'} aria-label={`${review ? 'Review again' : 'Review'} with AI: ${r.candidateName}`} onClick={() => setAsking(true)}>
            {review ? 'Review again with AI' : 'Review with AI'}
          </Button>
        )}
      </div>
      {previewing && <ScorecardPreview takeHomeId={r.id} />}
      {asking && (
        <div className="stack" style={{ gap: 8 }}>
          <label className="field">
            What were they asked to do? (only if it wasn't the usual task)
            <textarea
              className="input"
              rows={2}
              maxLength={1000}
              value={note}
              placeholder="For example: four hours, no sign-in needed"
              onChange={(e) => setNote(e.target.value)}
            />
          </label>
          {review && review.score !== null && <p className="muted" style={{ margin: 0 }}>The scorecard there is stays, with its link. This makes the next version.</p>}
          {error && (
            <div role="alert" className="alert alert-error">
              {error}
            </div>
          )}
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <Button size="sm" variant="primary" disabled={busy} onClick={start}>
              {busy ? 'Starting…' : 'Start the review'}
            </Button>
            <Button size="sm" variant="ghost" onClick={() => setAsking(false)}>
              Cancel
            </Button>
          </div>
        </div>
      )}
    </div>
  )
}
