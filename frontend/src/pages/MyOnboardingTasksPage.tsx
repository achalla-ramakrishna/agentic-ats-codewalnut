import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import {
  attachFiles,
  documentUrl,
  formatDate,
  getApprovals,
  isFinished,
  movedTasks,
  myTasks,
  removeFile,
  STATUS_LABEL,
  taskFileUrl,
  tickSubtask,
  updateTask,
  type ApprovalItem,
  type MyTask,
  type TaskStatus,
} from '../api/onboarding'
import { ApprovalActions, ApprovalBadge, ChecksList, FileChips, TaskLinks, UploadButton } from '../components/OnboardingWork'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import { WorkEmailForm } from '../components/WorkEmailForm'
import { myInduction, sessionTime, type MyInduction } from '../api/induction'
import { Checklist } from '../components/Steps'
import './Onboarding.css'
import '../components/InductionPanel.css'

const STATUSES: TaskStatus[] = ['TODO', 'IN_PROGRESS', 'DONE', 'NOT_NEEDED']

/** The card's element id, so the link in an owner's email can bring its task into view (ONB-46). */
const cardId = (taskId: string) => `my-task-${taskId}`

function MyTaskCard({
  item,
  fromEmail,
  onChanged,
  onError,
}: {
  item: MyTask
  /** Opened from the link in the owner's email: stands out in the list. */
  fromEmail: boolean
  onChanged: () => void
  onError: (m: string) => void
}) {
  const { task } = item
  const [note, setNote] = useState(task.note ?? '')
  const statuses = task.status === 'WAITING_APPROVAL' ? (['WAITING_APPROVAL', ...STATUSES] as TaskStatus[]) : STATUSES
  const [saving, setSaving] = useState(false)

  async function save(input: { status?: TaskStatus; note?: string }) {
    setSaving(true)
    try {
      await updateTask(item.packetId, task.id, input)
      onChanged()
    } catch (e) {
      onError(e instanceof Error ? e.message : 'Could not save')
    } finally {
      setSaving(false)
    }
  }

  async function files(action: () => Promise<unknown>) {
    try {
      await action()
      onChanged()
    } catch (e) {
      onError(e instanceof Error ? e.message : 'Could not change the files')
    }
  }

  return (
    <div
      id={cardId(task.id)}
      aria-current={fromEmail ? 'true' : undefined}
      className={`onb-template-task stack${isFinished(task.status) ? ' onb-finished' : ''}${fromEmail ? ' onb-from-email' : ''}`}
    >
      <div className="row" style={{ justifyContent: 'space-between', alignItems: 'flex-start' }}>
        <div>
          <div className="onb-task-title">{task.title}</div>
          <div className="onb-hire-header">
            <span>
              For <strong>{item.newHireName}</strong>
            </span>
            {item.jobTitle && <span>{item.jobTitle}</span>}
            {item.clientName && <span>{item.clientName}</span>}
            <span>Joining {formatDate(item.joiningDate)}</span>
            <span className={task.overdue ? 'onb-overdue' : undefined}>
              Due {formatDate(task.dueDate)}
              {task.overdue ? ' · overdue' : ''}
            </span>
          </div>
          {task.description && <div className="onb-task-desc">{task.description}</div>}
          {task.workEmail && (
            <WorkEmailForm
              packetId={item.packetId}
              newHireName={item.newHireName}
              current={item.workEmail}
              disabled={saving}
              onSaved={() => onChanged()}
              onError={onError}
            />
          )}
          <Checklist
            items={task.subtasks ?? []}
            label={`Checklist for ${task.title}`}
            disabled={saving || isFinished(task.status)}
            onToggle={(it, done) => void files(() => tickSubtask(item.packetId, task.id, it.id, done))}
          />
          {(task.subtasks ?? []).length > 0 &&
            (task.subtasks ?? []).every((x) => x.done) &&
            !isFinished(task.status) &&
            task.status !== 'WAITING_APPROVAL' && <p className="muted">Everything is ticked: mark it done below.</p>}
          {task.work.doneMeans && !isFinished(task.status) && (
            <div className="onb-task-desc">
              <span className="muted">Done means:</span>
              <p className="onb-done-means">{task.work.doneMeans}</p>
            </div>
          )}
          <div className="row" style={{ gap: 'var(--space-2)', marginTop: 'var(--space-1)' }}>
            <ApprovalBadge task={task} />
          </div>
          {item.fromNewHire.length > 0 && (
            <div className="onb-shared" aria-label={`Shared by ${item.newHireName}`}>
              <div className="muted">Shared by {item.newHireName.split(' ')[0]}:</div>
              <dl>
                {item.fromNewHire.map((a) => (
                  <div key={a.key}>
                    <dt>{a.label}</dt>
                    <dd>
                      {a.documentId ? (
                        <a href={documentUrl(item.packetId, a.documentId)} target="_blank" rel="noreferrer">
                          {a.value}
                        </a>
                      ) : (
                        a.value
                      )}
                    </dd>
                  </div>
                ))}
              </dl>
            </div>
          )}
        </div>
        <select
          className="input onb-input-sm"
          aria-label={`Status of ${task.title} for ${item.newHireName}`}
          value={task.status}
          disabled={saving}
          onChange={(e) => void save({ status: e.target.value as TaskStatus })}
        >
          {statuses.map((s) => (
            <option key={s} value={s}>
              {STATUS_LABEL[s]}
            </option>
          ))}
        </select>
      </div>
      <TaskLinks
        links={task.links ?? []}
        editable={!isFinished(task.status)}
        title={task.title}
        onSave={async (links) => {
          await updateTask(item.packetId, task.id, { links })
          onChanged()
        }}
      />
      <FileChips
        files={task.work.files}
        urlFor={(f) => taskFileUrl(item.packetId, task.id, f.id)}
        canRemove={(f) => f.kind === 'EVIDENCE' && !isFinished(task.status)}
        onRemove={(f) => void files(() => removeFile(item.packetId, task.id, f.id))}
      />
      <ChecksList task={task} />
      <div className="row">
        <input
          className="input"
          aria-label={`Note on ${task.title} for ${item.newHireName}`}
          value={note}
          placeholder="Add a note for the coordinator"
          onChange={(e) => setNote(e.target.value)}
        />
        <Button size="sm" variant="secondary" disabled={saving || note === (task.note ?? '')} onClick={() => void save({ note })}>
          Save note
        </Button>
        {!isFinished(task.status) && (
          <UploadButton
            label="Attach proof"
            onError={onError}
            onUploaded={(uploaded) => files(() => attachFiles(item.packetId, task.id, uploaded.map((f) => f.id)))}
          />
        )}
        {!isFinished(task.status) && task.status !== 'WAITING_APPROVAL' && (
          <Button
            size="sm"
            disabled={saving}
            onClick={() => void save(note !== (task.note ?? '') ? { status: 'DONE', note } : { status: 'DONE' })}
          >
            Mark done
          </Button>
        )}
      </div>
    </div>
  )
}

