import { useEffect, useMemo, useState } from 'react'
import { formatDate, isFinished, personLabel, type Packet, type Task } from '../api/onboarding'
import { getInduction, type Induction } from '../api/induction'
import { getOnboardingAutopilot, type OnboardingAutopilotAction } from '../api/onboardingAutopilot'
import { Card } from './ui'
import './PacketDashboard.css'

const DAY = 86_400_000

/** Whole days from today (local) to an ISO date; negative when it has passed. */
export function daysUntil(iso: string | null, today = new Date()): number | null {
  if (!iso) return null
  const d = new Date(`${iso.slice(0, 10)}T00:00:00`)
  const t = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  return Math.round((d.getTime() - t.getTime()) / DAY)
}

interface Row {
  key: string
  label: string
  done: number
  total: number
  overdue: number
}

function rows(tasks: Task[], keyOf: (t: Task) => string, labelOf: (t: Task) => string): Row[] {
  const map = new Map<string, Row>()
  for (const t of tasks) {
    const key = keyOf(t)
    const r = map.get(key) ?? { key, label: labelOf(t), done: 0, total: 0, overdue: 0 }
    r.total++
    if (isFinished(t.status)) r.done++
    else if (t.overdue) r.overdue++
    map.set(key, r)
  }
  return [...map.values()]
}

function Bar({ row }: { row: Row }) {
  const pct = row.total === 0 ? 0 : Math.round((row.done / row.total) * 100)
  return (
    <div className="pd-row">
      <span className="pd-row-label">{row.label}</span>
      <span className="pd-bar" aria-label={`${row.label}: ${row.done} of ${row.total} done`}>
        <span style={{ width: `${pct}%` }} />
      </span>
      <span className="pd-row-count">
        {row.done}/{row.total}
        {row.overdue > 0 && <strong className="pd-overdue"> · {row.overdue} overdue</strong>}
      </span>
    </div>
  )
}

