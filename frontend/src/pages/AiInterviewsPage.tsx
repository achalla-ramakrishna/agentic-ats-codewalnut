import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { AREA_SHORT, FORMAT_LABEL, allInterviews, sendTechInterviews, type OverviewRow } from '../api/aiInterviews'
import { moveStage } from '../api/tracker'
import { useCan } from '../auth/AuthContext'
import { VideoSpace } from '../components/VideoSpace'
import { DECISION_LABEL, type Decision } from '../api/aiReviews'
import { SendCoffeeChat } from '../components/SendCoffeeChat'
import { ReviewLists } from '../components/ReviewLists'
import { assignReviews, listReviewers, type Reviewer } from '../api/aiReviews'
import { Verdicts } from '../components/Verdicts'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import './AiInterviewsPage.css'

type Kind = '' | 'RECORDED' | 'CALL' | 'TECH_CALL'
type Period = 0 | 7 | 30
type Show = 'taken' | 'waiting' | 'all'

const AREAS = ['TECHNICAL', 'ARCHITECTURE', 'COMMUNICATION', 'EXPERIENCE', 'READINESS']
const AREA_NAME: Record<string, string> = {
  TECHNICAL: 'Subject knowledge',
  ARCHITECTURE: 'Design',
  COMMUNICATION: 'Communication & articulation',
  EXPERIENCE: 'Experience',
  READINESS: 'Readiness',
}
const BANDS: { label: string; from: number; to: number }[] = [
  { label: '80–100', from: 80, to: 100 },
  { label: '60–79', from: 60, to: 79 },
  { label: '40–59', from: 40, to: 59 },
  { label: '0–39', from: 0, to: 39 },
]
const DECISIONS: Decision[] = ['SELECT', 'HOLD', 'REJECT']
/** Stages at or after Shortlisted, other than leaving: already put forward for the live (Google Meet) interview. */
const FORWARD = ['SHORTLISTED', 'SUBMITTED_TO_CLIENT', 'CLIENT_INTERVIEW', 'SELECTED', 'OFFER_SENT', 'OFFER_ACCEPTED', 'JOINED']

