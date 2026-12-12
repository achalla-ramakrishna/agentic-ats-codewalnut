import { useCallback, useEffect, useState, type FormEvent } from 'react'
import {
  createTemplate,
  getOptions,
  ASK_TYPE_LABEL,
  getTemplate,
  listTemplates,
  NEW_HIRE,
  NEW_HIRE_DOCUMENTS,
  offsetLabel,
  personLabel,
  templateFileUrl,
  updateTemplate,
  type ApprovalLevel,
  type AskInput,
  type AskType,
  type OnboardingOptions,
  type TaskFile,
  type TaskType,
  type Template,
  type TemplateSummary,
} from '../api/onboarding'
import { FileChips, UploadButton } from '../components/OnboardingWork'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import './Onboarding.css'

interface DraftTask {
  key: string
  title: string
  description: string
  typeId: string
  doneMeans: string
  /** '' = the type's approval level. */
  approvalLevel: ApprovalLevel | ''
  /** '' = the type's approver. */
  approverId: string
  files: TaskFile[]
  /** A person's id, '' for "assign per hire", or NEW_HIRE for the new hire's own portal. */
  defaultAssigneeId: string
  dueOffsetDays: string
  asks: AskInput[]
}

let nextKey = 0
const newKey = () => `t${++nextKey}`

const blankTask = (typeId = ''): DraftTask => ({
  key: newKey(),
  title: '',
  description: '',
  typeId,
  doneMeans: '',
  approvalLevel: '',
  approverId: '',
  files: [],
  defaultAssigneeId: '',
  dueOffsetDays: '',
  asks: [],
})

function toDraft(
  template: Template | null,
  firstType: string,
): { name: string; description: string; active: boolean; tasks: DraftTask[] } {
  if (!template) return { name: '', description: '', active: true, tasks: [blankTask(firstType)] }
  return {
    name: template.name,
    description: template.description ?? '',
    active: template.active,
    tasks: template.tasks.map((t) => ({
      key: newKey(),
      title: t.title,
      description: t.description ?? '',
      typeId: t.typeId ?? '',
      doneMeans: t.doneMeans ?? '',
      approvalLevel: t.approvalLevel ?? '',
      approverId: t.approver?.id ?? '',
      files: t.files,
      defaultAssigneeId: t.newHire ? NEW_HIRE : (t.defaultAssignee?.id ?? ''),
      dueOffsetDays: t.dueOffsetDays === null ? '' : String(t.dueOffsetDays),
      asks: t.asks.map((a) => ({
        key: a.key,
        label: a.label,
        hint: a.hint,
        type: a.type,
        documentKind: a.documentKind,
        required: a.required,
      })),
    })),
  }
}

/**
 * ONB-11: what a task done by the new hire asks for. No form is shown to them: they upload a document or write in
 * their own words, and the assistant fills these in for them to check. ID numbers are only ever asked as documents.
 */
function AsksEditor({ asks, onChange }: { asks: AskInput[]; onChange: (asks: AskInput[]) => void }) {
  const set = (index: number, patch: Partial<AskInput>) => onChange(asks.map((a, i) => (i === index ? { ...a, ...patch } : a)))
  return (
    <div className="onb-asks stack" aria-label="What to ask the new hire for">
      <strong>What to ask the new hire for</strong>
      <span className="muted">
        They see no form: they upload a document or write in their own words, and we fill these in for them to check.
        Ask for Aadhaar, PAN and bank details as documents, never as numbers.
      </span>
      {asks.map((a, index) => (
        <div key={index} className="row onb-ask-row">
          <input
            className="input"
            aria-label={`Item ${index + 1}`}
            value={a.label}
            placeholder="e.g. Emergency contact"
            onChange={(e) => set(index, { label: e.target.value })}
          />
          <select
            className="input onb-input-sm"
            aria-label={`Kind of item ${index + 1}`}
            value={a.type}
            onChange={(e) => {
              const type = e.target.value as AskType
              set(index, { type, documentKind: type === 'DOCUMENT' ? (a.documentKind ?? 'OTHER') : null })
            }}
          >
            {(Object.keys(ASK_TYPE_LABEL) as AskType[]).map((t) => (
              <option key={t} value={t}>
                {ASK_TYPE_LABEL[t]}
              </option>
            ))}
          </select>
          {a.type === 'DOCUMENT' && (
            <select
              className="input onb-input-sm"
              aria-label={`Document for item ${index + 1}`}
              value={a.documentKind ?? 'OTHER'}
              onChange={(e) => set(index, { documentKind: e.target.value })}
            >
              {NEW_HIRE_DOCUMENTS.map((d) => (
                <option key={d.kind} value={d.kind}>
                  {d.label}
                </option>
              ))}
            </select>
          )}
          <label className="row" style={{ gap: 4 }}>
            <input type="checkbox" checked={a.required !== false} onChange={(e) => set(index, { required: e.target.checked })} />
            Needed
          </label>
          <Button size="sm" variant="ghost" onClick={() => onChange(asks.filter((_, i) => i !== index))}>
            Remove
          </Button>
        </div>
      ))}
      <div>
        <Button size="sm" variant="secondary" onClick={() => onChange([...asks, { label: '', type: 'TEXT', required: true }])}>
          + Add an item
        </Button>
      </div>
    </div>
  )
}