/** ONB-44: one packet's progress at a glance — by step and owner, what needs attention, portal, induction, Autopilot. */
export function PacketDashboard({ packet }: { packet: Packet }) {
  const [open, setOpen] = useState(true)
  const [induction, setInduction] = useState<Induction | null>(null)
  const [activity, setActivity] = useState<OnboardingAutopilotAction[]>([])
  const id = packet.summary.id

  useEffect(() => {
    getInduction(id)
      .then(setInduction)
      .catch(() => setInduction(null))
    getOnboardingAutopilot()
      .then((p) => setActivity(p.recent.filter((a) => a.packetId === id).slice(0, 5)))
      .catch(() => setActivity([]))
  }, [id])

  const tasks = packet.tasks
  const stats = useMemo(() => {
    const finished = tasks.filter((t) => isFinished(t.status))
    const openTasks = tasks.filter((t) => !isFinished(t.status))
    return {
      done: finished.length,
      total: tasks.length,
      overdue: openTasks.filter((t) => t.overdue),
      waiting: openTasks.filter((t) => t.status === 'WAITING_APPROVAL'),
      sentBack: openTasks.filter((t) => t.work.approval.sentBackReason),
      dueSoon: openTasks.filter((t) => {
        const d = daysUntil(t.dueDate)
        return !t.overdue && d !== null && d >= 0 && d <= 2 && t.status === 'TODO'
      }),
      unassigned: openTasks.filter((t) => !t.newHire && !t.assignee),
      newHireOpen: openTasks.filter((t) => t.newHire).length,
    }
  }, [tasks])
  const bySteps = useMemo(() => rows(tasks, (t) => t.step ?? 'Tasks', (t) => t.step ?? 'Tasks'), [tasks])
  const byOwner = useMemo(
    () =>
      rows(
        tasks,
        (t) => (t.newHire ? 'new-hire' : (t.assignee?.id ?? 'none')),
        (t) => (t.newHire ? 'New hire' : t.assignee ? personLabel(t.assignee) : 'No owner'),
      ).sort((a, b) => b.total - b.done - (a.total - a.done)),
    [tasks],
  )
  const days = daysUntil(packet.summary.joiningDate)
  const pct = stats.total === 0 ? 0 : Math.round((stats.done / stats.total) * 100)
  const sessions = induction?.sessions ?? []
  const attention = [
    ...stats.overdue.map((t) => ({ t, why: `Overdue (was due ${formatDate(t.dueDate)})` })),
    ...stats.sentBack.map((t) => ({ t, why: 'Sent back by the approver' })),
    ...stats.waiting.map((t) => ({ t, why: 'Waiting for approval' })),
    ...stats.dueSoon.map((t) => ({ t, why: `Due ${formatDate(t.dueDate)}, not started` })),
    ...stats.unassigned.map((t) => ({ t, why: 'No owner yet' })),
  ]

  return (
    <Card>
      <div className="stack">
        <div className="row" style={{ justifyContent: 'space-between', alignItems: 'center' }}>
          <h2 style={{ margin: 0 }}>📊 Progress</h2>
          <button type="button" className="link-button" aria-expanded={open} onClick={() => setOpen(!open)}>
            {open ? 'Hide' : 'Show'}
          </button>
        </div>
        {open && (
          <>
            <div className="pd-tiles">
              <div className="pd-tile">
                <b>{pct}%</b>
                <span>
                  done ({stats.done} of {stats.total})
                </span>
              </div>
              <div className="pd-tile">
                <b>{days === null ? '—' : days >= 0 ? days : `+${-days}`}</b>
                <span>{days === null ? 'no joining date' : days > 0 ? 'days to joining' : days === 0 ? 'joins today' : 'days since joining'}</span>
              </div>
              <div className={`pd-tile${stats.overdue.length ? ' pd-bad' : ''}`}>
                <b>{stats.overdue.length}</b>
                <span>overdue</span>
              </div>
              <div className="pd-tile">
                <b>{stats.waiting.length}</b>
                <span>waiting approval</span>
              </div>
              <div className="pd-tile">
                <b>{stats.total - stats.done}</b>
                <span>still open</span>
              </div>
            </div>

            <div className="pd-cols">
              <section>
                <h3>By step</h3>
                {bySteps.map((r) => (
                  <Bar key={r.key} row={r} />
                ))}
              </section>
              <section>
                <h3>By owner</h3>
                {byOwner.map((r) => (
                  <Bar key={r.key} row={r} />
                ))}
              </section>
            </div>

            <section>
              <h3>Needs attention</h3>
              {attention.length === 0 ? (
                <p className="muted">Nothing — everything open is on track.</p>
              ) : (
                <ul className="pd-list">
                  {attention.map(({ t, why }, i) => (
                    <li key={`${t.id}-${i}`}>
                      <strong>{t.title}</strong>
                      {(t.newHire || t.assignee) && <span className="muted"> · {t.newHire ? 'New hire' : personLabel(t.assignee)}</span>}
                      <div className={why.startsWith('Overdue') || why.startsWith('Sent back') ? 'pd-overdue' : 'muted'}>{why}</div>
                    </li>
                  ))}
                </ul>
              )}
            </section>

            <div className="pd-cols">
              <section>
                <h3>New hire portal</h3>
                <p className="muted" style={{ margin: 0 }}>
                  {packet.invite?.status === 'SENT'
                    ? `Invited ${packet.invite.sentAt ? formatDate(packet.invite.sentAt.slice(0, 10)) : ''}`
                    : 'Not invited yet'}
                  {' · '}
                  {packet.newHireLastSeenAt ? `last seen ${formatDate(packet.newHireLastSeenAt.slice(0, 10))}` : 'not signed in yet'}
                  {' · '}
                  {stats.newHireOpen === 0 ? 'their steps are done' : `${stats.newHireOpen} of their steps open`}
                </p>
              </section>
              <section>
                <h3>Induction</h3>
                {sessions.length === 0 ? (
                  <p className="muted" style={{ margin: 0 }}>No induction sessions.</p>
                ) : (
                  <p className="muted" style={{ margin: 0 }}>
                    {sessions.filter((x) => x.status === 'HELD').length} held · {sessions.filter((x) => x.status === 'SCHEDULED').length}{' '}
                    scheduled · {sessions.filter((x) => x.status === 'PLANNED').length} to schedule (of {sessions.length})
                  </p>
                )}
              </section>
            </div>

            {activity.length > 0 && (
              <section>
                <h3>Autopilot, latest</h3>
                <ul className="pd-list">
                  {activity.map((a) => (
                    <li key={a.id}>
                      {a.status === 'FAILED' ? '⚠ ' : ''}
                      {a.detail} <span className="muted">· {new Date(a.createdAt).toLocaleDateString()}</span>
                    </li>
                  ))}
                </ul>
              </section>
            )}
          </>
        )}
      </div>
    </Card>
  )
}
