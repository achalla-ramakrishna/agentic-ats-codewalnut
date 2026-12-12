import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router-dom'
import {
  addTask,
  assignTask,
  cancelPacket,
  formatDate,
  getOptions,
  getPacket,
  isFinished,
  personLabel,
  updatePacket,
  updateTask,
  type Category,
  type OnboardingOptions,
  type Packet,
  type Task,
  type TaskStatus,
} from '../api/onboarding'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import { Progress } from './OnboardingPage'
import './Onboarding.css'

function TaskRow({
  packetId,
  task,
  options,
  locked,
  onChanged,
  onError,
}: {
  packetId: string
  task: Task
  options: OnboardingOptions
  locked: boolean
  onChanged: () => void
  onError: (message: string) => void
}) {
  const [note, setNote] = useState(task.note ?? '')

  async function run(action: () => Promise<unknown>) {
    try {
      await action()
      onChanged()
    } catch (e) {
      onError(e instanceof Error ? e.message : 'Could not save the task')
    }
  }

  return (
    <tr className={isFinished(task.status) ? 'onb-finished' : undefined}>
      <td>
        <div className="onb-task-title">{task.title}</div>
        {task.description && <div className="onb-task-desc">{task.description}</div>}
        <div className="muted">{task.categoryLabel}</div>
      </td>
      <td>
        <select
          className="input"
          aria-label={`Assignee for ${task.title}`}
          disabled={locked}
          value={task.assignee?.id ?? ''}
          onChange={(e) => void run(() => assignTask(packetId, task.id, e.target.value || null))}
        >
          <option value="">Unassigned</option>
          {/* Keep someone who lost the role visible, so the select shows the truth. */}
          {task.assignee && !options.assignees.some((p) => p.id === task.assignee?.id) && (
            <option value={task.assignee.id}>{personLabel(task.assignee)}</option>
          )}
          {options.assignees.map((p) => (
            <option key={p.id} value={p.id}>
              {personLabel(p)}
            </option>
          ))}
        </select>
      </td>
      <td>
        <input
          className="input onb-input-sm"
          type="date"
          aria-label={`Due date for ${task.title}`}
          disabled={locked}
          value={task.dueDate ?? ''}
          onChange={(e) =>
            void run(() => updateTask(packetId, task.id, e.target.value ? { dueDate: e.target.value } : { clearDueDate: true }))
          }
        />
        {task.overdue && <div className="onb-overdue">Overdue</div>}
      </td>
      <td>
        <select
          className="input onb-input-sm"
          aria-label={`Status of ${task.title}`}
          disabled={locked}
          value={task.status}
          onChange={(e) => void run(() => updateTask(packetId, task.id, { status: e.target.value as TaskStatus }))}
        >
          {options.statuses.map((s) => (
            <option key={s.id} value={s.id}>
              {s.label}
            </option>
          ))}
        </select>
        {task.completedBy && <div className="muted">by {personLabel(task.completedBy)}</div>}
      </td>
      <td>
        <input
          className="input"
          aria-label={`Note for ${task.title}`}
          disabled={locked}
          value={note}
          placeholder="Add a note"
          onChange={(e) => setNote(e.target.value)}
          onBlur={() => {
            if (note !== (task.note ?? '')) void run(() => updateTask(packetId, task.id, { note }))
          }}
        />
      </td>
    </tr>
  )
}

function AddTaskForm({ packetId, options, onAdded }: { packetId: string; options: OnboardingOptions; onAdded: () => void }) {
  const [title, setTitle] = useState('')
  const [category, setCategory] = useState<Category>('OTHER')
  const [assigneeId, setAssigneeId] = useState('')
  const [dueDate, setDueDate] = useState('')
  const [error, setError] = useState<string | null>(null)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    try {
      await addTask(packetId, { title, category, assigneeId: assigneeId || null, dueDate: dueDate || null })
      setTitle('')
      setAssigneeId('')
      setDueDate('')
      onAdded()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not add the task')
    }
  }

  return (
    <form className="stack" onSubmit={onSubmit} aria-label="Add a task">
      <h3>Add a task</h3>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div className="row" style={{ alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <label className="field">
          Task
          <input className="input" value={title} onChange={(e) => setTitle(e.target.value)} placeholder="e.g. Client VPN access" required />
        </label>
        <label className="field">
          Kind
          <select className="input" value={category} onChange={(e) => setCategory(e.target.value as Category)}>
            {options.categories.map((c) => (
              <option key={c.id} value={c.id}>
                {c.label}
              </option>
            ))}
          </select>
        </label>
        <label className="field">
          Assign to
          <select className="input" value={assigneeId} onChange={(e) => setAssigneeId(e.target.value)}>
            <option value="">Unassigned</option>
            {options.assignees.map((p) => (
              <option key={p.id} value={p.id}>
                {personLabel(p)}
              </option>
            ))}
          </select>
        </label>
        <label className="field">
          Due
          <input className="input" type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} />
        </label>
        <Button type="submit" variant="secondary" disabled={!title.trim()}>
          Add task
        </Button>
      </div>
    </form>
  )
}

