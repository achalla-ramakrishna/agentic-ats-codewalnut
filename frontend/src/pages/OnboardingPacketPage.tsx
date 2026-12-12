import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router-dom'
import {
  addTask,
  assignTask,
  cancelPacket,
  documentUrl,
  formatDate,
  getOptions,
  getPacket,
  isFinished,
  NEW_HIRE,
  personLabel,
  sendInvite,
  updatePacket,
  updateTask,
  type Category,
  type OnboardingOptions,
  type Packet,
  type Task,
  type TaskStatus,
} from '../api/onboarding'
import { connectGoogleUrl } from '../api/interviews'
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
        {task.newHire && <NewHireAnswers packetId={packetId} task={task} />}
      </td>
      <td>
        <select
          className="input"
          aria-label={`Assignee for ${task.title}`}
          disabled={locked}
          value={task.newHire ? NEW_HIRE : (task.assignee?.id ?? '')}
          onChange={(e) => void run(() => assignTask(packetId, task.id, e.target.value || null))}
        >
          <option value="">Unassigned</option>
          <option value={NEW_HIRE}>The new hire</option>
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

/** What the new hire shared on their task (ONB-11), and what is still missing. */
function NewHireAnswers({ packetId, task }: { packetId: string; task: Task }) {
  const answers = task.answers ?? []
  const answered = new Set(answers.map((a) => a.key))
  const missing = task.asks.filter((a) => a.required && !answered.has(a.key))
  return (
    <div className="onb-shared">
      {answers.length > 0 && (
        <dl>
          {answers.map((a) => (
            <div key={a.key}>
              <dt>{a.label}</dt>
              <dd>
                {a.documentId ? (
                  <a href={documentUrl(packetId, a.documentId)} target="_blank" rel="noreferrer">
                    {a.value}
                  </a>
                ) : (
                  a.value
                )}
              </dd>
            </div>
          ))}
        </dl>
      )}
      {missing.length > 0 && (
        <div className="muted">Waiting for: {missing.map((a) => a.label).join(', ')}</div>
      )}
    </div>
  )
}

/** The new hire's invite to their portal (emailed automatically, ONB-17), and whether they have opened it yet. */
function Invite({ packet, onChange }: { packet: Packet; onChange: (packet: Packet) => void }) {
  const [copied, setCopied] = useState(false)
  const [sending, setSending] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const s = packet.summary
  const link = `${window.location.origin}/welcome`
  const firstName = s.newHireName.split(' ')[0]
  const forNewHire = packet.tasks.filter((t) => t.newHire)
  if (forNewHire.length === 0) return null
  const invite = packet.invite
  const message = `Hi ${firstName}, welcome aboard! Your onboarding is ready: ${link}

Sign in with Google using ${packet.newHireEmail ?? 'this email address'}. There are no forms: for each step, upload a document or just tell us in your own words, check what we read and save. You can ask any question about joining there too.`

  async function copy() {
    try {
      await navigator.clipboard.writeText(message)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 2500)
    } catch {
      setCopied(false)
    }
  }

  async function send() {
    setSending(true)
    setError(null)
    try {
      onChange(await sendInvite(s.id))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send the invite')
    } finally {
      setSending(false)
    }
  }

  const when = (iso: string) =>
    new Date(iso).toLocaleString(undefined, { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' })
  const left = forNewHire.filter((t) => !isFinished(t.status)).length
  const sent = invite?.status === 'SENT'
  return (
    <Card className="stack" aria-label="New hire's portal">
      <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
        <h2>{firstName}'s portal</h2>
        <span className="muted">
          {packet.newHireLastSeenAt ? `Last opened ${when(packet.newHireLastSeenAt)}` : 'Not opened yet'}
          {' · '}
          {left === 0 ? 'all their steps are done' : `${left} of ${forNewHire.length} steps left for them`}
        </span>
      </div>
      {!packet.newHireEmail ? (
        <p className="alert alert-info">
          Add {firstName}'s personal email (Edit details) and we'll email them the invite to their portal straight away.
        </p>
      ) : (
        <>
          {sent && invite?.sentAt && (
            <p className="onb-invite-ok">
              ✓ Invite emailed to <strong>{invite.sentTo}</strong> on {when(invite.sentAt)}
              {invite.sentBy ? ` from ${invite.sentBy}` : ''}. Replies go to that inbox.
            </p>
          )}
          {invite?.status === 'NOT_SENT' && (
            <div role="alert" className="alert alert-error stack" style={{ gap: 8 }}>
              <span>
                <strong>The invite wasn't sent.</strong> {invite.problem}
              </span>
              {invite.problem?.includes('Connect Google') && (
                <div>
                  <a className="btn btn-secondary btn-sm" href={connectGoogleUrl(window.location.pathname)}>
                    Connect Google
                  </a>
                </div>
              )}
            </div>
          )}
          {!sent && invite?.status !== 'NOT_SENT' && (
            <p className="muted">
              {firstName} does {forNewHire.length} step{forNewHire.length === 1 ? '' : 's'} in their own portal at{' '}
              <code>{link}</code>, signed in with Google as <strong>{packet.newHireEmail}</strong>.
            </p>
          )}
          {error && (
            <p role="alert" className="alert alert-error">
              {error}
            </p>
          )}
          <div className="row">
            <Button variant={sent ? 'secondary' : 'primary'} onClick={() => void send()} disabled={sending}>
              {sending ? 'Sending…' : sent ? 'Send again' : 'Send invite'}
            </Button>
            <Button variant="secondary" onClick={() => void copy()}>
              {copied ? 'Copied' : 'Copy for WhatsApp'}
            </Button>
          </div>
        </>
      )}
    </Card>
  )
}

function AddTaskForm({ packetId, options, onAdded }: { packetId: string; options: OnboardingOptions; onAdded: () => void }) {
  const [title, setTitle] = useState('')
  const [category, setCategory] = useState<Category>('OTHER')
  const [assigneeId, setAssigneeId] = useState('')
  const [dueDate, setDueDate] = useState('')
  const [askFor, setAskFor] = useState('')
  const [error, setError] = useState<string | null>(null)
  const newHire = assigneeId === NEW_HIRE

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    try {
      const asks = askFor
        .split(',')
        .map((label) => label.trim())
        .filter(Boolean)
        .map((label) => ({ label, type: 'TEXT' as const }))
      await addTask(packetId, {
        title,
        category,
        assigneeId: newHire ? null : assigneeId || null,
        dueDate: dueDate || null,
        newHire,
        asks: newHire ? asks : undefined,
      })
      setTitle('')
      setAssigneeId('')
      setDueDate('')
      setAskFor('')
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
            <option value={NEW_HIRE}>The new hire</option>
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
        {newHire && (
          <label className="field">
            Ask them for (optional, separated by commas)
            <input
              className="input"
              value={askFor}
              onChange={(e) => setAskFor(e.target.value)}
              placeholder="e.g. T-shirt size, Laptop preference"
            />
          </label>
        )}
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
      {!locked && <Invite packet={packet} onChange={setPacket} />}
      <Card>
        <h2>Tasks</h2>
        <p className="muted">
          Assigned people see their tasks under My onboarding tasks and mark them done there. Tasks for the new hire
          are done in their own portal.
        </p>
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
