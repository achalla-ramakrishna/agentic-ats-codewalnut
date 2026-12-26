import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router-dom'
import {
  addTask,
  assignTask,
  attachFiles,
  cancelPacket,
  draftTasks,
  getSuggestions,
  removeFile,
  signOff,
  taskFileUrl,
  documentUrl,
  formatDate,
  getOptions,
  getPacket,
  isFinished,
  NEW_HIRE,
  personLabel,
  sendInvite,
  emailOwner,
  emailOwners,
  ownerEmailNotice,
  updatePacket,
  updateTask,
  tickSubtask,
  groupBySteps,
  type DraftTask,
  type OnboardingOptions,
  type Suggestion,
  type TaskFile,
  type Packet,
  type Task,
  type TaskStatus,
} from '../api/onboarding'
import { connectGoogleUrl } from '../api/interviews'
import { ApprovalActions, ApprovalBadge, ChecksList, FileChips, TaskLinks, UploadButton } from '../components/OnboardingWork'
import { WorkEmailForm } from '../components/WorkEmailForm'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import { Checklist, linesOf, StepTabs } from '../components/Steps'
import { savedFields, taskChanges, type TaskDraft } from '../components/taskDraft'
import { ClientPicker } from '../components/ClientPicker'
import { InductionPanel } from '../components/InductionPanel'
import { MovedNotice, MovePacketButton } from '../components/PacketMove'
import { PacketDashboard } from '../components/PacketDashboard'
import { addInduction } from '../api/induction'
import { Progress } from './OnboardingPage'
import './Onboarding.css'

/**
 * One task of a packet, laid out like a template task (ONB-26): what it is, its step, type, who does it, when it's
 * due, its status, what to do, its checklist, what "done" means, files and a note. Coordinators fill it in and click
 * Save once (ONB-46), which emails whoever does the task; ticks, links, files and approvals save on their own.
 */
