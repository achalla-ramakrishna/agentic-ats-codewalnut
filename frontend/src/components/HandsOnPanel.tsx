import { useEffect, useState } from 'react'
import {
  askInterviewers,
  draftHandsOn,
  handsOnForJob,
  handsOnInterviewers,
  reviewHandsOn,
  saveHandsOn,
  scoreHandsOn,
  startHandsOn,
  type HandsOn,
  type HandsOnPerson,
  type HandsOnSession,
} from '../api/handsOn'
import { connectGoogleUrl } from '../api/interviews'
import { listApplications, type ApplicationRow } from '../api/tracker'
import { Badge, Button, Card } from './ui'
import './HandsOnPanel.css'

const when = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString(undefined, { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' }) : null

const VERDICT_LABEL: Record<string, string> = { HIRE: '✅ Hire', MAYBE: '🤔 Maybe', NO_HIRE: '❌ No hire' }

/**
 * ASMT-50: the opening's hands-on coding assignment. The hiring team drafts it from the JD and edits it, and asks the
 * interviewers to approve it; interviewers approve or ask for changes; on a call, an interviewer makes a candidate's
 * private link, the candidate shares their screen and works (AI tools allowed), and the interviewer scores the rubric.
 */
export function HandsOnPanel({ jobId, initial }: { jobId?: string; initial?: HandsOn | null }) {
  const [a, setA] = useState<HandsOn | null | undefined>(initial)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [editing, setEditing] = useState(false)

  useEffect(() => {
    if (initial !== undefined || !jobId) return
    handsOnForJob(jobId)
      .then(setA)
      .catch((e: Error) => setError(e.message))
  }, [jobId, initial])
  useEffect(() => setA(initial), [initial])

  async function act<T>(fn: () => Promise<T>, after: (r: T) => void) {
    setBusy(true)
    setError(null)
    setMessage(null)
    try {
      after(await fn())
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save')
    } finally {
      setBusy(false)
    }
  }

  const notice = (
    <>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {message && (
        <div role="status" className="alert alert-info">
          {message}
          {message.includes('Connect Google') && (
            <>
              {' '}
              <a className="btn btn-secondary btn-sm" href={connectGoogleUrl(window.location.pathname)}>
                Connect Google
              </a>
            </>
          )}
        </div>
      )}
    </>
  )

  if (a === undefined) return <p className="muted">Loading…</p>
  if (a === null) {
    return (
      <Card className="stack" style={{ gap: 10 }}>
        <h2 className="hands-on-h2">💻 Hands-on coding assignment</h2>
        <p style={{ margin: 0 }}>
          Every hire does a hands-on assignment live with an interviewer: they share their screen, work in their own editor and
          may use Claude or any AI tool. We judge how well they deliver quality with AI.
        </p>
        <p className="muted" style={{ margin: 0 }}>
          Draft it from this opening’s job description, check it, then send it to the interviewers to approve.
        </p>
        {notice}
        {jobId && (
          <div>
            <Button disabled={busy} onClick={() => void act(() => draftHandsOn(jobId), setA)}>
              {busy ? 'Drafting…' : '✨ Draft from the job description'}
            </Button>
          </div>
        )}
      </Card>
    )
  }

  return (
    <div className="stack" style={{ gap: 12 }}>
      <Card className="stack" style={{ gap: 10 }}>
        <div className="row" style={{ justifyContent: 'space-between', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
          <h2 className="hands-on-h2">
            💻 {a.title} <span className="muted hands-on-small">· {a.minutes} minutes · {a.jobTitle}</span>
          </h2>
          <Badge tone={a.status === 'APPROVED' ? 'primary' : a.status === 'CHANGES_REQUESTED' ? 'danger' : 'neutral'}>{a.statusLabel}</Badge>
        </div>
        {notice}
        {editing ? (
          <Editor
            a={a}
            busy={busy}
            onCancel={() => setEditing(false)}
            onSave={(input) =>
              void act(
                () => saveHandsOn(a.id, input),
                (r) => {
                  setA(r)
                  setEditing(false)
                  setMessage('Saved. It’s a draft again: send it to the interviewers when it’s ready.')
                },
              )
            }
          />
        ) : (
          <Brief a={a} />
        )}
        {a.canEdit && !editing && (
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <Button variant="secondary" size="sm" onClick={() => setEditing(true)}>
              Edit
            </Button>
            <Button
              variant="ghost"
              size="sm"
              disabled={busy}
              onClick={() => {
                if (window.confirm('Draft it again from the job description? Your edits and the interviewers’ answers are replaced.'))
                  void act(() => draftHandsOn(a.jobId), setA)
              }}
            >
              ✨ Draft again from the JD
            </Button>
          </div>
        )}
      </Card>

      <Approval a={a} busy={busy} act={act} setA={setA} setMessage={setMessage} />

      {a.canRun && <Sessions a={a} busy={busy} act={act} setA={setA} setMessage={setMessage} />}
    </div>
  )
}

function List({ title, items }: { title: string; items: string[] }) {
  if (items.length === 0) return null
  return (
    <div>
      <span className="hands-on-label">{title}</span>
      <ul className="hands-on-list">
        {items.map((i) => (
          <li key={i}>{i}</li>
        ))}
      </ul>
    </div>
  )
}

function Brief({ a }: { a: HandsOn }) {
  return (
    <div className="stack" style={{ gap: 8 }}>
      <p style={{ margin: 0, whiteSpace: 'pre-wrap' }}>{a.brief}</p>
      <List title="Requirements" items={a.requirements} />
      <List title="Open questions for the candidate" items={a.openQuestions} />
      <List title="What they hand in" items={a.deliverables} />
      <details>
        <summary className="hands-on-label" style={{ cursor: 'pointer' }}>
          For the interviewer: rubric and how to run the session
        </summary>
        <List title="Score each 1–5" items={a.rubric} />
        <List title="Running the session" items={a.walkthrough} />
      </details>
      {a.draftedByAi && <span className="muted hands-on-small">Drafted by the AI from the job description; check it before using it.</span>}
    </div>
  )
}

function Editor({ a, busy, onSave, onCancel }: { a: HandsOn; busy: boolean; onSave: (input: Parameters<typeof saveHandsOn>[1]) => void; onCancel: () => void }) {
  const [f, setF] = useState({
    title: a.title,
    brief: a.brief,
    requirements: a.requirements.join('\n'),
    openQuestions: a.openQuestions.join('\n'),
    deliverables: a.deliverables.join('\n'),
    minutes: a.minutes,
    rubric: a.rubric.join('\n'),
    walkthrough: a.walkthrough.join('\n'),
  })
  const field = (key: keyof typeof f, label: string, rows = 4) => (
    <label className="stack" style={{ gap: 4 }}>
      <span className="hands-on-label">{label}</span>
      <textarea rows={rows} value={String(f[key])} onChange={(e) => setF({ ...f, [key]: e.target.value })} className="hands-on-textarea" />
    </label>
  )
  return (
    <div className="stack" style={{ gap: 8 }}>
      <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
        <label className="stack" style={{ gap: 4, flex: '1 1 300px' }}>
          <span className="hands-on-label">Title</span>
          <input value={f.title} onChange={(e) => setF({ ...f, title: e.target.value })} />
        </label>
        <label className="stack" style={{ gap: 4, width: 120 }}>
          <span className="hands-on-label">Minutes</span>
          <input type="number" min={30} max={480} value={f.minutes} onChange={(e) => setF({ ...f, minutes: Number(e.target.value) })} />
        </label>
      </div>
      {field('brief', 'The brief (what the candidate reads)', 5)}
      {field('requirements', 'Requirements (one per line)')}
      {field('openQuestions', 'Open questions (one per line)', 3)}
      {field('deliverables', 'What they hand in (one per line)')}
      {field('rubric', 'Rubric, scored 1–5 (one per line; only interviewers see it)')}
      {field('walkthrough', 'Running the session (one per line; only interviewers see it)')}
      <div className="row" style={{ gap: 8 }}>
        <Button disabled={busy || !f.title.trim() || !f.brief.trim()} onClick={() => onSave(f)}>
          Save
        </Button>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </div>
  )
}

type Act = <T>(fn: () => Promise<T>, after: (r: T) => void) => Promise<void>

function Approval({
  a,
  busy,
  act,
  setA,
  setMessage,
}: {
  a: HandsOn
  busy: boolean
  act: Act
  setA: (a: HandsOn) => void
  setMessage: (m: string) => void
}) {
  const [people, setPeople] = useState<HandsOnPerson[]>([])
  const [picked, setPicked] = useState<Set<string>>(new Set(a.asked.map((p) => p.email)))
  const [comment, setComment] = useState('')
  useEffect(() => {
    if (a.canEdit) handsOnInterviewers().then(setPeople).catch(() => setPeople([]))
  }, [a.canEdit])
  return (
    <Card className="stack" style={{ gap: 8 }}>
      <h3 className="hands-on-h3">Interviewers’ approval</h3>
      {a.asked.length > 0 ? (
        <ul className="hands-on-list">
          {a.asked.map((p) => {
            const r = a.reviews.find((x) => x.email.toLowerCase() === p.email.toLowerCase())
            return (
              <li key={p.email}>
                <strong>{p.name}</strong>:{' '}
                {r ? (r.decision === 'APPROVED' ? '✅ approved' : '✏️ asked for changes') : <span className="muted">not answered yet</span>}
                {r?.comment && <span> — “{r.comment}”</span>}
              </li>
            )
          })}
        </ul>
      ) : (
        <p className="muted" style={{ margin: 0 }}>Not sent to the interviewers yet.</p>
      )}
      {a.canEdit && people.length > 0 && (
        <div className="hands-on-actions">
          <span>Ask to approve:</span>
          {people.map((p) => (
            <label key={p.email}>
              <input
                type="checkbox"
                checked={picked.has(p.email)}
                onChange={() =>
                  setPicked((s) => {
                    const n = new Set(s)
                    if (n.has(p.email)) n.delete(p.email)
                    else n.add(p.email)
                    return n
                  })
                }
              />{' '}
              {p.name}
            </label>
          ))}
          <Button
            size="sm"
            disabled={busy || picked.size === 0}
            onClick={() =>
              void act(
                () => askInterviewers(a.id, [...picked]),
                (r) => {
                  setA(r.assignment)
                  setMessage(r.message)
                },
              )
            }
          >
            ✉️ Email them to approve ({picked.size})
          </Button>
        </div>
      )}
      {a.canReview && (
        <div className="hands-on-actions">
          <input
            aria-label="Your comment"
            placeholder="Comment (needed when asking for changes)"
            value={comment}
            onChange={(e) => setComment(e.target.value)}
            style={{ flex: '1 1 280px' }}
          />
          <Button
            size="sm"
            disabled={busy}
            onClick={() =>
              void act(
                () => reviewHandsOn(a.id, 'APPROVED', comment),
                (r) => {
                  setA(r.assignment)
                  setMessage(r.message)
                  setComment('')
                },
              )
            }
          >
            ✅ Approve
          </Button>
          <Button
            size="sm"
            variant="ghost"
            disabled={busy || !comment.trim()}
            onClick={() =>
              void act(
                () => reviewHandsOn(a.id, 'CHANGES', comment),
                (r) => {
                  setA(r.assignment)
                  setMessage(r.message)
                  setComment('')
                },
              )
            }
          >
            ✏️ Ask for changes
          </Button>
        </div>
      )}
    </Card>
  )
}

function Sessions({
  a,
  busy,
  act,
  setA,
  setMessage,
}: {
  a: HandsOn
  busy: boolean
  act: Act
  setA: (a: HandsOn) => void
  setMessage: (m: string) => void
}) {
  const [apps, setApps] = useState<ApplicationRow[]>([])
  const [app, setApp] = useState('')
  useEffect(() => {
    listApplications(a.jobId)
      .then((r) => setApps(r.filter((x) => x.stage !== 'REJECTED' && x.stage !== 'WITHDRAWN')))
      .catch(() => setApps([]))
  }, [a.jobId])
  const without = apps.filter((x) => !a.sessions.some((s) => s.applicationId === x.id))
  return (
    <Card className="stack" style={{ gap: 8 }}>
      <h3 className="hands-on-h3">Live sessions</h3>
      <p className="muted hands-on-small" style={{ margin: 0 }}>
        On the call (e.g. Google Meet), make the candidate’s private link and paste it in the chat. They share their screen, read the
        brief, and build it in their own editor with any AI tool; at the end they hand in their repo on the same page. Then score it here.
      </p>
      <div className="hands-on-actions">
        <select aria-label="Candidate" value={app} onChange={(e) => setApp(e.target.value)}>
          <option value="">Choose a candidate…</option>
          {without.map((x) => (
            <option key={x.id} value={x.id}>
              {x.name}
            </option>
          ))}
        </select>
        <Button
          size="sm"
          disabled={busy || !app}
          onClick={() =>
            void act(
              () => startHandsOn(a.id, app),
              (r) => {
                setA(r.assignment)
                setMessage(r.message)
                setApp('')
              },
            )
          }
        >
          🔗 Create their link
        </Button>
      </div>
      {a.sessions.map((s) => (
        <SessionRow key={s.token} s={s} rubric={a.rubric} busy={busy} act={act} setA={setA} setMessage={setMessage} />
      ))}
    </Card>
  )
}

function SessionRow({
  s,
  rubric,
  busy,
  act,
  setA,
  setMessage,
}: {
  s: HandsOnSession
  rubric: string[]
  busy: boolean
  act: Act
  setA: (a: HandsOn) => void
  setMessage: (m: string) => void
}) {
  const [open, setOpen] = useState(false)
  const [scores, setScores] = useState<Record<string, number>>(s.scores)
  const [notes, setNotes] = useState(s.interviewerNotes ?? '')
  const [verdict, setVerdict] = useState<string>(s.verdict ?? '')
  const [copied, setCopied] = useState(false)
  const avg = Object.values(s.scores)
  return (
    <div className="hands-on-session" aria-label={`Session for ${s.candidateName}`}>
      <div className="row" style={{ justifyContent: 'space-between', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
        <div>
          <strong>{s.candidateName}</strong>{' '}
          <span className="muted hands-on-small">
            {s.submittedAt ? `handed in ${when(s.submittedAt)}` : s.openedAt ? `opened ${when(s.openedAt)}` : 'link not opened yet'}
            {s.verdict && ` · ${VERDICT_LABEL[s.verdict]}`}
            {avg.length > 0 && ` · ${(avg.reduce((x, y) => x + y, 0) / avg.length).toFixed(1)}/5`}
          </span>
        </div>
        <div className="row" style={{ gap: 6 }}>
          <Button
            size="sm"
            variant="ghost"
            onClick={() => {
              void navigator.clipboard?.writeText(s.link).then(() => setCopied(true))
            }}
          >
            {copied ? 'Copied' : 'Copy link'}
          </Button>
          <Button size="sm" variant="ghost" onClick={() => setOpen(!open)}>
            {open ? 'Close' : s.scoredAt ? 'Scores' : 'Score'}
          </Button>
        </div>
      </div>
      {s.repoUrl && (
        <div className="hands-on-small">
          Repo:{' '}
          <a href={s.repoUrl} target="_blank" rel="noreferrer">
            {s.repoUrl}
          </a>
          {s.candidateNotes && <span className="muted"> · “{s.candidateNotes}”</span>}
        </div>
      )}
      {open && (
        <div className="stack" style={{ gap: 6, marginTop: 6 }}>
          {rubric.map((c) => (
            <label key={c} className="hands-on-score">
              <span>{c}</span>
              <select aria-label={`Score: ${c}`} value={scores[c] ?? ''} onChange={(e) => setScores({ ...scores, [c]: Number(e.target.value) })}>
                <option value="">–</option>
                {[1, 2, 3, 4, 5].map((n) => (
                  <option key={n} value={n}>
                    {n}
                  </option>
                ))}
              </select>
            </label>
          ))}
          <textarea
            aria-label="Your notes"
            placeholder="Notes: what stood out, how they used AI, what to check next"
            rows={3}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            className="hands-on-textarea"
          />
          <div className="hands-on-actions">
            <select aria-label="Verdict" value={verdict} onChange={(e) => setVerdict(e.target.value)}>
              <option value="">Verdict…</option>
              <option value="HIRE">✅ Hire</option>
              <option value="MAYBE">🤔 Maybe</option>
              <option value="NO_HIRE">❌ No hire</option>
            </select>
            <Button
              size="sm"
              disabled={busy}
              onClick={() =>
                void act(
                  () => scoreHandsOn(s.token, Object.fromEntries(Object.entries(scores).filter(([, v]) => v > 0)), notes, verdict || null),
                  (r) => {
                    setA(r.assignment)
                    setMessage(r.message)
                    setOpen(false)
                  },
                )
              }
            >
              Save scores
            </Button>
          </div>
        </div>
      )}
    </div>
  )
}
