import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import {
  DECISION_ICON,
  DECISION_LABEL,
  MARK_LABEL,
  getReview,
  reviewQueue,
  saveVerdict,
  type AnswerMark,
  type Decision,
  type Mark,
  type QueueRow,
  type ReviewPage,
} from '../api/aiReviews'
import { connectGoogleUrl } from '../api/interviews'
import { HOW_MATCHED, highest, matchParts } from '../api/match'
import { useCan } from '../auth/AuthContext'
import { ReviewContext } from '../components/ReviewContext'
import '../components/ReviewContext.css'
import { ShareInterview } from '../components/ShareInterview'
import { TestAnswers } from '../components/TestsSection'
import { Verdicts, verdictTone as tone } from '../components/Verdicts'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import '../components/tracker.css'

const DECISIONS: Decision[] = ['SELECT', 'HOLD', 'REJECT']
const MARKS: Mark[] = ['GOOD', 'OK', 'WEAK']
type Show = 'todo' | 'done' | 'all'
type SortBy = 'name' | 'opening' | 'match' | 'ai' | 'finished'

/** ASMT-60: as each heading sorts when it is first pressed. The best match is the order the list comes in. */
const SORTS: Record<SortBy, (a: QueueRow, b: QueueRow) => number> = {
  match: () => 0,
  name: (a, b) => a.candidateName.localeCompare(b.candidateName),
  opening: (a, b) => a.jobTitle.localeCompare(b.jobTitle),
  ai: (a, b) => highest(a.aiScore, b.aiScore),
  finished: (a, b) => (b.submittedAt ?? '').localeCompare(a.submittedAt ?? ''),
}

