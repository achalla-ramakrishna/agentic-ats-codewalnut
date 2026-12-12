import { useCallback, useEffect, useState, type FormEvent } from 'react'
import {
  createTemplate,
  getOptions,
  getTemplate,
  listTemplates,
  offsetLabel,
  personLabel,
  updateTemplate,
  type Category,
  type OnboardingOptions,
  type Template,
  type TemplateSummary,
} from '../api/onboarding'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import './Onboarding.css'

interface DraftTask {
  key: string
  title: string
  description: string
  category: Category
  defaultAssigneeId: string
  dueOffsetDays: string
}

let nextKey = 0
const newKey = () => `t${++nextKey}`

const blankTask = (): DraftTask => ({ key: newKey(), title: '', description: '', category: 'OTHER', defaultAssigneeId: '', dueOffsetDays: '' })

function toDraft(template: Template | null): { name: string; description: string; active: boolean; tasks: DraftTask[] } {
  if (!template) return { name: '', description: '', active: true, tasks: [blankTask()] }
  return {
    name: template.name,
    description: template.description ?? '',
    active: template.active,
    tasks: template.tasks.map((t) => ({
      key: newKey(),
      title: t.title,
      description: t.description ?? '',
      category: t.category,
      defaultAssigneeId: t.defaultAssignee?.id ?? '',
      dueOffsetDays: t.dueOffsetDays === null ? '' : String(t.dueOffsetDays),
    })),
  }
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
  const initial = toDraft(template)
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
        category: t.category,
        defaultAssigneeId: t.defaultAssigneeId || null,
        dueOffsetDays: t.dueOffsetDays === '' ? null : Number(t.dueOffsetDays),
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
                Kind
                <select className="input" value={task.category} onChange={(e) => change(task.key, { category: e.target.value as Category })}>
                  {options.categories.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.label}
                    </option>
                  ))}
                </select>
              </label>
              <label className="field">
                Usually done by
                <select className="input" value={task.defaultAssigneeId} onChange={(e) => change(task.key, { defaultAssigneeId: e.target.value })}>
                  <option value="">Assign per hire</option>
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
          <Button variant="secondary" onClick={() => setTasks([...tasks, blankTask()])}>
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
