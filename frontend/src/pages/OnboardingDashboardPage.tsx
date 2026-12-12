import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { formatDate, getDashboard, type HireProgress, type OnboardingDashboard } from '../api/onboarding'
import { Badge, Card, PageHeader } from '../components/ui'
import './Onboarding.css'

function Meter({ percent, label }: { percent: number; label: string }) {
  return (
    <div className="onb-progress" role="meter" aria-valuemin={0} aria-valuemax={100} aria-valuenow={percent} aria-label={label}>
      <div className="onb-progress-bar">
        <span style={{ width: `${percent}%` }} />
      </div>
      <span className="muted">{percent}%</span>
    </div>
  )
}

function Tile({ label, value, note, tone }: { label: string; value: string; note?: string; tone?: 'danger' }) {
  return (
    <Card className={`onb-tile${tone === 'danger' ? ' onb-tile-danger' : ''}`}>
      <div className="onb-tile-label">{label}</div>
      <div className="onb-tile-value">{value}</div>
      {note && <div className="muted onb-tile-note">{note}</div>}
    </Card>
  )
}

function joinsLabel(h: HireProgress): string {
  if (!h.joiningDate) return 'No joining date'
  if (h.daysToJoin === 0) return 'Joins today'
  if (h.daysToJoin < 0) return `Joined ${formatDate(h.joiningDate)}`
  return `Joins ${formatDate(h.joiningDate)} · in ${h.daysToJoin} day${h.daysToJoin === 1 ? '' : 's'}`
}

function HireList({ hires, empty, showReason }: { hires: HireProgress[]; empty: string; showReason?: boolean }) {
  if (hires.length === 0) {
    return <p className="muted">{empty}</p>
  }
  return (
    <ul className="onb-hire-list">
      {hires.map((h) => (
        <li key={h.packetId}>
          <div className="onb-hire-main">
            <Link to={`/onboarding/packets/${h.packetId}`} className="onb-task-title">
              {h.newHireName ?? 'New hire'}
            </Link>
            <div className="muted">
              {[h.jobTitle, h.clientName].filter(Boolean).join(' · ')}
              {h.jobTitle || h.clientName ? ' · ' : ''}
              {joinsLabel(h)}
            </div>
            {showReason && h.reason && <div className="onb-reason">{h.reason}</div>}
          </div>
          <div className="onb-hire-side">
            <Meter percent={h.percentComplete} label={`${h.newHireName ?? 'New hire'}: ${h.percentComplete}% complete`} />
            {h.behind && <Badge tone="danger">Behind</Badge>}
          </div>
        </li>
      ))}
    </ul>
  )
}

const days = (d: number | null) => (d == null ? '—' : `${d} day${d === 1 ? '' : 's'}`)

/**
 * ONB-15: how much onboarding is complete, and what is stuck. Every number opens the hires or tasks behind it
 * (UX rule 18: each part answers a question someone asks).
 */
export function OnboardingDashboardPage() {
  const [data, setData] = useState<OnboardingDashboard | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    getDashboard()
      .then(setData)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load the dashboard'))
  }, [])

  return (
    <div className="stack">
      <PageHeader title="Onboarding dashboard" description="How much onboarding is complete, who joins soon, and what is stuck." />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {!data && !error && <p className="muted">Loading…</p>}
      {data && (
        <>
          <div className="onb-tiles">
            <Tile
              label="Overall completion"
              value={`${data.overall.percentComplete}%`}
              note={`${data.overall.finishedTasks} of ${data.overall.tasks} tasks across ${data.overall.activePackets} active packet${data.overall.activePackets === 1 ? '' : 's'}`}
            />
            <Tile
              label="Overdue tasks"
              value={String(data.overall.overdueTasks)}
              tone={data.overall.overdueTasks > 0 ? 'danger' : undefined}
              note={`${data.overall.unassignedTasks} open task${data.overall.unassignedTasks === 1 ? '' : 's'} not assigned`}
            />
            <Tile
              label="Time to onboard"
              value={days(data.timeToOnboard.medianDays)}
              note={
                data.timeToOnboard.completedPackets > 0
                  ? `Median of ${data.timeToOnboard.completedPackets} in 90 days · fastest ${days(data.timeToOnboard.fastestDays)}`
                  : 'No packet completed in the last 90 days'
              }
            />
            <Tile label="Completed in 30 days" value={String(data.overall.completedLast30Days)} note="Packets with every task finished" />
          </div>

          <div className="onb-dash-grid">
            <Card className="stack">
              <h2>At risk</h2>
              <HireList hires={data.atRisk} empty="Nothing is stuck." showReason />
            </Card>
            <Card className="stack">
              <h2>Joining in the next 14 days</h2>
              <HireList hires={data.joiningSoon} empty="Nobody joins in the next 14 days." />
            </Card>
          </div>

          <div className="onb-dash-grid">
            <Card className="stack">
              <h2>Bottlenecks</h2>
              {data.byCategory.length === 0 ? (
                <p className="muted">No open tasks.</p>
              ) : (
                <div className="table-wrap">
                  <table className="table">
                    <thead>
                      <tr>
                        <th>Task type</th>
                        <th>Open</th>
                        <th>Overdue</th>
                        <th>Usually takes</th>
                      </tr>
                    </thead>
                    <tbody>
                      {data.byCategory.map((c) => (
                        <tr key={c.category}>
                          <td>{c.label}</td>
                          <td>{c.openTasks}</td>
                          <td>{c.overdueTasks > 0 ? <Badge tone="danger">{c.overdueTasks}</Badge> : 0}</td>
                          <td className="muted">{days(c.averageDaysToFinish)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </Card>
            <Card className="stack">
              <h2>Who has the most to do</h2>
              {data.byOwner.length === 0 ? (
                <p className="muted">No assigned open tasks.</p>
              ) : (
                <div className="table-wrap">
                  <table className="table">
                    <thead>
                      <tr>
                        <th>Person</th>
                        <th>Open</th>
                        <th>Overdue</th>
                      </tr>
                    </thead>
                    <tbody>
                      {data.byOwner.map((o) => (
                        <tr key={o.userId ?? 'new-hires'}>
                          <td>{o.name ?? o.email ?? 'Someone'}</td>
                          <td>{o.openTasks}</td>
                          <td>{o.overdueTasks > 0 ? <Badge tone="danger">{o.overdueTasks}</Badge> : 0}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </Card>
          </div>

          <Card className="stack">
            <h2>By client</h2>
            {data.byClient.length === 0 ? (
              <p className="muted">No active packets.</p>
            ) : (
              <div className="table-wrap">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Client</th>
                      <th>Active packets</th>
                      <th>Complete</th>
                      <th>Overdue</th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.byClient.map((c) => (
                      <tr key={c.clientName ?? 'internal'}>
                        <td>{c.clientName ?? 'Internal'}</td>
                        <td>{c.activePackets}</td>
                        <td>
                          <Meter percent={c.percentComplete} label={`${c.clientName ?? 'Internal'}: ${c.percentComplete}% complete`} />
                        </td>
                        <td>{c.overdueTasks > 0 ? <Badge tone="danger">{c.overdueTasks}</Badge> : 0}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Card>
        </>
      )}
    </div>
  )
}