/**
 * ONB-20: what "done" means, which the AI checks when the task is marked done, and how much approval it needs. The
 * type sets the approval; a task can ask for more or less, or name a different approver.
 */
function TaskApproval({
  task,
  types,
  options,
  onChange,
}: {
  task: DraftTask
  types: TaskType[]
  options: OnboardingOptions
  onChange: (patch: Partial<DraftTask>) => void
}) {
  const type = types.find((t) => t.id === task.typeId)
  const typeApprover = type?.approver ? personLabel(type.approver) : 'an admin'
  return (
    <div className="onb-grid">
      <label className="field">
        What “done” means
        <textarea
          className="input"
          rows={3}
          value={task.doneMeans}
          placeholder={'One check per line, e.g.\nLaptop serial number recorded\nCharger handed over'}
          onChange={(e) => onChange({ doneMeans: e.target.value })}
        />
        <span className="muted">The AI checks each line against the note and files when the task is marked done.</span>
      </label>
      <label className="field">
        Approval
        <select className="input" value={task.approvalLevel} onChange={(e) => onChange({ approvalLevel: e.target.value as ApprovalLevel | '' })}>
          <option value="">As the type: {type?.approvalLabel ?? '—'}</option>
          {options.approvalLevels.map((l) => (
            <option key={l.id} value={l.id}>
              {l.label}
            </option>
          ))}
        </select>
      </label>
      <label className="field">
        Approver
        <select className="input" value={task.approverId} onChange={(e) => onChange({ approverId: e.target.value })}>
          <option value="">As the type: {typeApprover}</option>
          {options.assignees.map((p) => (
            <option key={p.id} value={p.id}>
              {personLabel(p)}
            </option>
          ))}
        </select>
      </label>
    </div>
  )
}

