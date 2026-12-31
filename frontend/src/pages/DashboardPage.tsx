import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { getDashboard, getHome, type Dashboard, type HomeGroup, type ProgressPerson } from '../api/tracker'
import { useMe } from '../auth/AuthContext'
import { DayProgress } from '../components/DayProgress'
import { HiringSyncLine, useSyncVersion } from '../components/HiringSync'
import { ScoutBox } from '../components/ScoutBox'
import { StageBar } from '../components/StageBar'
import { StartOfDay } from '../components/StartOfDay'
import { Card, PageHeader } from '../components/ui'
import { useWhatsNew } from '../components/useWhatsNew'
import '../components/tracker.css'

/**
 * PIPE-56: Home: what needs this person today, then the open openings for those who hire. The hiring team's day starts with
 * Scout (ASK-11), today's interviews, the progress of the day (PIPE-65) and who to contact first (PIPE-59).
 */
export function DashboardPage() {
  const me = useMe()
  const hires = me.capabilities.includes('VIEW_JOBS')
  const startsSteps = me.capabilities.includes('MANAGE_JOBS')
  const [groups, setGroups] = useState<HomeGroup[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [data, setData] = useState<Dashboard | null>(null)
  const { unseen, markAllSeen } = useWhatsNew()
  const synced = useSyncVersion()
  const [saved, setSaved] = useState(0)
  const [done, setDone] = useState(0)
  const [needs, setNeeds] = useState<ProgressPerson[] | null>(null)

  useEffect(() => {
    getHome()
      .then((h) => setGroups(h.groups))
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load what needs you'))
    if (hires) getDashboard().then(setData).catch(() => undefined)
  }, [hires, synced, saved, done])

  return (
    <div className="stack">
      <PageHeader title={`Welcome${me.name ? `, ${me.name.split(' ')[0]}` : ''}`} description="What needs you today." />
      <HiringSyncLine />
      {unseen.length > 0 && (
        <div className="alert alert-info row" role="status" style={{ justifyContent: 'space-between' }}>
          <span>
            <strong>New: {unseen[0].title}.</strong> {unseen[0].summary}
            {unseen.length > 1 ? ` (+${unseen.length - 1} more)` : ''}
          </span>
          <span className="row" style={{ gap: 8 }}>
            <Link to="/whats-new">See what&apos;s new</Link>
            <button type="button" className="btn btn-ghost btn-sm" onClick={markAllSeen}>
              Dismiss
            </button>
          </span>
        </div>
      )}
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {startsSteps && <ScoutBox name={me.name} needs={needs} onDone={() => setDone((n) => n + 1)} />}
      {!groups && !error && <p className="muted">Loading…</p>}
      {groups?.length === 0 && !startsSteps && (
        <Card>
          <p style={{ margin: 0 }}>Nothing is waiting for you.</p>
        </Card>
      )}
      {groups?.filter((g) => g.kind === 'INTERVIEWS').map(group)}
      {startsSteps && <DayProgress onSaved={() => setSaved((n) => n + 1)} onNeeds={setNeeds} version={done} />}
      {startsSteps && <StartOfDay openings={data?.openJobs.filter((j) => j.status === 'OPEN') ?? []} version={saved + done} />}
      {groups?.filter((g) => g.kind !== 'INTERVIEWS').map(group)}
      {data && (
        <Card>
          <h2 className="list-title">Open openings</h2>
          {data.openJobs.length === 0 && (
            <p style={{ margin: 0 }}>
              No open roles yet. {me.capabilities.includes('MANAGE_JOBS') && <Link to="/jobs">Create the first opening</Link>}
            </p>
          )}
          <ul className="list-rows" aria-label="Open openings">
            {data.openJobs.map((job) => (
              <li key={job.id} className="list-row">
                <div>
                  <Link className="list-name" to={`/jobs/${job.id}`}>
                    {job.title}
                  </Link>
                  <div className="muted">
                    {[
                      job.client?.name,
                      `${job.total} candidate${job.total === 1 ? '' : 's'}`,
                      job.openings ? `${job.openings} needed` : null,
                      (job.stageCounts.JOINED ?? 0) > 0 ? `${job.stageCounts.JOINED} joined` : null,
                      job.status === 'ON_HOLD' ? 'On hold' : null,
                    ]
                      .filter(Boolean)
                      .join(' · ')}
                  </div>
                </div>
                <div className="opening-bar">
                  <StageBar job={job} />
                </div>
              </li>
            ))}
          </ul>
        </Card>
      )}
    </div>
  )
}

function group(g: HomeGroup) {
  return (
    <Card key={g.kind}>
      <h2 className="list-title">{g.title}</h2>
      <ul className="list-rows" aria-label={g.title}>
        {g.items.map((t, i) => (
          <li key={i} className="list-row">
            <div>
              <strong>{t.title}</strong>
              <div className="muted">{t.detail}</div>
            </div>
            <Link className="btn btn-sm btn-primary" to={t.link} aria-label={`${t.action}: ${t.title}`}>
              {t.action}
            </Link>
          </li>
        ))}
      </ul>
      {g.total > g.items.length && <Link to={g.more}>See all {g.total}</Link>}
    </Card>
  )
}
