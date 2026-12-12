import { useCallback, useEffect, useState } from 'react'
import {
  createType,
  getOptions,
  personLabel,
  updateType,
  type ApprovalLevel,
  type Category,
  type OnboardingOptions,
  type SaveTaskType,
  type TaskType,
} from '../api/onboarding'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import './Onboarding.css'

const LEVEL_HINT: Record<ApprovalLevel, string> = {
  NONE: 'Done is done.',
  AI_CHECKED: 'Approved automatically when every check passes; you can undo it for 24 hours.',
  HUMAN: 'A person approves, with the AI’s checks in front of them.',
}

function toInput(t: TaskType | null): SaveTaskType {
  return t
    ? {
        name: t.name,
        kind: t.kind,
        approvalLevel: t.approvalLevel,
        approverId: t.approver?.id ?? null,
        backupApproverId: t.backupApprover?.id ?? null,
        active: t.active,
      }
    : { name: '', kind: 'OTHER', approvalLevel: 'AI_CHECKED', approverId: null, backupApproverId: null, active: true }
}

function TypeEditor({
  type,
  options,
  onSaved,
  onClose,
}: {
  type: TaskType | null
  options: OnboardingOptions
  onSaved: () => void
  onClose: () => void
}) {
  const [input, setInput] = useState<SaveTaskType>(toInput(type))
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const set = (patch: Partial<SaveTaskType>) => setInput({ ...input, ...patch })

  async function save() {
    setSaving(true)
    setError(null)
    try {
      if (type) await updateType(type.id, input)
      else await createType(input)
      onSaved()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save the type')
    } finally {
      setSaving(false)
    }
  }

  return (
    <Card>
      <form
        className="stack"
        aria-label="Edit task type"
        onSubmit={(e) => {
          e.preventDefault()
          void save()
        }}
      >
        <h2>{type ? `Edit ${type.name}` : 'New task type'}</h2>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        <div className="onb-grid">
          <label className="field">
            Name
            <input className="input" value={input.name} required onChange={(e) => set({ name: e.target.value })} placeholder="e.g. Client security" />
          </label>
          <label className="field">
            Group
            <select className="input" value={input.kind} onChange={(e) => set({ kind: e.target.value as Category })}>
              {options.categories.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.label}
                </option>
              ))}
            </select>
            <span className="muted">Used for the dashboard and to show new hires who handles what.</span>
          </label>
          <label className="field">
            Approval
            <select className="input" value={input.approvalLevel} onChange={(e) => set({ approvalLevel: e.target.value as ApprovalLevel })}>
              {options.approvalLevels.map((l) => (
                <option key={l.id} value={l.id}>
                  {l.label}
                </option>
              ))}
            </select>
            <span className="muted">{LEVEL_HINT[input.approvalLevel]}</span>
          </label>
        </div>
        {input.approvalLevel !== 'NONE' && (
          <div className="onb-grid">
            <label className="field">
              Approver
              <select className="input" value={input.approverId ?? ''} onChange={(e) => set({ approverId: e.target.value || null })}>
                <option value="">Any admin</option>
                {options.assignees.map((p) => (
                  <option key={p.id} value={p.id}>
                    {personLabel(p)}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              Backup approver
              <select className="input" value={input.backupApproverId ?? ''} onChange={(e) => set({ backupApproverId: e.target.value || null })}>
                <option value="">None</option>
                {options.assignees.map((p) => (
                  <option key={p.id} value={p.id}>
                    {personLabel(p)}
                  </option>
                ))}
              </select>
              <span className="muted">Approvals waiting more than 2 working days are flagged to admins.</span>
            </label>
          </div>
        )}
        {type && (
          <label className="row" style={{ gap: 4 }}>
            <input type="checkbox" checked={input.active !== false} onChange={(e) => set({ active: e.target.checked })} />
            Active (inactive types can’t be picked for new tasks)
          </label>
        )}
        <div className="row">
          <Button type="submit" disabled={saving || !input.name.trim()}>
            Save type
          </Button>
          <Button variant="ghost" onClick={onClose}>
            Close
          </Button>
        </div>
      </form>
    </Card>
  )
}

/** ONB-18: the company's task types, how much approval each needs and who approves. Admins only. */
export function OnboardingTypesPage() {
  const [options, setOptions] = useState<OnboardingOptions | null>(null)
  const [editing, setEditing] = useState<{ type: TaskType | null } | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    getOptions()
      .then(setOptions)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load task types'))
  }, [])

  useEffect(load, [load])

  return (
    <div className="stack">
      <PageHeader
        title="Task types"
        description="Each kind of onboarding task and how it is approved. Templates and packets pick a type; a task can override it."
        actions={
          <Button onClick={() => setEditing({ type: null })} disabled={!options}>
            New type
          </Button>
        }
      />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {editing && options && (
        <TypeEditor
          key={editing.type?.id ?? 'new'}
          type={editing.type}
          options={options}
          onSaved={() => {
            setEditing(null)
            load()
          }}
          onClose={() => setEditing(null)}
        />
      )}
      <Card>
        {!options && !error && <p className="muted">Loading…</p>}
        {options && (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Type</th>
                  <th>Approval</th>
                  <th>Approver</th>
                  <th>
                    <span className="visually-hidden">Actions</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {options.types.map((t) => (
                  <tr key={t.id}>
                    <td>
                      <div className="onb-task-title">{t.name}</div>
                      <div className="muted">
                        {t.kindLabel}
                        {!t.active && ' · inactive'}
                      </div>
                    </td>
                    <td>
                      <Badge tone={t.approvalLevel === 'HUMAN' ? 'primary' : 'neutral'}>{t.approvalLabel}</Badge>
                    </td>
                    <td>
                      {t.approvalLevel === 'NONE'
                        ? '—'
                        : `${t.approver ? personLabel(t.approver) : 'Any admin'}${t.backupApprover ? `, backup ${personLabel(t.backupApprover)}` : ''}`}
                    </td>
                    <td>
                      <Button size="sm" variant="secondary" onClick={() => setEditing({ type: t })}>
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
