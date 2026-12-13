import { useCallback, useEffect, useState, type FormEvent } from 'react'
import {
  createTemplate,
  getOptions,
  ASK_TYPE_LABEL,
  getTemplate,
  groupBySteps,
  listTemplates,
  NEW_HIRE,
  NEW_HIRE_DOCUMENTS,
  offsetLabel,
  personLabel,
  sessionDescription,
  templateFileUrl,
  updateTemplate,
  type ApprovalLevel,
  type AskInput,
  type AskType,
  type OnboardingOptions,
  type PlanTask,
  type TaskFile,
  type TaskType,
  type Template,
  type TemplateSummary,
} from '../api/onboarding'
import { FileChips, UploadButton } from '../components/OnboardingWork'
import { PlanBuilder } from '../components/PlanBuilder'
import { linesOf, StepTabs } from '../components/Steps'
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
  /** ONB-26: the step (tab) the task sits in. */
  step: string
  /** ONB-27: the checklist, one item per line; for the Induction Program, its sessions. */
  subtasks: string
  /** ONB-29: the Induction Program. */
  induction: boolean
  /** ONB-37: recording the new hire's company email finishes this task. */
  workEmail: boolean
  /** ONB-36: the Induction Program's sessions, each with what it covers and its materials. */
  sessions: DraftSession[]
}

interface DraftSession {
  key: string
  title: string
  description: string
  files: TaskFile[]
}

/** ONB-29: the sessions a new Induction Program starts with. */
const INDUCTION_SESSIONS = [
  'Agentic engineering',
  'Great pull requests',
  'Tech stack training',
  'Client induction',
  'Domain training',
  'Project architecture',
]

let nextKey = 0
const newKey = () => `t${++nextKey}`

const draftSession = (title = '', description = '', files: TaskFile[] = []): DraftSession => ({
  key: newKey(),
  title,
  description,
  files,
})

