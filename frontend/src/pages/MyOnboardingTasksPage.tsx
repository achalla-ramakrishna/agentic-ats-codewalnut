import { useCallback, useEffect, useState } from 'react'
import { documentUrl, formatDate, isFinished, myTasks, STATUS_LABEL, updateTask, type MyTask, type TaskStatus } from '../api/onboarding'
import { Button, Card, PageHeader } from '../components/ui'
import './Onboarding.css'

const STATUSES: TaskStatus[] = ['TODO', 'IN_PROGRESS', 'DONE', 'NOT_NEEDED']

function MyTaskCard({ item, onChanged, onError }: { item: MyTask; onChanged: () => void; onError: (m: string) => void }) {
  const { task } = item
  const [note, setNote] = useState(task.note ?? '')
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

  return (
    <div className={`onb-template-task stack${isFinished(task.status) ? ' onb-finished' : ''}`}>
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
          {STATUSES.map((s) => (
            <option key={s} value={s}>
              {STATUS_LABEL[s]}
            </option>
          ))}
        </select>
      </div>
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
          <Button size="sm" disabled={saving} onClick={() => void save({ status: 'DONE' })}>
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
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    myTasks()
      .then(setItems)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load your tasks'))
  }, [])

  useEffect(load, [load])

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
      <Card>
        <h2>To do ({open.length})</h2>
        {!items && !error && <p className="muted">Loading…</p>}
        {items && open.length === 0 && <p className="muted">Nothing waiting on you.</p>}
        <div className="stack">
          {open.map((item) => (
            <MyTaskCard key={`${item.task.id}-${item.task.status}-${item.task.note ?? ''}`} item={item} onChanged={load} onError={setError} />
          ))}
        </div>
      </Card>
      {done.length > 0 && (
        <Card>
          <h2>Finished ({done.length})</h2>
          <div className="stack">
            {done.map((item) => (
              <MyTaskCard key={`${item.task.id}-${item.task.status}-${item.task.note ?? ''}`} item={item} onChanged={load} onError={setError} />
            ))}
          </div>
        </Card>
      )}
    </div>
  )
}