/** ONB-08: everything assigned to me, open first, soonest due first. */
export function MyOnboardingTasksPage() {
  const [items, setItems] = useState<MyTask[] | null>(null)
  const [approvals, setApprovals] = useState<ApprovalItem[]>([])
  const [inductions, setInductions] = useState<MyInduction[]>([])
  const [moved, setMoved] = useState<{ count: number; link: string | null } | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    myTasks()
      .then(setItems)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load your tasks'))
    // ONB-21: named approvers see what waits for them here; admins also have the Approvals page.
    getApprovals()
      .then((inbox) => setApprovals(inbox.superAdmin ? [] : inbox.waiting))
      .catch(() => setApprovals([]))
    // ONB-33: induction sessions I train, and new hires I mentor.
    myInduction()
      .then(setInductions)
      .catch(() => setInductions([]))
    // ONB-48: tasks whose packet is in Onboarding Grove now.
    movedTasks()
      .then(setMoved)
      .catch(() => setMoved(null))
  }, [])

  useEffect(load, [load])

  // ONB-46: the email about one task links here with ?task=, to bring that task into view once.
  const wanted = useSearchParams()[0].get('task')
  const shownFor = useRef<string | null>(null)
  useEffect(() => {
    if (!wanted || !items || shownFor.current === wanted) return
    shownFor.current = wanted
    document.getElementById(cardId(wanted))?.scrollIntoView?.({ block: 'center' })
  }, [wanted, items])
  const wantedGone = wanted !== null && items !== null && !items.some((i) => i.task.id === wanted)

  const open = (items ?? []).filter((i) => !isFinished(i.task.status))
  const done = (items ?? []).filter((i) => isFinished(i.task.status))

  return (
    <div className="stack">
      <PageHeader title="My onboarding tasks" description="Onboarding work assigned to you for new hires: payroll, insurance, laptops, access and more." />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {moved?.link && (
        <div role="status" className="alert alert-info row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
          <span>{moved.count === 1 ? 'One of your tasks' : `${moved.count} of your tasks`} moved to Onboarding Grove. Sign in there with the same account.</span>
          <a className="btn btn-primary btn-sm" href={moved.link}>
            Open them there
          </a>
        </div>
      )}
      {wantedGone && !moved?.link && (
        <div role="status" className="alert alert-info">
          The task in your email isn’t on your list. It may have been given to someone else, or you may be signed in with
          a different email address.
        </div>
      )}
      {inductions.length > 0 && (
        <Card>
          <h2>Induction sessions</h2>
          <p className="muted">Sessions you train, and new hires you mentor. Open one to schedule, add materials or review.</p>
          <div className="stack">
            {inductions.map((i) => (
              <div key={i.packetId} className="onb-template-task stack">
                <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap', gap: 'var(--space-2)' }}>
                  <span>
                    <strong>{i.newHireName}</strong>
                    <span className="muted">
                      {i.clientName ? ` · ${i.clientName}` : ''}
                      {i.joiningDate ? ` · joins ${formatDate(i.joiningDate)}` : ''}
                      {i.mentor ? ' · you mentor them' : ''} · {i.done} of {i.total} sessions done
                    </span>
                  </span>
                  <Link className="btn btn-secondary btn-sm" to={`/onboarding/induction/${i.packetId}`}>
                    Open induction
                  </Link>
                </div>
                <ul className="induction-mine">
                  {i.sessions.map((s) => (
                    <li key={s.id}>
                      {s.done ? '✓ ' : ''}
                      {s.title}
                      <span className="muted">
                        {' · '}
                        {s.startsAt ? sessionTime(s.startsAt) : s.statusLabel}
                      </span>
                      {s.reviewWaiting && <Badge tone="primary">Exercise to review</Badge>}
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        </Card>
      )}
      {approvals.length > 0 && (
        <Card>
          <h2>Waiting for your approval ({approvals.length})</h2>
          <div className="stack">
            {approvals.map((a) => (
              <div key={a.task.id} className="onb-template-task stack">
                <div>
                  <div className="onb-task-title">{a.task.title}</div>
                  <div className="onb-hire-header">
                    <span>
                      For <Link to={`/onboarding/packets/${a.packetId}`}>{a.newHireName}</Link>
                    </span>
                    {a.clientName && <span>{a.clientName}</span>}
                    {a.task.note && <span>“{a.task.note}”</span>}
                  </div>
                </div>
                <FileChips files={a.task.work.files} urlFor={(f) => taskFileUrl(a.packetId, a.task.id, f.id)} />
                <ChecksList task={a.task} />
                <ApprovalActions packetId={a.packetId} task={a.task} onChanged={load} onError={setError} />
              </div>
            ))}
          </div>
        </Card>
      )}
      <Card>
        <h2>To do ({open.length})</h2>
        {!items && !error && <p className="muted">Loading…</p>}
        {items && open.length === 0 && <p className="muted">Nothing waiting on you.</p>}
        <div className="stack">
          {open.map((item) => (
            <MyTaskCard key={`${item.task.id}-${item.task.status}-${item.task.note ?? ''}-${item.task.work.files.length}`} item={item} fromEmail={item.task.id === wanted} onChanged={load} onError={setError} />
          ))}
        </div>
      </Card>
      {done.length > 0 && (
        <Card>
          <h2>Finished ({done.length})</h2>
          <div className="stack">
            {done.map((item) => (
              <MyTaskCard key={`${item.task.id}-${item.task.status}-${item.task.note ?? ''}-${item.task.work.files.length}`} item={item} fromEmail={item.task.id === wanted} onChanged={load} onError={setError} />
            ))}
          </div>
        </Card>
      )}
    </div>
  )
}