const blankTask = (typeId = '', step = ''): DraftTask => ({
  key: newKey(),
  step,
  subtasks: '',
  induction: false,
  workEmail: false,
  sessions: [],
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
  if (!template) return { name: '', description: '', active: true, tasks: [blankTask(firstType, 'Paperwork')] }
  return {
    name: template.name,
    description: template.description ?? '',
    active: template.active,
    tasks: template.tasks.map((t) => ({
      key: newKey(),
      step: t.step ?? '',
      subtasks: (t.subtasks ?? []).join('\n'),
      induction: t.induction ?? false,
      workEmail: t.workEmail ?? false,
      sessions: t.induction
        ? (t.sessions && t.sessions.length > 0
            ? t.sessions.map((s) => draftSession(s.title, s.description ?? '', s.files))
            : (t.subtasks ?? []).map((title) => draftSession(title)))
        : [],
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
  const [planning, setPlanning] = useState(false)
  // ONB-26: one step at a time.
  const groups = groupBySteps(tasks, (t) => t.step.trim())
  const [chosenStep, setChosenStep] = useState<string | null>(null)
  const step = chosenStep && groups.some((g) => g.step === chosenStep) ? chosenStep : (groups[0]?.step ?? '')
  const shown = groups.find((g) => g.step === step)?.items ?? []

  const change = (key: string, patch: Partial<DraftTask>) => {
    setTasks(tasks.map((t) => (t.key === key ? { ...t, ...patch } : t)))
    if (patch.step !== undefined && patch.step.trim()) setChosenStep(patch.step.trim())
  }
  /** Swaps a task with the one before or after it in the same step. */
  const move = (task: DraftTask, by: number) => {
    const inStep = shown.indexOf(task)
    const other = shown[inStep + by]
    if (!other) return
    const next = [...tasks]
    const a = next.indexOf(task)
    const b = next.indexOf(other)
    next[a] = other
    next[b] = task
    setTasks(next)
  }
  function addTask(toStep: string) {
    setTasks([...tasks, blankTask(firstType, toStep)])
    setChosenStep(toStep || null)
  }
  function newStep() {
    const name = window.prompt('Name of the new step, e.g. "Domain"')?.trim()
    if (name) addTask(name)
  }
  function addPlan(all: PlanTask[]) {
    // ONB-36: learning goes into the Induction program as sessions; the rest becomes tasks.
    const sessions = all.filter((p) => p.session)
    const planned = all.filter((p) => !p.session)
    let next = tasks
    if (sessions.length > 0) {
      const induction = next.find((t) => t.induction) ?? {
        ...blankTask(firstType, 'Induction program'),
        title: 'Induction program',
        description: 'Live sessions with trainers before Day 1, each with materials, the recording, a quiz and an exercise.',
        induction: true,
      }
      const replaced = new Set(sessions.map((p) => p.replaces?.toLowerCase()).filter(Boolean))
      let list = induction.sessions.filter((s) => !replaced.has(s.title.toLowerCase()))
      for (const p of sessions) {
        const same = list.find((s) => s.title.toLowerCase() === p.title.toLowerCase())
        if (same) list = list.map((s) => (s === same ? { ...s, description: sessionDescription(p) } : s))
        else list = [...list, draftSession(p.title, sessionDescription(p))]
      }
      const updated = { ...induction, sessions: list }
      next = next.includes(induction) ? next.map((t) => (t === induction ? updated : t)) : [...next, updated]
    }
    const added = planned.map((p) => ({
      ...blankTask(p.typeId ?? firstType, p.step ?? 'Readiness'),
      title: p.title,
      description: p.description ?? '',
      doneMeans: p.doneMeans ?? '',
      defaultAssigneeId: p.newHire ? NEW_HIRE : '',
      dueOffsetDays: p.dueOffsetDays == null ? '' : String(p.dueOffsetDays),
      subtasks: p.subtasks.join('\n'),
    }))
    // An untouched blank task from a new template makes way for the plan.
    const kept = next.filter((t) => t.title.trim() || t.description.trim())
    setTasks([...kept, ...added])
    setChosenStep(sessions.length > 0 ? 'Induction program' : (added[0]?.step ?? null))
    setPlanning(false)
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
        step: t.step.trim() || null,
        subtasks: t.induction ? t.sessions.map((s) => s.title.trim()).filter(Boolean) : linesOf(t.subtasks),
        induction: t.induction && t.defaultAssigneeId !== NEW_HIRE,
        workEmail: t.workEmail && !t.induction && t.defaultAssigneeId !== NEW_HIRE,
        sessions:
          t.induction && t.defaultAssigneeId !== NEW_HIRE
            ? t.sessions
                .filter((s) => s.title.trim())
                .map((s) => ({ title: s.title.trim(), description: s.description.trim() || null, fileIds: s.files.map((f) => f.id) }))
            : undefined,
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
        <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
          <h3 style={{ margin: 0 }}>Tasks</h3>
          {!planning && (
            <Button variant="secondary" onClick={() => setPlanning(true)}>
              ✨ Build a readiness plan with AI
            </Button>
          )}
        </div>
        <p className="muted">
          Packets copy these tasks when they start. Changing the template later doesn’t change packets already started.
          Steps show as tabs, in the order of their first task.
        </p>
        {planning && (
          <PlanBuilder clients={options.clients ?? []} addLabel="Add" onAdd={addPlan} onClose={() => setPlanning(false)} />
        )}
        <StepTabs
          label="Template steps"
          steps={groups.map((g) => ({ step: g.step, total: g.items.length }))}
          active={step}
          onChange={setChosenStep}
        >
          {shown.map((task, index) => (
            <div key={task.key} className="onb-template-task stack">
              <div className="onb-grid">
                <label className="field">
                  Task {index + 1}
                  <input className="input" value={task.title} onChange={(e) => change(task.key, { title: e.target.value })} required />
                </label>
                <label className="field">
                  Step
                  <input
                    className="input"
                    list="template-steps"
                    value={task.step}
                    onChange={(e) => change(task.key, { step: e.target.value })}
                    placeholder="e.g. Agentic engineering"
                  />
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
              {task.defaultAssigneeId !== NEW_HIRE && (
                <label className="row" style={{ gap: 'var(--space-2)' }}>
                  <input
                    type="checkbox"
                    checked={task.induction}
                    onChange={(e) =>
                      change(task.key, {
                        induction: e.target.checked,
                        sessions:
                          e.target.checked && task.sessions.length === 0
                            ? INDUCTION_SESSIONS.map((title) => draftSession(title))
                            : task.sessions,
                      })
                    }
                  />
                  <span>
                    <strong>Induction program</strong>{' '}
                    <span className="muted">
                      · each session below is run live with a trainer, Meet invite, materials, recording, quiz and
                      exercise
                    </span>
                  </span>
                </label>
              )}
              {task.defaultAssigneeId !== NEW_HIRE && !task.induction && (
                <label className="row" style={{ gap: 'var(--space-2)' }}>
                  <input
                    type="checkbox"
                    checked={task.workEmail}
                    onChange={(e) => change(task.key, { workEmail: e.target.checked })}
                  />
                  <span>
                    <strong>Creates the company email</strong>{' '}
                    <span className="muted">
                      · its owner adds the new address to the packet; the new hire signs in with it from then on
                    </span>
                  </span>
                </label>
              )}
              {task.induction ? (
                <SessionsEditor
                  sessions={task.sessions}
                  fileUrl={(f) =>
                    template && template.tasks.some((t) => t.sessions?.some((s) => s.files.some((x) => x.id === f.id)))
                      ? templateFileUrl(template.id, f.id)
                      : null
                  }
                  onError={setError}
                  onChange={(sessions) => change(task.key, { sessions })}
                />
              ) : (
                <label className="field">
                  Checklist (optional, one item per line)
                  <textarea
                    className="input"
                    rows={Math.min(8, Math.max(2, task.subtasks.split('\n').length))}
                    value={task.subtasks}
                    onChange={(e) => change(task.key, { subtasks: e.target.value })}
                    placeholder={'e.g. Install Claude Code\nRaise a practice PR'}
                  />
                </label>
              )}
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
                <Button size="sm" variant="ghost" disabled={index === 0} onClick={() => move(task, -1)}>
                  ↑ Up
                </Button>
                <Button size="sm" variant="ghost" disabled={index === shown.length - 1} onClick={() => move(task, 1)}>
                  ↓ Down
                </Button>
                <Button size="sm" variant="ghost" disabled={tasks.length === 1} onClick={() => setTasks(tasks.filter((t) => t.key !== task.key))}>
                  Remove
                </Button>
              </div>
            </div>
          ))}
          <div className="row">
            <Button variant="secondary" onClick={() => addTask(step)}>
              + Add a task to {step || 'this step'}
            </Button>
            <Button variant="ghost" onClick={newStep}>
              + New step
            </Button>
          </div>
        </StepTabs>
        <datalist id="template-steps">
          {groups.map((g) => (
            <option key={g.step} value={g.step} />
          ))}
        </datalist>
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

/**
 * ONB-36: the Induction program's sessions in a template: each with what it covers and the materials (slides, docs,
 * exercises) every new hire gets in their portal. Trainers, times, quizzes and exercises are set per hire.
 */
function SessionsEditor({
  sessions,
  fileUrl,
  onError,
  onChange,
}: {
  sessions: DraftSession[]
  fileUrl: (f: TaskFile) => string | null
  onError: (message: string) => void
  onChange: (sessions: DraftSession[]) => void
}) {
  const update = (key: string, patch: Partial<DraftSession>) =>
    onChange(sessions.map((s) => (s.key === key ? { ...s, ...patch } : s)))
  const move = (index: number, by: number) => {
    const next = [...sessions]
    const [moved] = next.splice(index, 1)
    next.splice(index + by, 0, moved)
    onChange(next)
  }
  return (
    <div className="stack" style={{ gap: 'var(--space-2)' }}>
      <span className="muted">
        Sessions. Add what each covers and the materials every new hire gets; trainers and times are set per hire.
      </span>
      {sessions.map((s, i) => (
        <fieldset key={s.key} className="onb-template-session stack">
          <legend className="muted">Session {i + 1}</legend>
          <input
            className="input"
            aria-label={`Session ${i + 1} title`}
            value={s.title}
            onChange={(e) => update(s.key, { title: e.target.value })}
            placeholder="e.g. Client induction"
          />
          <textarea
            className="input"
            aria-label={`What ${s.title || `session ${i + 1}`} covers`}
            rows={2}
            value={s.description}
            onChange={(e) => update(s.key, { description: e.target.value })}
            placeholder="What it covers"
          />
          <FileChips files={s.files} urlFor={fileUrl} onRemove={(f) => update(s.key, { files: s.files.filter((x) => x.id !== f.id) })} />
          <div className="row" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
            <UploadButton
              label="+ Add material"
              onError={onError}
              onUploaded={(files) => update(s.key, { files: [...s.files, ...files] })}
            />
            <Button size="sm" variant="ghost" disabled={i === 0} onClick={() => move(i, -1)}>
              ↑
            </Button>
            <Button size="sm" variant="ghost" disabled={i === sessions.length - 1} onClick={() => move(i, 1)}>
              ↓
            </Button>
            <Button size="sm" variant="ghost" onClick={() => onChange(sessions.filter((x) => x.key !== s.key))}>
              Remove
            </Button>
          </div>
        </fieldset>
      ))}
      <div>
        <Button size="sm" variant="secondary" onClick={() => onChange([...sessions, draftSession()])}>
          + Add a session
        </Button>
      </div>
    </div>
  )
}
