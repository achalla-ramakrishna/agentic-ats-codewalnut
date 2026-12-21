import { EvaluationSheetButton } from './EvaluationSheetButton'
import { useEffect, useMemo, useState } from 'react'
import { getJourney, getOpeningDashboard, type Journey, type OpeningDashboard as Data } from '../api/openingDashboard'
import { Dialog } from './Dialog'
import { Card } from './ui'
import './OpeningDashboard.css'

const when = (iso: string) =>
  new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit', timeZone: 'Asia/Kolkata' })

/**
 * PIPE-49: the opening's hiring at a glance: how far candidates got (funnel), who is waiting on whom, and every
 * candidate's current step; click a candidate for their full journey.
 */
export function OpeningDashboard({ jobId }: { jobId: string }) {
  const [data, setData] = useState<Data | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [filter, setFilter] = useState<'all' | 'active' | 'candidate' | 'team'>('active')
  const [journeyId, setJourneyId] = useState<string | null>(null)

  useEffect(() => {
    getOpeningDashboard(jobId)
      .then(setData)
      .catch((e: Error) => setError(e.message))
  }, [jobId])

  const rows = useMemo(() => {
    const all = data?.rows ?? []
    if (filter === 'all') return all
    if (filter === 'candidate') return all.filter((r) => r.waitingOn === 'Candidate')
    if (filter === 'team') return all.filter((r) => r.waitingOn !== 'Candidate' && r.waitingOn !== '—')
    return all.filter((r) => r.waitingOn !== '—')
  }, [data, filter])

  if (error)
    return (
      <p role="alert" className="alert alert-error">
        {error}
      </p>
    )
  if (!data) return <p className="muted">Loading…</p>
  const top = Math.max(1, data.funnel[0]?.count ?? 1)

  return (
    <div className="stack">
      <div className="od-kpis">
        <Kpi n={data.total} label={`in the opening${data.seats ? ` · ${data.seats} seat${data.seats === 1 ? '' : 's'}` : ''}`} />
        <Kpi n={data.active} label="still in the process" />
        <Kpi n={data.waitingOnCandidates} label="waiting on the candidate" />
        <Kpi n={data.waitingOnTeam} label="waiting on us" accent />
        <Kpi n={data.hired} label="joined" />
        <Kpi n={data.rejected} label="not progressing" />
      </div>
      {!data.autopilotOn && (
        <p className="muted" style={{ margin: 0 }}>
          The 🤖 Autopilot is off for this opening, so each step waits for someone to send it.
        </p>
      )}

      <Card>
        <h3 style={{ marginTop: 0 }}>How far candidates got</h3>
        <div className="od-funnel">
          {data.funnel.map((f, i) => {
            const prev = i === 0 ? f.count : data.funnel[i - 1].count
            return (
              <div key={f.key} className="od-funnel-row">
                <span className="od-funnel-label">{f.label}</span>
                <span className="od-bar">
                  <span style={{ width: `${(f.count / top) * 100}%` }} />
                </span>
                <strong>{f.count}</strong>
                <span className="muted od-pct">{i === 0 || prev === 0 ? '' : `${Math.round((f.count / prev) * 100)}% of previous`}</span>
              </div>
            )
          })}
        </div>
      </Card>

      <Card>
        <div className="row" style={{ justifyContent: 'space-between', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
          <h3 style={{ margin: 0 }}>Candidates</h3>
          <select value={filter} onChange={(e) => setFilter(e.target.value as typeof filter)} aria-label="Show">
            <option value="active">Still in the process ({data.rows.filter((r) => r.waitingOn !== '—').length})</option>
            <option value="team">Waiting on us ({data.waitingOnTeam})</option>
            <option value="candidate">Waiting on the candidate ({data.waitingOnCandidates})</option>
            <option value="all">Everyone ({data.rows.length})</option>
          </select>
        </div>
        <div className="od-table-wrap">
          <table className="od-table">
            <thead>
              <tr>
                <th>Candidate</th>
                <th>Résumé</th>
                <th>Coffee Chat</th>
                <th>AI interview</th>
                <th>Reviewer</th>
                <th>Coding</th>
                <th>Interview</th>
                <th>Now</th>
                <th>Waiting on</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.applicationId} onClick={() => setJourneyId(r.applicationId)} className="od-click">
                  <td>
                    <button type="button" className="link-button" onClick={() => setJourneyId(r.applicationId)}>
                      {r.name}
                    </button>
                    <div className="muted od-small">{r.stage}</div>
                  </td>
                  <td>{r.fit == null ? '–' : `${r.fit}%`}</td>
                  <td>{cell(r.chat, r.chatScore)}</td>
                  <td>{cell(r.ai, r.aiScore)}</td>
                  <td>{r.verdict ?? '–'}</td>
                  <td>{r.coding ?? '–'}</td>
                  <td>{r.interview ?? '–'}</td>
                  <td>{r.step}</td>
                  <td>
                    <span className={`od-wait${r.waitingOn === 'Candidate' ? '' : r.waitingOn === '—' ? ' done' : ' us'}`}>{r.waitingOn}</span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {rows.length === 0 && <p className="muted">Nobody here.</p>}
        </div>
      </Card>

      {journeyId && (
        <Dialog title="Candidate journey" onClose={() => setJourneyId(null)} wide>
          <JourneyView applicationId={journeyId} />
        </Dialog>
      )}
    </div>
  )
}

function cell(status: string | null, score: number | null) {
  if (!status) return '–'
  return score == null ? status : `${status} · ${score}`
}

function Kpi({ n, label, accent }: { n: number; label: string; accent?: boolean }) {
  return (
    <div className={`od-kpi${accent ? ' accent' : ''}`}>
      <strong>{n}</strong>
      <span>{label}</span>
    </div>
  )
}

/** PIPE-49: one candidate's journey: every step with dates, scores and verdicts. */
export function JourneyView({ applicationId }: { applicationId: string }) {
  const [j, setJ] = useState<Journey | null>(null)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => {
    getJourney(applicationId)
      .then(setJ)
      .catch((e: Error) => setError(e.message))
  }, [applicationId])
  if (error)
    return (
      <p role="alert" className="alert alert-error">
        {error}
      </p>
    )
  if (!j) return <p className="muted">Loading…</p>
  return (
    <div className="stack">
      <div>
        <strong style={{ fontSize: 18 }}>{j.name}</strong> <span className="muted">· {j.jobTitle}</span>
        {j.email && <div className="muted od-small">{j.email}</div>}
      </div>
      <div className="od-now">
        <span>
          <strong>Now:</strong> {j.step}
        </span>
        <span>
          <strong>Waiting on:</strong> {j.waitingOn}
        </span>
        <span>
          <strong>Stage:</strong> {j.stage}
        </span>
      </div>
      <EvaluationSheetButton applicationId={applicationId} />
      <ol className="od-timeline">
        {j.events.map((e, i) => (
          <li key={i}>
            <span className="od-icon">{e.icon}</span>
            <div>
              <div>
                <strong>{e.title}</strong> <span className="muted od-small">{when(e.at)}</span>
              </div>
              {e.detail && <div className="muted od-small">{e.detail}</div>}
            </div>
          </li>
        ))}
      </ol>
    </div>
  )
}