function DetailsForm({ packet, onSaved, onClose }: { packet: Packet; onSaved: (p: Packet) => void; onClose: () => void }) {
  const s = packet.summary
  const [name, setName] = useState(s.newHireName)
  const [email, setEmail] = useState(packet.newHireEmail ?? '')
  const [jobTitle, setJobTitle] = useState(s.jobTitle ?? '')
  const [clientName, setClientName] = useState(s.clientName ?? '')
  const [joiningDate, setJoiningDate] = useState(s.joiningDate ?? '')
  const [error, setError] = useState<string | null>(null)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    try {
      onSaved(
        await updatePacket(s.id, {
          newHireName: name,
          newHireEmail: email || null,
          jobTitle: jobTitle || null,
          clientName: clientName || null,
          joiningDate: joiningDate || null,
        }),
      )
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save')
    }
  }

  return (
    <form className="stack" onSubmit={onSubmit} aria-label="Edit details">
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div className="onb-grid">
        <label className="field">
          New hire
          <input className="input" value={name} onChange={(e) => setName(e.target.value)} required />
        </label>
        <label className="field">
          Email
          <input className="input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
        </label>
        <label className="field">
          Role
          <input className="input" value={jobTitle} onChange={(e) => setJobTitle(e.target.value)} />
        </label>
        <label className="field">
          Client
          <input className="input" value={clientName} onChange={(e) => setClientName(e.target.value)} />
        </label>
        <label className="field">
          Joining date
          <input className="input" type="date" value={joiningDate} onChange={(e) => setJoiningDate(e.target.value)} />
        </label>
      </div>
      <p className="muted">Changing the joining date moves the due dates of open tasks by the same number of days.</p>
      <div className="row">
        <Button type="submit">Save</Button>
        <Button variant="ghost" onClick={onClose}>
          Cancel
        </Button>
      </div>
    </form>
  )
}

export function OnboardingPacketPage() {
  const { id = '' } = useParams()
  const [packet, setPacket] = useState<Packet | null>(null)
  const [options, setOptions] = useState<OnboardingOptions | null>(null)
  const [editing, setEditing] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    Promise.all([getPacket(id), getOptions()])
      .then(([p, o]) => {
        setPacket(p)
        setOptions(o)
      })
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load the packet'))
  }, [id])

  useEffect(load, [load])

  if (!packet || !options) {
    return (
      <div className="stack">
        <Link to="/onboarding">← Onboarding</Link>
        {error ? (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        ) : (
          <p className="muted">Loading…</p>
        )}
      </div>
    )
  }

  const s = packet.summary
  const locked = s.status === 'CANCELLED'

  async function onCancelPacket() {
    if (!window.confirm(`Cancel onboarding for ${s.newHireName}? Their tasks will disappear from everyone's list.`)) return
    try {
      setPacket(await cancelPacket(s.id))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not cancel')
    }
  }

  return (
    <div className="stack">
      <Link to="/onboarding">← Onboarding</Link>
      <PageHeader
        title={s.newHireName}
        description={[s.jobTitle, s.clientName].filter(Boolean).join(' · ') || undefined}
        actions={
          !locked && (
            <>
              <Button variant="secondary" onClick={() => setEditing(!editing)}>
                Edit details
              </Button>
              <Button variant="ghost" onClick={() => void onCancelPacket()}>
                Cancel packet
              </Button>
            </>
          )
        }
      />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <Card>
        <div className="stack">
          <div className="onb-hire-header">
            <span>
              Joining: <strong>{formatDate(s.joiningDate)}</strong>
            </span>
            {packet.newHireEmail && <span>{packet.newHireEmail}</span>}
            <span>Template: {s.templateName ?? '—'}</span>
            <span>Started by {personLabel(s.createdBy)}</span>
            <Badge tone={s.status === 'CANCELLED' ? 'danger' : s.status === 'COMPLETED' ? 'primary' : 'neutral'}>{s.statusLabel}</Badge>
          </div>
          <Progress done={s.done} total={s.total} />
          {editing && (
            <DetailsForm
              packet={packet}
              onSaved={(p) => {
                setPacket(p)
                setEditing(false)
              }}
              onClose={() => setEditing(false)}
            />
          )}
        </div>
      </Card>
      <Card>
        <h2>Tasks</h2>
        <p className="muted">Assigned people see their tasks under My onboarding tasks and mark them done there.</p>
        <div className="table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th>Task</th>
                <th>Assigned to</th>
                <th>Due</th>
                <th>Status</th>
                <th>Note</th>
              </tr>
            </thead>
            <tbody>
              {packet.tasks.map((task) => (
                <TaskRow
                  key={`${task.id}-${task.note ?? ''}`}
                  packetId={s.id}
                  task={task}
                  options={options}
                  locked={locked}
                  onChanged={load}
                  onError={setError}
                />
              ))}
            </tbody>
          </table>
        </div>
        {!locked && <AddTaskForm packetId={s.id} options={options} onAdded={load} />}
      </Card>
    </div>
  )
}