/** ONB-01, ONB-02: a template's tasks, who usually does each, and when it falls due relative to joining. */
function TemplateEditor({
  template,
  options,
  onSaved,
  onClose,
}: {
  template: Template | null
  options: OnboardingOptions
  onSaved: (t: Template) => void
  onClose: () => void
}) {
  const types = options.types
  const firstType = types.find((t) => t.active)?.id ?? ''
  const initial = toDraft(template, firstType)
  const [name, setName] = useState(initial.name)
  const [description, setDescription] = useState(initial.description)
  const [active, setActive] = useState(initial.active)
  const [tasks, setTasks] = useState<DraftTask[]>(initial.tasks)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  const change = (key: string, patch: Partial<DraftTask>) => setTasks(tasks.map((t) => (t.key === key ? { ...t, ...patch } : t)))
  const move = (index: number, by: number) => {
    const next = [...tasks]
    const [item] = next.splice(index, 1)
    next.splice(index + by, 0, item)
    setTasks(next)
  }

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    setSaving(true)
    const input = {
      name,
      description: description || null,
      active,
      tasks: tasks.map((t) => ({
        title: t.title,
        description: t.description || null,
        typeId: t.typeId || null,
        doneMeans: t.doneMeans || null,
        approvalLevel: t.approvalLevel || null,
        approverId: t.approverId || null,
        fileIds: t.files.map((f) => f.id),
        defaultAssigneeId: t.defaultAssigneeId === NEW_HIRE ? null : t.defaultAssigneeId || null,
        dueOffsetDays: t.dueOffsetDays === '' ? null : Number(t.dueOffsetDays),
        newHire: t.defaultAssigneeId === NEW_HIRE,
        asks: t.defaultAssigneeId === NEW_HIRE ? t.asks.filter((a) => a.label.trim()) : [],
      })),
    }
    try {
      onSaved(template ? await updateTemplate(template.id, input) : await createTemplate(input))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save the template')
    } finally {
      setSaving(false)
    }
  }

  return (
    <Card>
      <form className="stack" onSubmit={onSubmit} aria-label="Edit template">
        <h2>{template ? `Edit ${template.name}` : 'New template'}</h2>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        <div className="onb-grid">
          <label className="field">
            Name
            <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Java engineer for Sabre" required />
          </label>
          <label className="field">
            Who it is for
            <input className="input" value={description} onChange={(e) => setDescription(e.target.value)} />
          </label>
        </div>
        {template && (
          <label className="row" style={{ gap: 4 }}>
            <input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} />
            Active (archived templates can’t start new packets)
          </label>
        )}
        <h3>Tasks</h3>
        <p className="muted">Packets copy these tasks when they start. Changing the template later doesn’t change packets already started.</p>
        {tasks.map((task, index) => (
          <div key={task.key} className="onb-template-task stack">
            <div className="onb-grid">
              <label className="field">
                Task {index + 1}
                <input className="input" value={task.title} onChange={(e) => change(task.key, { title: e.target.value })} required />
              </label>
              <label className="field">
                Type
                <select className="input" value={task.typeId} onChange={(e) => change(task.key, { typeId: e.target.value })} required>
                  {types
                    .filter((t) => t.active || t.id === task.typeId)
                    .map((t) => (
                      <option key={t.id} value={t.id}>
                        {t.name}
                      </option>
                    ))}
                </select>
              </label>
              <label className="field">
                Usually done by
                <select className="input" value={task.defaultAssigneeId} onChange={(e) => change(task.key, { defaultAssigneeId: e.target.value })}>
                  <option value="">Assign per hire</option>
                  <option value={NEW_HIRE}>The new hire (in their portal)</option>
                  {options.assignees.map((p) => (
                    <option key={p.id} value={p.id}>
                      {personLabel(p)}
                    </option>
                  ))}
                </select>
              </label>
              <label className="field">
                Due (days from joining)
                <input
                  className="input"
                  type="number"
                  min={-365}
                  max={365}
                  value={task.dueOffsetDays}
                  onChange={(e) => change(task.key, { dueOffsetDays: e.target.value })}
                  placeholder="-5 = 5 days before"
                />
                <span className="muted">{offsetLabel(task.dueOffsetDays === '' ? null : Number(task.dueOffsetDays))}</span>
              </label>
            </div>
            <label className="field">
              What to do
              <input className="input" value={task.description} onChange={(e) => change(task.key, { description: e.target.value })} />
            </label>
            {task.defaultAssigneeId === NEW_HIRE && (
              <AsksEditor asks={task.asks} onChange={(asks) => change(task.key, { asks })} />
            )}
            <TaskApproval task={task} types={types} options={options} onChange={(patch) => change(task.key, patch)} />
            <div className="stack" style={{ gap: 'var(--space-2)' }}>
              <span className="muted">Forms and policies for this task (the owner can open them)</span>
              <FileChips
                files={task.files}
                urlFor={(f) => (template && template.tasks.some((t) => t.files.some((x) => x.id === f.id)) ? templateFileUrl(template.id, f.id) : null)}
                onRemove={(f) => change(task.key, { files: task.files.filter((x) => x.id !== f.id) })}
              />
              <div>
                <UploadButton
                  label="+ Attach a file"
                  onError={setError}
                  onUploaded={(files) => change(task.key, { files: [...task.files, ...files] })}
                />
              </div>
            </div>
            <div className="row">
              <Button size="sm" variant="ghost" disabled={index === 0} onClick={() => move(index, -1)}>
                ↑ Up
              </Button>
              <Button size="sm" variant="ghost" disabled={index === tasks.length - 1} onClick={() => move(index, 1)}>
                ↓ Down
              </Button>
              <Button size="sm" variant="ghost" disabled={tasks.length === 1} onClick={() => setTasks(tasks.filter((t) => t.key !== task.key))}>
                Remove
              </Button>
            </div>
          </div>
        ))}
        <div>
          <Button variant="secondary" onClick={() => setTasks([...tasks, blankTask(firstType)])}>
            + Add task
          </Button>
        </div>
        <div className="row">
          <Button type="submit" disabled={saving || !name.trim()}>
            Save template
          </Button>
          <Button variant="ghost" onClick={onClose}>
            Close
          </Button>
        </div>
      </form>
    </Card>
  )
}

export function OnboardingTemplatesPage() {
  const [templates, setTemplates] = useState<TemplateSummary[] | null>(null)
  const [options, setOptions] = useState<OnboardingOptions | null>(null)
  const [editing, setEditing] = useState<{ template: Template | null } | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    Promise.all([listTemplates(), getOptions()])
      .then(([t, o]) => {
        setTemplates(t)
        setOptions(o)
      })
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load templates'))
  }, [])

  useEffect(load, [load])

  async function open(id: string) {
    try {
      setEditing({ template: await getTemplate(id) })
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not open the template')
    }
  }

  return (
    <div className="stack">
      <PageHeader
        title="Onboarding templates"
        description="Similar hires reuse the same plan. Each template is a list of tasks; a packet copies them for one new hire."
        actions={
          <Button onClick={() => setEditing({ template: null })} disabled={!options}>
            New template
          </Button>
        }
      />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {editing && options && (
        <TemplateEditor
          key={editing.template?.id ?? 'new'}
          template={editing.template}
          options={options}
          onSaved={(t) => {
            setEditing({ template: t })
            load()
          }}
          onClose={() => setEditing(null)}
        />
      )}
      <Card>
        {!templates && !error && <p className="muted">Loading…</p>}
        {templates && (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Template</th>
                  <th>Tasks</th>
                  <th>Status</th>
                  <th>
                    <span className="visually-hidden">Actions</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {templates.map((t) => (
                  <tr key={t.id}>
                    <td>
                      <div className="onb-task-title">{t.name}</div>
                      {t.description && <div className="muted">{t.description}</div>}
                    </td>
                    <td>{t.taskCount}</td>
                    <td>{t.active ? <Badge tone="primary">Active</Badge> : <Badge>Archived</Badge>}</td>
                    <td>
                      <Button size="sm" variant="secondary" onClick={() => void open(t.id)}>
                        Edit
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>
    </div>
  )
}