const when = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString(undefined, { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' }) : '–'

/** Completed AI interviews to watch and decide on (AINT-21): the ones you haven't decided on come first. */
export function AiReviewsPage({ embedded = false }: { embedded?: boolean }) {
  const [rows, setRows] = useState<QueueRow[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [show, setShow] = useState<Show>('todo')
  const [job, setJob] = useState('')
  const [search, setSearch] = useState('')
  const [sort, setSort] = useState<{ by: SortBy; turned: boolean }>({ by: 'match', turned: false })

  useEffect(() => {
    reviewQueue()
      .then((q) => setRows(q.interviews))
      .catch((e: Error) => setError(e.message))
  }, [])

  const jobs = useMemo(() => {
    const m = new Map<string, string>()
    rows?.forEach((r) => m.set(r.jobId, r.jobTitle))
    return [...m.entries()].sort((a, b) => a[1].localeCompare(b[1]))
  }, [rows])
  const inJob = (rows ?? []).filter((r) => !job || r.jobId === job)
  const todo = inJob.filter((r) => !r.mine).length
  const shown = inJob
    .filter((r) => (show === 'todo' ? !r.mine : show === 'done' ? !!r.mine : true))
    .filter((r) => r.candidateName.toLowerCase().includes(search.trim().toLowerCase()))
    .sort(SORTS[sort.by])
  if (sort.turned) shown.reverse()
  const heading = (by: SortBy, label: string, left = false, title?: string) => {
    const on = sort.by === by
    const up = (by === 'name' || by === 'opening') !== sort.turned
    return (
      <th style={left ? { textAlign: 'left' } : undefined} aria-sort={on ? (up ? 'ascending' : 'descending') : undefined}>
        <button type="button" className="sort-by" title={title} onClick={() => setSort({ by, turned: on && !sort.turned })}>
          {label}
          <span aria-hidden="true">{on ? (up ? ' ▲' : ' ▼') : ' ↕'}</span>
        </button>
      </th>
    )
  }

  return (
    <>
      {!embedded && (
        <PageHeader
          title="AI interview reviews"
          description="Watch completed AI interviews, check the answers against the role’s must-haves and the candidate’s résumé, and say whether they go to the next round. Interviews assigned to you come first; ones assigned to someone else aren’t shown."
        />
      )}
      <Card className="stack" style={{ gap: 10 }}>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
          <div className="row" style={{ gap: 4 }} role="group" aria-label="Show">
            <Button size="sm" variant={show === 'todo' ? 'primary' : 'ghost'} onClick={() => setShow('todo')}>
              To review ({todo})
            </Button>
            <Button size="sm" variant={show === 'done' ? 'primary' : 'ghost'} onClick={() => setShow('done')}>
              Reviewed by me ({inJob.length - todo})
            </Button>
            <Button size="sm" variant={show === 'all' ? 'primary' : 'ghost'} onClick={() => setShow('all')}>
              All ({inJob.length})
            </Button>
          </div>
          {jobs.length > 1 && (
            <select aria-label="Opening" value={job} onChange={(e) => setJob(e.target.value)}>
              <option value="">All openings</option>
              {jobs.map(([id, title]) => (
                <option key={id} value={id}>
                  {title}
                </option>
              ))}
            </select>
          )}
          <input type="search" placeholder="Search by name" aria-label="Search by name" value={search} onChange={(e) => setSearch(e.target.value)} />
        </div>
        {rows === null && !error && <p className="muted">Loading…</p>}
        {rows && shown.length === 0 && (
          <p className="muted" style={{ margin: 0 }}>
            {show === 'todo' ? 'Nothing waiting for you — every completed AI interview has your verdict.' : 'No AI interviews here.'}
          </p>
        )}
        {shown.length > 0 && (
          <div style={{ overflowX: 'auto' }}>
            <table className="bank-grid" aria-label="AI interviews to review" style={{ fontSize: 14, width: '100%' }}>
              <thead>
                <tr>
                  {heading('name', 'Candidate', true)}
                  {heading('opening', 'Opening', true)}
                  {heading('match', 'Best match', true, HOW_MATCHED)}
                  {heading('ai', 'AI score')}
                  {heading('finished', 'Finished')}
                  <th style={{ textAlign: 'left' }}>Verdicts</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {shown.map((r) => (
                  <tr key={r.inviteId}>
                    <td style={{ textAlign: 'left' }}>
                      <Link to={`/ai-reviews/${r.inviteId}`}>{r.candidateName}</Link>
                      {r.assignedToMe && (
                        <>
                          {' '}
                          <Badge tone="primary">Your list</Badge>
                        </>
                      )}
                      {r.match?.closed && (
                        <>
                          {' '}
                          <Badge>{r.match.closed}</Badge>
                        </>
                      )}
                    </td>
                    <td style={{ textAlign: 'left' }}>{r.jobTitle}</td>
                    <td style={{ textAlign: 'left' }}>
                      <strong>{r.match?.points ?? '–'}</strong>
                      {r.match && <div className="muted" style={{ fontSize: 12 }}>{matchParts(r.match)}</div>}
                    </td>
                    <td>{r.aiScore != null ? <strong>{r.aiScore}</strong> : <span className="muted">{r.evaluation === 'PENDING' ? 'reviewing…' : '–'}</span>}</td>
                    <td>{when(r.submittedAt)}</td>
                    <td style={{ textAlign: 'left' }}>
                      <Verdicts verdicts={r.verdicts} />
                    </td>
                    <td>
                      <Link className="btn btn-sm btn-ghost" to={`/ai-reviews/${r.inviteId}`}>
                        {r.mine ? 'Change' : 'Review'}
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </>
  )
}

/** One AI interview: watch the answers, mark them, and decide (AINT-21). */
export function AiReviewPage() {
  const { id = '' } = useParams()
  const navigate = useNavigate()
  const isReviewer = useCan('REVIEW_AI_INTERVIEWS')
  const [page, setPage] = useState<ReviewPage | null>(null)
  const canReview = isReviewer && !page?.forInterviewer
  const [error, setError] = useState<string | null>(null)
  const [decision, setDecision] = useState<Decision | null>(null)
  const [feedback, setFeedback] = useState('')
  const [notes, setNotes] = useState('')
  const [emailTeam, setEmailTeam] = useState(true)
  const [marks, setMarks] = useState<Record<number, AnswerMark>>({})
  const [busy, setBusy] = useState(false)
  const [saved, setSaved] = useState<string | null>(null)

  useEffect(() => {
    setPage(null)
    setSaved(null)
    setError(null)
    getReview(id)
      .then((p) => {
        setPage(p)
        const mine = p.verdicts.find((v) => v.mine)
        setDecision(mine?.decision ?? null)
        setFeedback(mine?.feedback ?? '')
        setNotes(mine?.notes ?? '')
        setMarks(Object.fromEntries((mine?.marks ?? []).map((m) => [m.position, m])))
      })
      .catch((e: Error) => setError(e.message))
  }, [id])

  const setMark = (position: number, change: Partial<AnswerMark>) =>
    setMarks((all) => ({ ...all, [position]: { ...(all[position] ?? { position, mark: null, note: null }), ...change } }))

  async function save(e: FormEvent, next: boolean) {
    e.preventDefault()
    if (!decision) return
    setBusy(true)
    setError(null)
    try {
      const p = await saveVerdict(id, { decision, feedback, marks: Object.values(marks), notes, emailTeam })
      setPage(p)
      const emailed = p.emailResult ? ` ${p.emailResult}` : ''
      if (p.emailResult?.includes('Connect Google')) {
        setSaved(p.emailResult)
        return
      }
      if (next) {
        const q = await reviewQueue()
        const nextOne = q.interviews.find((r) => !r.mine && r.inviteId !== id)
        if (nextOne) {
          navigate(`/ai-reviews/${nextOne.inviteId}`)
          window.scrollTo(0, 0)
          return
        }
        setSaved(`Saved. That was the last one waiting for you.${emailed}`)
      } else {
        setSaved(`Saved. The recruiter sees your verdict in the opening’s AI interview ranking and the candidate’s team notes.${emailed}`)
      }
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
    }
  }

  if (error && !page) {
    return (
      <>
        <PageHeader title="AI interview review" />
        <Card>
          <div role="alert" className="alert alert-error">
            {error}
          </div>
          <Link to="/ai-reviews">Back to AI interview reviews</Link>
        </Card>
      </>
    )
  }
  if (!page) return <p className="muted">Loading…</p>

  const d = page.detail
  const others = page.verdicts.filter((v) => !v.mine)
  const needsReason = decision !== null && decision !== 'SELECT'
  return (
    <>
      <PageHeader
        title={page.candidateName}
        description={`AI interview · ${page.jobTitle} · finished ${when(d.invite.submittedAt)}${d.invite.honestyConfirmedAt ? ` · ✋ agreed to answer honestly ${when(d.invite.honestyConfirmedAt)}` : ''}`}
        actions={!page.forInterviewer && <ShareInterview inviteId={page.inviteId} candidateName={page.candidateName} jobTitle={page.jobTitle} />}
      />
      <div className="stack" style={{ gap: 12 }}>
        {canReview ? (
          <Link to="/ai-reviews">← All AI interview reviews</Link>
        ) : page.forInterviewer ? (
          <Link to="/interviews">← Interviews</Link>
        ) : (
          <Link to={`/jobs/${page.jobId}?tab=interview`}>← Back to the opening</Link>
        )}
        {others.length > 0 && (
          <Card className="stack" style={{ gap: 6 }} aria-label="Other reviewers">
            <strong>Other reviewers</strong>
            {others.map((v) => (
              <div key={v.reviewerEmail}>
                <Badge tone={tone(v.decision)}>
                  {DECISION_ICON[v.decision]} {v.decisionLabel}
                </Badge>{' '}
                <strong>{v.reviewerName}</strong> <span className="muted">· {when(v.updatedAt)}</span>
                {v.feedback && <div style={{ whiteSpace: 'pre-wrap', fontSize: 14 }}>{v.feedback}</div>}
                {v.notes && (
                  <div style={{ whiteSpace: 'pre-wrap', fontSize: 14 }}>
                    <span className="muted">Notes for the team: </span>
                    {v.notes}
                  </div>
                )}
              </div>
            ))}
          </Card>
        )}
        <div className="review-layout">
        <aside className="review-aside" aria-label="Job and résumé">
          <ReviewContext inviteId={page.inviteId} job={page.job} resume={page.resume} />
        </aside>
        <Card>
          <p className="muted" style={{ margin: '0 0 6px', fontSize: 13 }}>
            Watch each answer and compare it with “Look for”, the role’s must-haves and the candidate’s résumé.{' '}
            {page.forInterviewer
              ? 'Answers about salary and joining are left out for interviewers.'
              : 'Marking answers is optional; it helps the next reviewer and the recruiter.'}
          </p>
          <TestAnswers
            inviteId={page.inviteId}
            answers={d.answers}
            sections={d.sections}
            activity={d.activity}
            interview={d.review}
            answerExtra={(a) => canReview && (
              <div className="row" style={{ gap: 4, flexWrap: 'wrap' }} role="group" aria-label={`Your mark for question ${a.position}`}>
                {MARKS.map((m) => (
                  <Button
                    key={m}
                    size="sm"
                    variant={marks[a.position]?.mark === m ? 'primary' : 'ghost'}
                    aria-pressed={marks[a.position]?.mark === m}
                    onClick={() => setMark(a.position, { mark: marks[a.position]?.mark === m ? null : m })}
                  >
                    {MARK_LABEL[m]}
                  </Button>
                ))}
                <input
                  aria-label={`Note on question ${a.position}`}
                  placeholder="Note (optional)"
                  value={marks[a.position]?.note ?? ''}
                  onChange={(e) => setMark(a.position, { note: e.target.value })}
                  style={{ flex: '1 1 200px', fontSize: 13 }}
                />
              </div>
            )}
          />
        </Card>
        </div>
        {canReview && (
        <Card className="stack" style={{ gap: 10 }}>
          <form className="stack" style={{ gap: 10 }} onSubmit={(e) => void save(e, false)} aria-label="Your verdict">
            <strong>Your verdict</strong>
            <div className="row" style={{ gap: 6, flexWrap: 'wrap' }} role="radiogroup" aria-label="Decision">
              {DECISIONS.map((x) => (
                <Button
                  key={x}
                  role="radio"
                  aria-checked={decision === x}
                  variant={decision === x ? 'primary' : 'ghost'}
                  onClick={() => setDecision(x)}
                >
                  {DECISION_ICON[x]} {DECISION_LABEL[x]}
                </Button>
              ))}
            </div>
            <label className="stack" style={{ gap: 4 }}>
              <span>
                Feedback{' '}
                <span className="muted">{needsReason ? '(required — why?)' : '(optional: strengths, what to probe in the next round)'}</span>
              </span>
              <textarea
                value={feedback}
                onChange={(e) => setFeedback(e.target.value)}
                maxLength={4000}
                style={{ fontFamily: 'inherit', fontSize: 14, minHeight: 100 }}
              />
            </label>
            <label className="stack" style={{ gap: 4 }}>
              <span>
                Notes for the team <span className="muted">(optional: what you want next, e.g. what to check in the Google Meet)</span>
              </span>
              <textarea
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
                maxLength={2000}
                style={{ fontFamily: 'inherit', fontSize: 14, minHeight: 70 }}
              />
            </label>
            {page.emailTo && (
              <label className="row" style={{ gap: 6, alignItems: 'flex-start' }}>
                <input type="checkbox" checked={emailTeam} onChange={(e) => setEmailTeam(e.target.checked)} />
                <span>
                  Email this review to {page.emailTo} <span className="muted">(internal, never the candidate; from your Gmail)</span>
                </span>
              </label>
            )}
            {error && (
              <div role="alert" className="alert alert-error">
                {error}
              </div>
            )}
            {saved && (
              <div role="status" className="alert alert-info">
                {saved}
                {saved.includes('Connect Google') && (
                  <>
                    {' '}
                    <a className="btn btn-secondary btn-sm" href={connectGoogleUrl(window.location.pathname)}>
                      Connect Google
                    </a>
                  </>
                )}
              </div>
            )}
            <div className="row" style={{ gap: 8 }}>
              <Button type="submit" disabled={busy || !decision || (needsReason && !feedback.trim())}>
                Save verdict
              </Button>
              <Button
                variant="ghost"
                disabled={busy || !decision || (needsReason && !feedback.trim())}
                onClick={(e) => void save(e as unknown as FormEvent, true)}
              >
                Save and review next →
              </Button>
            </div>
            <span className="muted" style={{ fontSize: 12 }}>
              Your verdict is shared with the hiring team, never with the candidate. Moving the candidate is still the recruiter’s call.
            </span>
          </form>
        </Card>
        )}
      </div>
    </>
  )
}