const when = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString(undefined, { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' }) : '–'
const pct = (n: number, of: number) => (of === 0 ? '–' : `${Math.round((n * 100) / of)}%`)
const avg = (xs: number[]) => (xs.length === 0 ? null : Math.round(xs.reduce((a, b) => a + b, 0) / xs.length))

/** Each candidate's verdict in one word: the most common decision of the people who reviewed them. */
function teamDecision(r: OverviewRow): Decision | null {
  const v = r.candidate.verdicts
  if (v.length === 0) return null
  const count = (d: Decision) => v.filter((x) => x.decision === d).length
  return [...DECISIONS].sort((a, b) => count(b) - count(a))[0]
}

function Bars({ title, rows, max, unit = '' }: { title: string; rows: { label: string; value: number; note?: string }[]; max: number; unit?: string }) {
  return (
    <figure className="aii-bars" aria-label={title}>
      <figcaption>{title}</figcaption>
      {rows.map((r) => (
        <div key={r.label} className="aii-bar-row" title={`${r.label}: ${r.value}${unit}${r.note ? ` (${r.note})` : ''}`}>
          <span className="aii-bar-label">{r.label}</span>
          <span className="aii-bar-track">
            <span className="aii-bar-fill" style={{ width: `${max === 0 ? 0 : Math.max(r.value > 0 ? 2 : 0, (r.value * 100) / max)}%` }} />
          </span>
          <span className="aii-bar-value">
            {r.value}
            {unit}
            {r.note && <span className="muted"> · {r.note}</span>}
          </span>
        </div>
      ))}
    </figure>
  )
}

/**
 * Every opening's AI interviews and AI calls in one place (AINT-31): who has taken one, their AI score and summary,
 * the reviewers' verdicts, and analytics. Each row opens the review page with the recordings, transcripts and the
 * AI's full review.
 */
export function AiInterviewsPage() {
  const [rows, setRows] = useState<OverviewRow[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [job, setJob] = useState('')
  const [kind, setKind] = useState<Kind>('')
  const [period, setPeriod] = useState<Period>(0)
  const [show, setShow] = useState<Show>('taken')
  const [search, setSearch] = useState('')
  const canSend = useCan('MANAGE_JOBS')
  const [picked, setPicked] = useState<Set<string>>(new Set())
  const [minScore, setMinScore] = useState(70)
  const [days, setDays] = useState(3)
  const [email, setEmail] = useState(true)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [chat, setChat] = useState(false)
  const [reviewers, setReviewers] = useState<Reviewer[]>([])
  const [assignTo, setAssignTo] = useState('')
  const [listsKey, setListsKey] = useState(0)
  useEffect(() => {
    if (!canSend) return
    listReviewers()
      .then((r) => {
        setReviewers(r)
        setAssignTo((a) => a || r[0]?.email || '')
      })
      .catch(() => setReviewers([]))
  }, [canSend, listsKey])
  const reviewerName = (email: string | null | undefined) =>
    email ? (reviewers.find((r) => r.email.toLowerCase() === email.toLowerCase())?.name ?? email) : null

  const load = () =>
    allInterviews()
      .then((r) => setRows(r.interviews))
      .catch((e: Error) => setError(e.message))
  useEffect(() => {
    void load()
  }, [])

  const jobs = useMemo(() => {
    const m = new Map<string, string>()
    rows?.forEach((r) => m.set(r.jobId, r.jobTitle))
    return [...m.entries()].sort((a, b) => a[1].localeCompare(b[1]))
  }, [rows])

  const since = period === 0 ? 0 : Date.now() - period * 24 * 3600 * 1000
  const scoped = (rows ?? []).filter(
    (r) => (!job || r.jobId === job) && (!kind || r.format === kind) && (since === 0 || new Date(r.candidate.sentAt).getTime() >= since),
  )
  const taken = scoped.filter((r) => r.candidate.status === 'SUBMITTED')
  const inProgress = scoped.filter((r) => r.candidate.status === 'STARTED').length
  const scores = taken.map((r) => r.candidate.aiScore).filter((s): s is number => s != null)
  const decided = taken.map(teamDecision)
  const read = taken.filter((r) => r.candidate.soundsRead > 0).length

  // The funnel (AINT-33): Coffee Chat → AI Tech Interview → shortlisted for the Google Meet interview.
  const inJob = (rows ?? []).filter((r) => !job || r.jobId === job)
  const chatTaken = new Set(inJob.filter((r) => r.format === 'CALL' && r.candidate.status === 'SUBMITTED').map((r) => r.candidate.applicationId))
  const techRows = inJob.filter((r) => r.format === 'TECH_CALL')
  const techSent = new Set(techRows.map((r) => r.candidate.applicationId))
  const techTaken = techRows.filter((r) => r.candidate.status === 'SUBMITTED')
  const forward = new Set(techTaken.filter((r) => FORWARD.includes(r.candidate.stage)).map((r) => r.candidate.applicationId))

  const pickedRows = (rows ?? []).filter((r) => picked.has(r.candidate.applicationId))
  const pickedApps = [...new Set(pickedRows.map((r) => r.candidate.applicationId))]
  const toggle = (id: string) =>
    setPicked((s) => {
      const n = new Set(s)
      if (n.has(id)) n.delete(id)
      else n.add(id)
      return n
    })

  async function sendTech() {
    if (!window.confirm(`Send the 🧠 AI Tech Interview to ${pickedApps.length} candidate(s), due in ${days} days?`)) return
    setBusy(true)
    setNotice(null)
    try {
      const r = await sendTechInterviews(pickedApps, days, email)
      setNotice(
        `Sent the AI Tech Interview to ${r.sent.length}.` + (r.skipped.length ? ` Not sent to ${r.skipped.length}: ${r.skipped.join('; ')}` : ''),
      )
      setPicked(new Set())
      await load()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send')
    } finally {
      setBusy(false)
    }
  }

  async function assignTicked() {
    const ids = pickedRows.filter((r) => r.candidate.status === 'SUBMITTED').map((r) => r.candidate.inviteId)
    if (ids.length === 0) {
      setNotice('Tick candidates who have taken an AI interview to put them on a review list.')
      return
    }
    setBusy(true)
    setNotice(null)
    try {
      const r = await assignReviews({ reviewerEmail: assignTo, inviteIds: ids, email: true })
      setNotice(`Put ${r.assigned} on ${reviewerName(assignTo)}’s list.${r.emailResult ? ` ${r.emailResult}` : ''}`)
      setPicked(new Set())
      setListsKey((k) => k + 1)
      await load()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not assign')
    } finally {
      setBusy(false)
    }
  }

  async function shortlist() {
    if (!window.confirm(`Move ${pickedApps.length} candidate(s) to Shortlisted, for the Google Meet interview?`)) return
    setBusy(true)
    setNotice(null)
    let moved = 0
    const failed: string[] = []
    for (const id of pickedApps) {
      try {
        await moveStage(id, 'SHORTLISTED', 'Shortlisted for the Google Meet interview after the AI Coffee Chat and AI Tech Interview.')
        moved++
      } catch (e) {
        failed.push(`${pickedRows.find((r) => r.candidate.applicationId === id)?.candidate.candidateName}: ${e instanceof Error ? e.message : 'failed'}`)
      }
    }
    setNotice(`Shortlisted ${moved} for the Google Meet interview.` + (failed.length ? ` Not moved: ${failed.join('; ')}` : ''))
    setPicked(new Set())
    setBusy(false)
    await load()
  }

  const byJob = jobs
    .map(([id, title]) => {
      const mine = scoped.filter((r) => r.jobId === id)
      const done = mine.filter((r) => r.candidate.status === 'SUBMITTED')
      return {
        id,
        title,
        sent: mine.length,
        taken: done.length,
        score: avg(done.map((r) => r.candidate.aiScore).filter((s): s is number => s != null)),
        selected: done.filter((r) => teamDecision(r) === 'SELECT').length,
      }
    })
    .filter((j) => j.sent > 0)

  const list = scoped
    .filter((r) =>
      show === 'taken' ? r.candidate.status === 'SUBMITTED' : show === 'waiting' ? r.candidate.status !== 'SUBMITTED' : true,
    )
    .filter((r) => r.candidate.candidateName.toLowerCase().includes(search.trim().toLowerCase()))
    .sort((a, b) =>
      show === 'taken' ? (b.candidate.aiScore ?? -1) - (a.candidate.aiScore ?? -1) : 0,
    )

  return (
    <>
      <PageHeader
        title="AI interviews"
        description="Everyone who has taken an AI interview or AI Coffee Chat, across all openings: scores, the AI’s feedback, reviewers’ verdicts and analytics. Open one to hear the answers and read the transcripts."
      />
      <VideoSpace canEdit={canSend} asCard />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {rows == null && !error && <p className="muted">Loading…</p>}
      {rows != null && (
        <div className="stack" style={{ gap: 16 }}>
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <select aria-label="Opening" value={job} onChange={(e) => setJob(e.target.value)}>
              <option value="">All openings</option>
              {jobs.map(([id, title]) => (
                <option key={id} value={id}>
                  {title}
                </option>
              ))}
            </select>
            <select aria-label="Type" value={kind} onChange={(e) => setKind(e.target.value as Kind)}>
              <option value="">All kinds</option>
              <option value="RECORDED">AI interviews only</option>
              <option value="CALL">☕ AI Coffee Chats only</option>
              <option value="TECH_CALL">🧠 AI Tech Interviews only</option>
            </select>
            <select aria-label="Sent" value={period} onChange={(e) => setPeriod(Number(e.target.value) as Period)}>
              <option value={0}>All time</option>
              <option value={7}>Sent in the last 7 days</option>
              <option value={30}>Sent in the last 30 days</option>
            </select>
            {canSend && !chat && (
              <Button size="sm" onClick={() => setChat(true)}>
                ☕ Send Coffee Chat
              </Button>
            )}
          </div>
          {chat && <SendCoffeeChat initialJob={job} onSent={() => void load()} onClose={() => setChat(false)} />}
          {canSend && (
            <ReviewLists version={listsKey} jobs={jobs} jobId={job} onChanged={() => void load()} />
          )}

          <section className="aii-tiles" aria-label="Summary">
            <div className="aii-tile">
              <span className="aii-tile-value">{scoped.length}</span>
              <span className="aii-tile-label">Sent</span>
            </div>
            <div className="aii-tile">
              <span className="aii-tile-value">{taken.length}</span>
              <span className="aii-tile-label">Taken · {pct(taken.length, scoped.length)} of sent</span>
            </div>
            <div className="aii-tile">
              <span className="aii-tile-value">{inProgress}</span>
              <span className="aii-tile-label">In progress now</span>
            </div>
            <div className="aii-tile">
              <span className="aii-tile-value">{avg(scores) ?? '–'}</span>
              <span className="aii-tile-label">Average AI score</span>
            </div>
            <div className="aii-tile">
              <span className="aii-tile-value">{decided.filter((d) => d === 'SELECT').length}</span>
              <span className="aii-tile-label">Selected for next round</span>
            </div>
            <div className="aii-tile">
              <span className="aii-tile-value">{taken.length - decided.filter((d) => d != null).length}</span>
              <span className="aii-tile-label">Waiting for a reviewer</span>
            </div>
            <div className="aii-tile">
              <span className="aii-tile-value">{read}</span>
              <span className="aii-tile-label">May have read answers out</span>
            </div>
          </section>

          {chatTaken.size + techSent.size > 0 && (
            <section className="aii-funnel" aria-label="Funnel">
              <div className="aii-step">
                <span className="aii-tile-value">{chatTaken.size}</span>
                <span className="aii-tile-label">☕ Took the Coffee Chat</span>
              </div>
              <span className="aii-arrow" aria-hidden="true">→</span>
              <div className="aii-step">
                <span className="aii-tile-value">{techSent.size}</span>
                <span className="aii-tile-label">🧠 Sent the Tech Interview</span>
              </div>
              <span className="aii-arrow" aria-hidden="true">→</span>
              <div className="aii-step">
                <span className="aii-tile-value">{techTaken.length}</span>
                <span className="aii-tile-label">🧠 Took the Tech Interview</span>
              </div>
              <span className="aii-arrow" aria-hidden="true">→</span>
              <div className="aii-step">
                <span className="aii-tile-value">{forward.size}</span>
                <span className="aii-tile-label">✅ Shortlisted for Google Meet</span>
              </div>
            </section>
          )}

          {taken.length > 0 && (
            <Card className="aii-charts">
              <Bars
                title="AI score"
                max={Math.max(...BANDS.map((b) => scores.filter((s) => s >= b.from && s <= b.to).length))}
                rows={BANDS.map((b) => {
                  const n = scores.filter((s) => s >= b.from && s <= b.to).length
                  return { label: b.label, value: n, note: pct(n, scores.length) }
                })}
              />
              <Bars
                title="Reviewers’ verdict"
                max={taken.length}
                rows={[
                  ...DECISIONS.map((d) => ({ label: DECISION_LABEL[d], value: decided.filter((x) => x === d).length })),
                  { label: 'Not reviewed yet', value: decided.filter((x) => x == null).length },
                ]}
              />
              <Bars
                title="Average rating by area (out of 5)"
                max={5}
                rows={AREAS.map((a) => {
                  const rs = taken.map((r) => r.candidate.areas[a] ?? 0).filter((x) => x > 0)
                  const mean = rs.length === 0 ? 0 : Math.round((rs.reduce((x, y) => x + y, 0) / rs.length) * 10) / 10
                  return { label: AREA_NAME[a], value: mean }
                })}
              />
            </Card>
          )}

          {byJob.length > 1 && (
            <Card>
              <h2 className="aii-h2">By opening</h2>
              <div className="aii-table-wrap">
                <table className="aii-table">
                  <thead>
                    <tr>
                      <th>Opening</th>
                      <th>Sent</th>
                      <th>Taken</th>
                      <th>Average AI score</th>
                      <th>Selected</th>
                    </tr>
                  </thead>
                  <tbody>
                    {byJob.map((j) => (
                      <tr key={j.id}>
                        <td>
                          <Link to={`/jobs/${j.id}?tab=interview`}>{j.title}</Link>
                        </td>
                        <td>{j.sent}</td>
                        <td>
                          {j.taken} <span className="muted">({pct(j.taken, j.sent)})</span>
                        </td>
                        <td>{j.score ?? '–'}</td>
                        <td>{j.selected}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </Card>
          )}

          <Card className="stack" style={{ gap: 10 }}>
            <div className="row" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
              <h2 className="aii-h2" style={{ margin: 0 }}>
                Candidates
              </h2>
              <select aria-label="Show" value={show} onChange={(e) => setShow(e.target.value as Show)}>
                <option value="taken">Taken ({taken.length})</option>
                <option value="waiting">Not taken yet ({scoped.length - taken.length})</option>
                <option value="all">Everyone ({scoped.length})</option>
              </select>
              <input type="search" placeholder="Search by name" aria-label="Search by name" value={search} onChange={(e) => setSearch(e.target.value)} />
            </div>
            {canSend && (
              <div className="aii-actions" role="group" aria-label="Next step">
                <span>
                  Tick everyone scoring{' '}
                  <input
                    type="number"
                    min={0}
                    max={100}
                    aria-label="Lowest score"
                    value={minScore}
                    onChange={(e) => setMinScore(Number(e.target.value))}
                    style={{ width: 60 }}
                  />
                  +{' '}
                  <Button
                    size="sm"
                    variant="ghost"
                    onClick={() =>
                      setPicked(
                        new Set(
                          list
                            .filter((r) => r.candidate.status === 'SUBMITTED' && (r.candidate.aiScore ?? -1) >= minScore)
                            .map((r) => r.candidate.applicationId),
                        ),
                      )
                    }
                  >
                    Tick
                  </Button>
                </span>
                {picked.size > 0 && (
                  <>
                    <strong>{pickedApps.length} ticked</strong>
                    <label>
                      Due in{' '}
                      <input type="number" min={1} max={14} aria-label="Days to finish" value={days} onChange={(e) => setDays(Number(e.target.value))} style={{ width: 52 }} />{' '}
                      days
                    </label>
                    <label>
                      <input type="checkbox" checked={email} onChange={(e) => setEmail(e.target.checked)} /> Email them the link
                    </label>
                    <Button size="sm" disabled={busy} onClick={() => void sendTech()}>
                      🧠 Send AI Tech Interview ({pickedApps.length})
                    </Button>
                    <Button size="sm" variant="ghost" disabled={busy} onClick={() => void shortlist()}>
                      ✅ Shortlist for Google Meet ({pickedApps.length})
                    </Button>
                    {reviewers.length > 0 && (
                      <span className="row" style={{ gap: 4 }}>
                        <select aria-label="Assign to reviewer" value={assignTo} onChange={(e) => setAssignTo(e.target.value)}>
                          {reviewers.map((r) => (
                            <option key={r.email} value={r.email}>
                              {r.name}
                            </option>
                          ))}
                        </select>
                        <Button size="sm" variant="ghost" disabled={busy} onClick={() => void assignTicked()}>
                          👤 Assign ticked ({pickedApps.length})
                        </Button>
                      </span>
                    )}
                    <Button size="sm" variant="ghost" onClick={() => setPicked(new Set())}>
                      Clear
                    </Button>
                  </>
                )}
              </div>
            )}
            {notice && (
              <div role="status" className="alert">
                {notice}
              </div>
            )}
            {list.length === 0 ? (
              <p className="muted">{scoped.length === 0 ? 'No AI interviews or Coffee Chats sent yet.' : 'No one matches.'}</p>
            ) : (
              <div className="aii-table-wrap">
                <table className="aii-table">
                  <thead>
                    <tr>
                      {canSend && <th aria-label="Tick" />}
                      <th>Candidate</th>
                      <th>Opening</th>
                      <th>Score</th>
                      <th>AI feedback</th>
                      <th>Reviewers</th>
                      <th>Taken</th>
                    </tr>
                  </thead>
                  <tbody>
                    {list.map((r) => {
                      const c = r.candidate
                      const done = c.status === 'SUBMITTED'
                      return (
                        <tr key={c.inviteId}>
                          {canSend && (
                            <td>
                              <input
                                type="checkbox"
                                aria-label={`Tick ${c.candidateName}`}
                                checked={picked.has(c.applicationId)}
                                onChange={() => toggle(c.applicationId)}
                              />
                            </td>
                          )}
                          <td>
                            {done ? <Link to={`/ai-reviews/${c.inviteId}`}>{c.candidateName}</Link> : c.candidateName}
                            <div className="muted aii-small">
                              {FORMAT_LABEL[r.format]}
                              {c.soundsRead > 0 && <> · ⚠️ may have read {c.soundsRead} out</>}
                            </div>
                          </td>
                          <td>{r.jobTitle}</td>
                          <td>
                            {done ? (
                              c.aiScore != null ? (
                                <strong>{c.aiScore}</strong>
                              ) : (
                                <span className="muted">{c.evaluation === 'FAILED' ? 'Review failed' : 'Reviewing…'}</span>
                              )
                            ) : (
                              <Badge>{c.status === 'STARTED' ? 'In progress' : c.status === 'EXPIRED' ? 'Expired' : 'Not started'}</Badge>
                            )}
                            {done && c.aiScore != null && (
                              <div className="muted aii-small">
                                {AREAS.filter((a) => (c.areas[a] ?? 0) > 0)
                                  .map((a) => `${AREA_SHORT[a]} ${c.areas[a]}`)
                                  .join(' · ')}
                              </div>
                            )}
                          </td>
                          <td className="aii-summary">
                            {c.summary ?? <span className="muted">–</span>}
                            {(c.noticePeriod || c.expectedSalary) && (
                              <div className="muted aii-small">
                                {[c.noticePeriod && `Notice: ${c.noticePeriod}`, c.expectedSalary && `Expects: ${c.expectedSalary}`]
                                  .filter(Boolean)
                                  .join(' · ')}
                              </div>
                            )}
                          </td>
                          <td>
                            {c.verdicts.length > 0 ? <Verdicts verdicts={c.verdicts} /> : <span className="muted">–</span>}
                            {c.assignedReviewer && <div className="muted aii-small">👤 {reviewerName(c.assignedReviewer)}’s list</div>}
                          </td>
                          <td className="aii-nowrap">
                            {when(c.submittedAt)}
                            {done && (
                              <div>
                                <Link to={`/ai-reviews/${c.inviteId}`} className="aii-small">
                                  ▶ Answers & review
                                </Link>
                              </div>
                            )}
                          </td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </Card>
        </div>
      )}
    </>
  )
}