function TaskCard({
  packetId,
  task,
  index,
  options,
  locked,
  newHireName,
  newHireEmail,
  workEmail,
  draft,
  onDraft,
  onChanged,
  onError,
  onNotice,
}: {
  packetId: string
  task: Task
  index: number
  options: OnboardingOptions
  locked: boolean
  newHireName: string
  newHireEmail: string | null
  workEmail: string | null
  /** What was typed and not saved yet; the page keeps it, so closing the task doesn't lose it. */
  draft: TaskDraft
  onDraft: (draft: TaskDraft) => void
  onChanged: () => Promise<void>
  onError: (message: string) => void
  onNotice: (message: string | null) => void
}) {
  const [editingList, setEditingList] = useState(false)
  const [saving, setSaving] = useState(false)
  const [result, setResult] = useState<{ ok: boolean; text: string } | null>(null)
  const finished = isFinished(task.status)
  const fields = { ...savedFields(task), ...draft }
  const changes = taskChanges(task, draft)
  const frozen = locked || saving
  const doer = task.assignee?.id === fields.assignee ? task.assignee : options.assignees.find((p) => p.id === fields.assignee)

  function edit(change: TaskDraft) {
    setResult(null)
    onDraft({ ...draft, ...change })
  }

  async function run(action: () => Promise<unknown>) {
    try {
      await action()
      await onChanged()
    } catch (e) {
      onError(e instanceof Error ? e.message : 'Could not save the task')
    }
  }

  /** ONB-46: emails the task's owner what is now saved; a problem with the email never undoes the save. */
  async function emailAfterSave(): Promise<string> {
    try {
      const sent = await emailOwner(packetId, task.id)
      return sent.connectGoogle
        ? 'Saved, but no email went: your Google account isn’t connected. Connect Google, then click Send reminder.'
        : `Saved. ${ownerEmailNotice(sent)}`
    } catch (e) {
      return `Saved, but the email didn’t go: ${e instanceof Error ? e.message : 'try Send reminder'}`
    }
  }

  async function save() {
    const { update, assignTo, emailsOwner } = changes
    setSaving(true)
    setResult(null)
    try {
      if (Object.keys(update).length > 0) await updateTask(packetId, task.id, update)
      if (assignTo !== undefined) await assignTask(packetId, task.id, assignTo)
      const text = emailsOwner ? await emailAfterSave() : 'Saved.'
      await onChanged()
      onDraft({})
      setEditingList(false)
      // A task moved to another step leaves this list, so say it at the top of the page instead.
      if (update.step) onNotice(text)
      else setResult({ ok: true, text })
    } catch (e) {
      setResult({ ok: false, text: e instanceof Error ? e.message : 'Could not save the task' })
      await onChanged()
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className={`onb-template-task onb-packet-task stack${finished ? ' onb-finished' : ''}`} aria-label={task.title}>
      <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap', gap: 'var(--space-2)' }}>
        <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
          <ApprovalBadge task={task} />
          {task.overdue && <span className="onb-overdue">Overdue</span>}
          {task.completedBy && <span className="muted">Done by {personLabel(task.completedBy)}</span>}
        </div>
        {task.assignee && !task.newHire && !locked && !finished && (
          <Button
            size="sm"
            variant="ghost"
            aria-label={`Send a reminder to the owner of ${task.title}`}
            onClick={() =>
              void emailOwner(packetId, task.id)
                .then((r) => onNotice(ownerEmailNotice(r)))
                .catch((e: Error) => onError(e.message))
            }
          >
            ✉️ Send reminder
          </Button>
        )}
      </div>
      <div className="onb-grid">
        <label className="field">
          Task {index + 1}
          <input className="input" value={fields.title} disabled={frozen} onChange={(e) => edit({ title: e.target.value })} />
        </label>
        <label className="field">
          Step
          <input
            className="input"
            list={`packet-steps-${packetId}`}
            value={fields.step}
            disabled={frozen}
            onChange={(e) => edit({ step: e.target.value })}
          />
        </label>
        <label className="field">
          Type
          <select className="input" value={fields.typeId} disabled={frozen} onChange={(e) => edit({ typeId: e.target.value })}>
            {!task.work.typeId && <option value="">{task.categoryLabel}</option>}
            {options.types
              .filter((t) => t.active || t.id === task.work.typeId)
              .map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
          </select>
        </label>
        <label className="field">
          Done by
          <select
            className="input"
            aria-label={`Assignee for ${task.title}`}
            disabled={frozen}
            value={fields.assignee}
            onChange={(e) => edit({ assignee: e.target.value })}
          >
            <option value="">Unassigned</option>
            <option value={NEW_HIRE}>The new hire (portal)</option>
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
        </label>
        <label className="field">
          Due
          <input
            className="input"
            type="date"
            aria-label={`Due date for ${task.title}`}
            disabled={frozen}
            value={fields.dueDate}
            onChange={(e) => edit({ dueDate: e.target.value })}
          />
        </label>
        <label className="field">
          Status
          <select
            className="input"
            aria-label={`Status of ${task.title}`}
            disabled={frozen}
            value={fields.status}
            onChange={(e) => edit({ status: e.target.value as TaskStatus })}
          >
            {options.statuses
              .filter((s) => s.id !== 'WAITING_APPROVAL' || task.status === 'WAITING_APPROVAL')
              .map((s) => (
                <option key={s.id} value={s.id}>
                  {s.label}
                </option>
              ))}
          </select>
        </label>
      </div>
      <label className="field">
        What to do
        <input
          className="input"
          value={fields.description}
          disabled={frozen}
          onChange={(e) => edit({ description: e.target.value })}
        />
      </label>

      {task.workEmail && (
        <WorkEmailForm
          packetId={packetId}
          newHireName={newHireName}
          current={workEmail}
          disabled={locked}
          onSaved={(notice) => {
            onNotice(notice)
            void onChanged()
          }}
          onError={onError}
        />
      )}
      {task.induction ? (
        <InductionPanel
          // Read again once the new hire's email is added, so the Meet invite can go (ONB-45).
          key={workEmail ?? newHireEmail ?? ''}
          packetId={packetId}
          people={options.assignees}
          mentors={options.mentors}
          locked={locked}
          onChanged={() => void onChanged()}
        />
      ) : (
      <div className="stack" style={{ gap: 'var(--space-1)' }}>
        <div className="row" style={{ justifyContent: 'space-between' }}>
          <span className="muted">Checklist</span>
          {!locked && (
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => setEditingList(!editingList)}>
              {editingList ? 'Done editing' : (task.subtasks ?? []).length ? 'Edit checklist' : '+ Add a checklist'}
            </button>
          )}
        </div>
        {editingList ? (
          <textarea
            className="input"
            aria-label={`Checklist for ${task.title}, one item per line`}
            rows={Math.min(8, Math.max(3, fields.checklist.split('\n').length + 1))}
            value={fields.checklist}
            disabled={frozen}
            onChange={(e) => edit({ checklist: e.target.value })}
            placeholder={'One item per line, e.g.\nInstall Claude Code\nRaise a practice PR'}
          />
        ) : changes.update.subtasks ? (
          <span className="muted">Checklist changed. Click Save below to keep it.</span>
        ) : (task.subtasks ?? []).length > 0 ? (
          <Checklist
            items={task.subtasks ?? []}
            label={`Checklist for ${task.title}`}
            disabled={frozen || finished}
            onToggle={(item, done) => void run(() => tickSubtask(packetId, task.id, item.id, done))}
          />
        ) : (
          <span className="muted">No checklist</span>
        )}
      </div>
      )}

      {task.newHire && <NewHireAnswers packetId={packetId} task={task} />}

      <div className="onb-grid">
        <label className="field">
          What “done” means
          <textarea
            className="input"
            rows={2}
            value={fields.doneMeans}
            disabled={frozen}
            onChange={(e) => edit({ doneMeans: e.target.value })}
            placeholder={'One check per line, e.g.\nVPN login works'}
          />
        </label>
        <label className="field">
          Note
          <input
            className="input"
            aria-label={`Note for ${task.title}`}
            disabled={frozen}
            value={fields.note}
            placeholder="Add a note"
            onChange={(e) => edit({ note: e.target.value })}
          />
        </label>
      </div>

      {!locked && (
        <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap', alignItems: 'center' }}>
          <Button disabled={!changes.dirty || saving} onClick={() => void save()}>
            {saving ? 'Saving…' : changes.emailsOwner ? `Save and email ${personLabel(doer ?? null).split(' ')[0]}` : 'Save'}
          </Button>
          {changes.dirty && !saving && (
            <span className="muted">
              {changes.emailsOwner
                ? 'Not saved yet. They get the details and a link to sign in and complete it.'
                : 'Not saved yet.'}
            </span>
          )}
          {result && (
            <span role={result.ok ? 'status' : 'alert'} className={`alert ${result.ok ? 'alert-info' : 'alert-error'}`}>
              {result.text}
              {result.text.includes('Connect Google') && (
                <>
                  {' '}
                  <a href={connectGoogleUrl(window.location.pathname)}>Connect Google</a>
                </>
              )}
            </span>
          )}
        </div>
      )}

      <div className="stack" style={{ gap: 'var(--space-2)' }}>
        <span className="muted">Resources: links, videos and documents</span>
        <TaskLinks
          links={task.links ?? []}
          editable={!locked}
          title={task.title}
          onSave={async (links) => {
            await updateTask(packetId, task.id, { links })
            await onChanged()
          }}
        />
        <FileChips
          files={task.work.files}
          urlFor={(f) => taskFileUrl(packetId, task.id, f.id)}
          canRemove={(f) => !locked && (f.kind === 'REFERENCE' || !finished)}
          onRemove={(f) => void run(() => removeFile(packetId, task.id, f.id))}
        />
        {!locked && !finished && (
          <div>
            <UploadButton
              label="+ Attach a document"
              onError={onError}
              onUploaded={(files) => run(() => attachFiles(packetId, task.id, files.map((f) => f.id)))}
            />
          </div>
        )}
      </div>
      <ChecksList task={task} />
      {!locked && <ApprovalActions packetId={packetId} task={task} onChanged={onChanged} onError={onError} />}
    </div>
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

function AddTaskForm({
  packetId,
  options,
  steps,
  step: initialStep,
  onAdded,
}: {
  packetId: string
  options: OnboardingOptions
  steps: string[]
  step: string
  onAdded: (step: string) => void
}) {
  const activeTypes = options.types.filter((t) => t.active)
  const [title, setTitle] = useState('')
  const [step, setStep] = useState(initialStep)
  const [checklist, setChecklist] = useState('')
  const [typeId, setTypeId] = useState(activeTypes[0]?.id ?? '')
  const [doneMeans, setDoneMeans] = useState('')
  const [approverId, setApproverId] = useState('')
  const [files, setFiles] = useState<TaskFile[]>([])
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
        typeId: typeId || null,
        doneMeans: doneMeans || null,
        approverId: approverId || null,
        fileIds: files.map((f) => f.id),
        assigneeId: newHire ? null : assigneeId || null,
        dueDate: dueDate || null,
        newHire,
        asks: newHire ? asks : undefined,
        step: step.trim() || null,
        subtasks: linesOf(checklist),
      })
      setTitle('')
      setChecklist('')
      setDoneMeans('')
      setApproverId('')
      setFiles([])
      setAssigneeId('')
      setDueDate('')
      setAskFor('')
      onAdded(step.trim())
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
          Step
          <input className="input" list={`steps-${packetId}`} value={step} onChange={(e) => setStep(e.target.value)} />
          <datalist id={`steps-${packetId}`}>
            {steps.map((s) => (
              <option key={s} value={s} />
            ))}
          </datalist>
        </label>
        <label className="field">
          Type
          <select className="input" value={typeId} onChange={(e) => setTypeId(e.target.value)}>
            {activeTypes.map((t) => (
              <option key={t.id} value={t.id}>
                {t.name}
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
        <label className="field">
          Approved by
          <select className="input" value={approverId} onChange={(e) => setApproverId(e.target.value)}>
            <option value="">As the type</option>
            {options.assignees.map((p) => (
              <option key={p.id} value={p.id}>
                {personLabel(p)}
              </option>
            ))}
          </select>
        </label>
        <label className="field">
          Done means (optional)
          <input className="input" value={doneMeans} onChange={(e) => setDoneMeans(e.target.value)} placeholder="e.g. VPN login works" />
        </label>
        <label className="field">
          Checklist (optional, one per line)
          <textarea
            className="input"
            rows={2}
            value={checklist}
            onChange={(e) => setChecklist(e.target.value)}
            placeholder={'e.g. Request the VPN token\nInstall the VPN client'}
          />
        </label>
        <UploadButton label="+ Document" onError={setError} onUploaded={(up) => setFiles([...files, ...up])} />
        <Button type="submit" variant="secondary" disabled={!title.trim()}>
          Add task
        </Button>
      </div>
      <FileChips files={files} onRemove={(f) => setFiles(files.filter((x) => x.id !== f.id))} />
    </form>
  )
}

/**
 * ONB-23: describe the tasks in a sentence ("Add Sabre VPN and the Sabre security course"); the AI drafts them with a
 * type, owner and due date, and nothing is added until the coordinator says so.
 */
function DescribeTasks({ packetId, options, onAdded }: { packetId: string; options: OnboardingOptions; onAdded: () => void }) {
  const [text, setText] = useState('')
  const [drafts, setDrafts] = useState<(DraftTask & { keep: boolean })[] | null>(null)
  const [ai, setAi] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const typeName = (id: string | null) => options.types.find((t) => t.id === id)?.name ?? 'Other'
  const person = (id: string | null) => options.assignees.find((p) => p.id === id)

  async function draft() {
    setBusy(true)
    setError(null)
    try {
      const result = await draftTasks(packetId, text)
      setDrafts(result.tasks.map((t) => ({ ...t, keep: true })))
      setAi(result.ai)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not draft tasks')
    } finally {
      setBusy(false)
    }
  }

  async function add() {
    if (!drafts) return
    setBusy(true)
    setError(null)
    try {
      for (const d of drafts.filter((x) => x.keep)) {
        await addTask(packetId, {
          title: d.title,
          description: d.description ?? undefined,
          typeId: d.typeId,
          category: d.typeId ? null : 'OTHER',
          assigneeId: d.assigneeId,
          dueDate: d.dueDate,
          doneMeans: d.doneMeans,
        })
      }
      setDrafts(null)
      setText('')
      onAdded()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not add the tasks')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="stack onb-draft" aria-label="Describe tasks to add">
      <strong>Describe tasks to add</strong>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div className="row">
        <input
          className="input"
          aria-label="Describe the tasks"
          value={text}
          placeholder="e.g. Add Sabre VPN and the Sabre security course, due before joining"
          onChange={(e) => setText(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter' && text.trim()) {
              e.preventDefault()
              void draft()
            }
          }}
        />
        <Button variant="secondary" disabled={busy || !text.trim()} onClick={() => void draft()}>
          Draft tasks
        </Button>
      </div>
      {drafts && drafts.length === 0 && <p className="muted">No tasks found in that; try naming each task.</p>}
      {drafts && drafts.length > 0 && (
        <>
          <span className="muted">{ai ? 'Drafted by the AI. Check them, then add.' : 'Drafted from your words (AI is off). Check them, then add.'}</span>
          <ul className="onb-files" style={{ flexDirection: 'column', alignItems: 'stretch' }}>
            {drafts.map((d, i) => (
              <li key={i}>
                <label className="row" style={{ gap: 'var(--space-2)' }}>
                  <input
                    type="checkbox"
                    checked={d.keep}
                    onChange={(e) => setDrafts(drafts.map((x, j) => (j === i ? { ...x, keep: e.target.checked } : x)))}
                  />
                  <strong>{d.title}</strong>
                  <span className="muted">
                    {typeName(d.typeId)}
                    {person(d.assigneeId) ? ` · ${personLabel(person(d.assigneeId) ?? null)}` : ' · unassigned'}
                    {d.dueDate ? ` · due ${formatDate(d.dueDate)}` : ''}
                  </span>
                </label>
              </li>
            ))}
          </ul>
          <div className="row">
            <Button disabled={busy || !drafts.some((d) => d.keep)} onClick={() => void add()}>
              Add {drafts.filter((d) => d.keep).length} task{drafts.filter((d) => d.keep).length === 1 ? '' : 's'}
            </Button>
            <Button variant="ghost" onClick={() => setDrafts(null)}>
              Discard
            </Button>
          </div>
        </>
      )}
    </div>
  )
}

/** ONB-24: what earlier packets for the same client needed that this one doesn't have yet. */
function Suggestions({ packet, onAdded }: { packet: Packet; onAdded: () => void }) {
  const [items, setItems] = useState<Suggestion[]>([])
  const [error, setError] = useState<string | null>(null)
  const id = packet.summary.id
  const count = packet.tasks.length

  useEffect(() => {
    getSuggestions(id)
      .then((list) => setItems(Array.isArray(list) ? list : []))
      .catch(() => setItems([]))
  }, [id, count])

  if (items.length === 0) return null

  async function add(s: Suggestion) {
    try {
      await addTask(id, {
        title: s.title,
        description: s.description ?? undefined,
        typeId: s.typeId,
        category: s.typeId ? null : 'OTHER',
        doneMeans: s.doneMeans,
      })
      onAdded()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not add the task')
    }
  }

  return (
    <div className="stack onb-draft" aria-label="Suggested tasks">
      <strong>Earlier {packet.summary.clientName} hires also needed</strong>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {items.map((s) => (
        <div key={s.title} className="row" style={{ justifyContent: 'space-between' }}>
          <span>
            {s.title} <span className="muted">· {s.typeName} · in {s.seenIn} of {s.ofPackets} earlier packets</span>
          </span>
          <Button size="sm" variant="secondary" onClick={() => void add(s)}>
            Add
          </Button>
        </div>
      ))}
    </div>
  )
}

/** ONB-22: how ready the new hire is for Day 1, and the super admin's one sign-off. */
function Readiness({ packet, onChange }: { packet: Packet; onChange: (p: Packet) => void }) {
  const r = packet.readiness
  const [error, setError] = useState<string | null>(null)
  if (!r) return null
  return (
    <Card className="stack onb-readiness" aria-label="Day-1 readiness">
      <h2>Day 1</h2>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <ul>
        {r.summary.map((line) => (
          <li key={line}>{line}</li>
        ))}
      </ul>
      {r.signedOffAt ? (
        <p className="onb-invite-ok">
          ✓ Signed off for Day 1 by {personLabel(r.signedOffBy)} on {new Date(r.signedOffAt).toLocaleDateString()}
        </p>
      ) : r.canSignOff ? (
        <div>
          <Button
            onClick={() =>
              void signOff(packet.summary.id)
                .then(onChange)
                .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not sign off'))
            }
          >
            Sign off Day 1
          </Button>
        </div>
      ) : (
        <p className="muted">{r.ready ? 'Ready: an admin signs off Day 1.' : 'An admin signs off Day 1 once every task is done and approved.'}</p>
      )}
    </Card>
  )
}

function DetailsForm({
  packet,
  clients,
  onSaved,
  onClose,
}: {
  packet: Packet
  clients: string[]
  onSaved: (p: Packet) => void
  onClose: () => void
}) {
  const s = packet.summary
  const [name, setName] = useState(s.newHireName)
  const [email, setEmail] = useState(packet.newHireEmail ?? '')
  const [phone, setPhone] = useState(packet.newHirePhone ?? '')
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
          newHirePhone: phone.trim() || null,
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
          Mobile number
          <input className="input" type="tel" value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="+91 98765 43210" />
        </label>
        <label className="field">
          Role
          <input className="input" value={jobTitle} onChange={(e) => setJobTitle(e.target.value)} />
        </label>
        <ClientPicker clients={clients} value={clientName} onChange={setClientName} />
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
  const [notice, setNotice] = useState<string | null>(null)
  const [activeStep, setActiveStep] = useState<string | null>(null)
  const [openTask, setOpenTask] = useState<string | null>(null)
  const [adding, setAdding] = useState(false)

  // ONB-46: what is typed on each task and not saved yet, by task id; kept while other tasks are open.
  const [drafts, setDrafts] = useState<Record<string, TaskDraft>>({})

  const load = useCallback(
    () =>
      Promise.all([getPacket(id), getOptions()])
        .then(([p, o]) => {
          setPacket(p)
          setOptions(o)
        })
        .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load the packet')),
    [id],
  )

  useEffect(() => {
    void load()
  }, [load])

  const unsaved = (packet?.tasks ?? []).some((t) => taskChanges(t, drafts[t.id] ?? {}).dirty)
  useEffect(() => {
    if (!unsaved) return
    const warn = (e: BeforeUnloadEvent) => e.preventDefault()
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [unsaved])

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
  // ONB-26: one step at a time; opens on the first step with work left.
  const groups = groupBySteps(packet.tasks, (t) => t.step)
  const firstOpen = groups.find((g) => g.items.some((t) => !isFinished(t.status)))?.step ?? groups[0]?.step ?? ''
  const step = activeStep && groups.some((g) => g.step === activeStep) ? activeStep : firstOpen
  const shown = groups.find((g) => g.step === step)?.items ?? []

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
              <Button
                variant="secondary"
                onClick={() => {
                  if (!window.confirm('Email every task owner their open tasks for this new hire, from your Gmail?')) return
                  void emailOwners(id)
                    .then((r) => setNotice(ownerEmailNotice(r)))
                    .catch((e: Error) => setError(e.message))
                }}
              >
                ✉️ Remind all task owners
              </Button>
              <Button variant="secondary" onClick={() => setEditing(!editing)}>
                Edit details
              </Button>
              <MovePacketButton packet={packet} onClosed={() => void load()} />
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
      <MovedNotice packet={packet} onReopened={() => void load()} onError={setError} />
      {notice && (
        <div role="status" className="alert alert-info">
          {notice}
          {notice.includes('Connect Google') && (
            <>
              {' '}
              <a className="btn btn-secondary btn-sm" href={connectGoogleUrl(window.location.pathname)}>
                Connect Google
              </a>
            </>
          )}
        </div>
      )}
      <Card>
        <div className="stack">
          <div className="onb-hire-header">
            <span>
              Joining: <strong>{formatDate(s.joiningDate)}</strong>
            </span>
            {packet.workEmail ? (
              <span title={packet.newHireEmail ? `Personal email: ${packet.newHireEmail}` : undefined}>
                {packet.workEmail.email} <span className="muted">(signs in with this)</span>
              </span>
            ) : (
              packet.newHireEmail && <span>{packet.newHireEmail}</span>
            )}
            {packet.newHirePhone && <a href={`tel:${packet.newHirePhone.replace(/[^+0-9]/g, '')}`}>{packet.newHirePhone}</a>}
            {s.name && s.name !== s.newHireName && <span>Packet: {s.name}</span>}
            <span>Template: {s.templateName ?? '—'}</span>
            <span>Started by {personLabel(s.createdBy)}</span>
            <Badge tone={packet.moved ? 'neutral' : s.status === 'CANCELLED' ? 'danger' : s.status === 'COMPLETED' ? 'primary' : 'neutral'}>{s.statusLabel}</Badge>
          </div>
          <Progress done={s.done} total={s.total} />
          {editing && (
            <DetailsForm
              packet={packet}
              clients={options.clients ?? []}
              onSaved={(p) => {
                setPacket(p)
                setEditing(false)
              }}
              onClose={() => setEditing(false)}
            />
          )}
        </div>
      </Card>
      <PacketDashboard packet={packet} />
      {!locked && <Readiness packet={packet} onChange={setPacket} />}
      {!locked && <Invite packet={packet} onChange={setPacket} />}
      <Card>
        <h2>Tasks</h2>
        <p className="muted">
          Assigned people see their tasks under My onboarding tasks and mark them done there. Tasks for the new hire
          are done in their own portal.
        </p>
        {!locked && !packet.tasks.some((t) => t.induction) && (
          <div className="onb-induction-offer">
            <span>
              <strong>No induction program yet.</strong> Add live sessions on agentic engineering, great pull requests,
              the tech stack, the client, the domain and the architecture, with a quiz and an exercise each.
            </span>
            <Button
              size="sm"
              variant="secondary"
              onClick={() =>
                void addInduction(s.id)
                  .then(() => {
                    load()
                    setActiveStep('Induction program')
                  })
                  .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not add the induction'))
              }
            >
              + Add induction program
            </Button>
          </div>
        )}
        <StepTabs
          label="Onboarding steps"
          steps={groups.map((g) => ({
            step: g.step,
            done: g.items.filter((t) => isFinished(t.status)).length,
            total: g.items.length,
          }))}
          active={step}
          onChange={setActiveStep}
        >
          <div className="onb-step-head">
            <strong>{step}</strong>
            <span className="muted">
              {shown.filter((t) => isFinished(t.status)).length} of {shown.length} done · click a task to open it
            </span>
          </div>
          {shown.length === 0 && <p className="muted">No tasks in this step yet.</p>}
          {shown.map((task, i) => (
            <div key={task.id} className={`onb-task-row-wrap${openTask === task.id ? ' open' : ''}`}>
              <button
                type="button"
                className="onb-task-row"
                aria-expanded={openTask === task.id}
                onClick={() => {
                  setOpenTask(openTask === task.id ? null : task.id)
                  // Stay on this step, so finishing its last task doesn't jump away before you see it saved.
                  setActiveStep(step)
                }}
              >
                <span className="onb-task-row-title">
                  {isFinished(task.status) ? '✅' : task.overdue ? '⏰' : '⬜'} {i + 1}. {task.title}
                </span>
                <span className="onb-task-row-meta">
                  {taskChanges(task, drafts[task.id] ?? {}).dirty ? 'Not saved · ' : ''}
                  {task.newHire ? 'New hire' : task.assignee ? personLabel(task.assignee) : 'No owner'}
                  {task.dueDate ? ` · due ${new Date(task.dueDate).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })}` : ''}
                  {(task.links?.length ?? 0) + task.work.files.length > 0
                    ? ` · 📎 ${(task.links?.length ?? 0) + task.work.files.length}`
                    : ''}
                </span>
                <span className={`onb-task-row-status${task.overdue ? ' overdue' : ''}`}>{task.statusLabel}</span>
              </button>
              {openTask === task.id && (
                <TaskCard
                  key={task.id}
                  packetId={s.id}
                  task={task}
                  index={i}
                  options={options}
                  locked={locked}
                  newHireName={s.newHireName}
                  newHireEmail={packet.newHireEmail}
                  workEmail={packet.workEmail?.email ?? null}
                  draft={drafts[task.id] ?? {}}
                  onDraft={(draft) => setDrafts((all) => ({ ...all, [task.id]: draft }))}
                  onChanged={load}
                  onError={setError}
                  onNotice={setNotice}
                />
              )}
            </div>
          ))}
          <datalist id={`packet-steps-${s.id}`}>
            {groups.map((g) => (
              <option key={g.step} value={g.step} />
            ))}
          </datalist>
        </StepTabs>
        {!locked && !adding && (
          <div>
            <Button variant="secondary" onClick={() => setAdding(true)}>
              + Add tasks to {step}
            </Button>
          </div>
        )}
        {!locked && adding && (
          <div className="row" style={{ justifyContent: 'flex-end' }}>
            <Button size="sm" variant="ghost" onClick={() => setAdding(false)}>
              Close adding tasks
            </Button>
          </div>
        )}
        {!locked && adding && <Suggestions packet={packet} onAdded={load} />}
        {!locked && adding && <DescribeTasks packetId={s.id} options={options} onAdded={load} />}
        {!locked && adding && (
          <AddTaskForm
            key={step}
            packetId={s.id}
            options={options}
            steps={groups.map((g) => g.step)}
            step={step}
            onAdded={(added) => {
              if (added) setActiveStep(added)
              load()
            }}
          />
        )}
      </Card>
    </div>
  )
}
