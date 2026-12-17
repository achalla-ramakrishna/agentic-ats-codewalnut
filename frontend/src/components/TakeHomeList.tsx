import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { cancelTakeHome, listTakeHomes, reviewTakeHome, type TakeHome } from '../api/takeHome'
import { Badge, Button, Card } from './ui'

const VERDICTS = [
  { key: 'HIRE', label: 'Hire' },
  { key: 'MAYBE', label: 'Maybe' },
  { key: 'NO_HIRE', label: 'No hire' },
] as const

const when = (iso: string) =>
  new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit', timeZone: 'Asia/Kolkata' })

/** ASMT-52: take-home coding assignments with their status, pull request and the reviewer's scores. */
export function TakeHomeList({ jobId }: { jobId?: string }) {
  const [rows, setRows] = useState<TakeHome[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const load = useCallback(() => {
    listTakeHomes(jobId)
      .then(setRows)
      .catch((e: Error) => setError(e.message))
  }, [jobId])
  useEffect(load, [load])

  if (error)
    return (
      <p role="alert" className="alert alert-error">
        {error}
      </p>
    )
  if (!rows) return <p className="muted">Loading…</p>
  const toReview = rows.filter((r) => r.status === 'SUBMITTED').length
  return (
    <div className="stack">
      {notice && <div className="alert alert-info">{notice}</div>}
      {rows.length === 0 ? (
        <p className="muted" style={{ margin: 0 }}>
          No coding assignments sent yet. On an opening's Candidates tab, tick candidates and click{' '}
          <strong>💻 Send coding assignment</strong>.
        </p>
      ) : (
        toReview > 0 && <p style={{ margin: 0 }}>{toReview} pull request{toReview === 1 ? '' : 's'} waiting for a review.</p>
      )}
      {rows.map((r) => (
        <Row
          key={r.id}
          r={r}
          showJob={!jobId}
          onChange={(m) => {
            setNotice(m)
            load()
          }}
        />
      ))}
    </div>
  )
}

function Row({ r, showJob, onChange }: { r: TakeHome; showJob: boolean; onChange: (message: string) => void }) {
  const [open, setOpen] = useState(false)
  const [scores, setScores] = useState<Record<string, number>>(r.scores)
  const [notes, setNotes] = useState(r.reviewNotes ?? '')
  const [verdict, setVerdict] = useState<string | null>(r.verdict)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const avg = Object.values(r.scores)
  const average = avg.length ? (avg.reduce((a, b) => a + b, 0) / avg.length).toFixed(1) : null

  async function save() {
    setBusy(true)
    setError(null)
    try {
      await reviewTakeHome(r.id, scores, notes, verdict)
      setOpen(false)
      onChange(`Saved your review of ${r.candidateName}. It's in their team notes.`)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card>
      <div className="stack" style={{ gap: 6 }} aria-label={`Coding assignment for ${r.candidateName}`}>
        <div className="row" style={{ justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
          <div>
            <strong>{r.candidateName}</strong> <span className="muted">· {r.templateTitle}</span>
            {showJob && (
              <>
                {' · '}
                <Link to={`/jobs/${r.jobId}`}>{r.jobTitle}</Link>
              </>
            )}
          </div>
          <Badge tone={r.status === 'SUBMITTED' ? 'primary' : r.status === 'CANCELLED' || r.statusLabel === 'Past the deadline' ? 'danger' : 'neutral'}>
            {r.statusLabel}
          </Badge>
        </div>
        <div className="muted" style={{ fontSize: 13 }}>
          Up to {r.effortHours} h · due {when(r.dueAt)} · from <code>{r.revision}</code>
          {r.reviewerName && <> · reviewer {r.reviewerName}</>} · sent {when(r.sentAt)}
          {r.openedAt && <> · opened {when(r.openedAt)}</>}
        </div>
        {r.prUrl && (
          <div>
            Pull request:{' '}
            <a href={r.prUrl} target="_blank" rel="noreferrer">
              {r.prUrl.replace('https://github.com/', '')}
            </a>{' '}
            <span className="muted">· handed in {when(r.submittedAt ?? r.sentAt)}</span>
            {r.candidateNotes && <div className="muted">“{r.candidateNotes}”</div>}
          </div>
        )}
        {r.status === 'REVIEWED' && (
          <div>
            <strong>{VERDICTS.find((v) => v.key === r.verdict)?.label ?? 'Reviewed'}</strong>
            {average && <> · average {average}/5</>}
            {r.reviewNotes && <span className="muted"> · {r.reviewNotes}</span>}
          </div>
        )}
        <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
          {r.canReview && (
            <Button size="sm" variant={r.status === 'SUBMITTED' ? 'primary' : 'secondary'} onClick={() => setOpen(!open)}>
              {r.status === 'REVIEWED' ? 'Edit review' : '✅ Review'}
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
          <div className="stack" style={{ gap: 6, borderTop: '1px solid var(--border, #ddd)', paddingTop: 8 }}>
            {r.rubric.map((c) => (
              <label key={c} className="row" style={{ gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                <select
                  value={scores[c] ?? ''}
                  onChange={(e) => setScores({ ...scores, [c]: Number(e.target.value) })}
                  aria-label={`Score: ${c.split(':')[0]}`}
                >
                  <option value="">–</option>
                  {[1, 2, 3, 4, 5].map((n) => (
                    <option key={n} value={n}>
                      {n}
                    </option>
                  ))}
                </select>
                <span>{c}</span>
              </label>
            ))}
            <textarea rows={3} value={notes} onChange={(e) => setNotes(e.target.value)} aria-label="Review notes" placeholder="Notes for the team" />
            <div className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
              {VERDICTS.map((v) => (
                <Button key={v.key} size="sm" variant={verdict === v.key ? 'primary' : 'secondary'} onClick={() => setVerdict(v.key)}>
                  {v.label}
                </Button>
              ))}
            </div>
            {error && (
              <p role="alert" className="alert alert-error">
                {error}
              </p>
            )}
            <div>
              <Button size="sm" disabled={busy} onClick={save}>
                {busy ? 'Saving…' : 'Save review'}
              </Button>
            </div>
          </div>
        )}
      </div>
    </Card>
  )
}
