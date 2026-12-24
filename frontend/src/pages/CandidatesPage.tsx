import { useEffect, useState } from 'react'
import { Link, Navigate, useSearchParams } from 'react-router-dom'
import { listCandidates, type CandidateList } from '../api/openingDashboard'
import { Button, Card, PageHeader } from '../components/ui'
import { useStages } from '../components/useStages'
import '../components/tracker.css'

/** PIPE-55: everyone across the openings, with where they are and who has to act. The search stays in the address, so Back returns to it. */
export function CandidatesPage() {
  const stages = useStages()
  const [params, setParams] = useSearchParams()
  const q = params.get('q') ?? ''
  const stage = params.get('stage') ?? ''
  const page = Number(params.get('page') ?? 0) || 0
  const [typed, setTyped] = useState(q)
  const [list, setList] = useState<CandidateList | null>(null)
  const [error, setError] = useState<string | null>(null)

  function change(next: { q?: string; stage?: string; page?: number }) {
    const all = { q, stage, page: 0, ...next }
    setParams(
      { ...(all.q ? { q: all.q } : {}), ...(all.stage ? { stage: all.stage } : {}), ...(all.page ? { page: String(all.page) } : {}) },
      { replace: true },
    )
  }

  // Search a moment after typing stops.
  useEffect(() => {
    if (typed.trim() === q) return
    const timer = setTimeout(() => change({ q: typed.trim() }), 250)
    return () => clearTimeout(timer)
  })

  useEffect(() => {
    let current = true
    setError(null)
    listCandidates(q, stage, page)
      .then((l) => current && setList(l))
      .catch((e: unknown) => current && setError(e instanceof Error ? e.message : 'Could not load the candidates'))
    return () => {
      current = false
    }
  }, [q, stage, page])

  const old = params.get('candidate') // links from before the candidate page
  if (old) return <Navigate to={`/candidates/${old}`} replace />

  return (
    <div className="stack">
      <PageHeader title="Candidates" description="Everyone across all openings, latest first." />
      <div className="row">
        <input
          className="input"
          aria-label="Search"
          placeholder="Search name, email or phone"
          value={typed}
          onChange={(e) => setTyped(e.target.value)}
          style={{ minWidth: 280 }}
        />
        <select className="select" aria-label="Stage filter" value={stage} onChange={(e) => change({ stage: e.target.value })}>
          <option value="">All stages</option>
          {stages.map((s) => (
            <option key={s.key} value={s.key}>
              {s.label}
            </option>
          ))}
        </select>
      </div>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <Card>
        {!list && !error && <p className="muted">Loading…</p>}
        {list?.rows.length === 0 && (
          <p className="muted" style={{ margin: 0 }}>
            No candidates found.
          </p>
        )}
        {list && list.rows.length > 0 && (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Opening</th>
                  <th>Where they are</th>
                  <th>Waiting on</th>
                  <th>Latest</th>
                </tr>
              </thead>
              <tbody>
                {list.rows.map((r) => (
                  <tr key={r.applicationId}>
                    <td>
                      <Link to={`/candidates/${r.applicationId}`}>{r.name}</Link>
                      <div className="muted" style={{ fontSize: 13 }}>
                        {[r.email, r.phone].filter(Boolean).join(' · ')}
                      </div>
                    </td>
                    <td>
                      <Link to={`/jobs/${r.jobId}`}>{r.jobTitle}</Link>
                      {r.clientName && <div className="muted" style={{ fontSize: 13 }}>{r.clientName}</div>}
                    </td>
                    <td>
                      {r.step}
                      {r.step !== r.stage && <div className="muted" style={{ fontSize: 13 }}>{r.stage}</div>}
                    </td>
                    <td>{r.waitingOn}</td>
                    <td className="muted">{r.lastActivity ? new Date(r.lastActivity).toLocaleDateString('en-IN', { day: 'numeric', month: 'short' }) : ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {list && list.pages > 1 && (
          <nav className="row" aria-label="Pages" style={{ justifyContent: 'space-between', marginTop: 10 }}>
            <span className="muted">
              {list.total} candidates · page {list.page + 1} of {list.pages}
            </span>
            <span className="row">
              <Button size="sm" variant="secondary" disabled={list.page === 0} onClick={() => change({ page: list.page - 1 })}>
                ‹ Previous
              </Button>
              <Button size="sm" variant="secondary" disabled={list.page >= list.pages - 1} onClick={() => change({ page: list.page + 1 })}>
                Next ›
              </Button>
            </span>
          </nav>
        )}
      </Card>
    </div>
  )
}
