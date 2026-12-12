import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import {
  createPacket,
  formatDate,
  getOptions,
  getTemplate,
  listPackets,
  listReady,
  listTemplates,
  offsetLabel,
  personLabel,
  type OfferedCandidate,
  type OnboardingOptions,
  type PacketSummary,
  type Template,
  type TemplateSummary,
} from '../api/onboarding'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import './Onboarding.css'

export function Progress({ done, total }: { done: number; total: number }) {
  const pct = total === 0 ? 0 : Math.round((done / total) * 100)
  return (
    <div className="onb-progress" aria-label={`${done} of ${total} tasks done`}>
      <div className="onb-progress-bar">
        <span style={{ width: `${pct}%` }} />
      </div>
      <span className="muted">
        {done}/{total}
      </span>
    </div>
  )
}

/** ONB-05: pick a template, see its tasks with who they go to, change any assignee, start the packet. */
function NewPacketForm({
  candidate,
  templates,
  options,
  onCancel,
}: {
  candidate: OfferedCandidate | null
  templates: TemplateSummary[]
  options: OnboardingOptions
  onCancel: () => void
}) {
  const navigate = useNavigate()
  const active = templates.filter((t) => t.active)
  const [templateId, setTemplateId] = useState(active[0]?.id ?? '')
  const [template, setTemplate] = useState<Template | null>(null)
  const [name, setName] = useState(candidate?.name ?? '')
  const [email, setEmail] = useState(candidate?.email ?? '')
  const [jobTitle, setJobTitle] = useState(candidate?.jobTitle ?? '')
  const [clientName, setClientName] = useState(candidate?.clientName ?? '')
  const [joiningDate, setJoiningDate] = useState('')
  const [packetName, setPacketName] = useState('')
  const [addOnIds, setAddOnIds] = useState<string[]>([])
  const [addOns, setAddOns] = useState<Template[]>([])
  const [assignees, setAssignees] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    if (!templateId) return
    let live = true
    getTemplate(templateId)
      .then((t) => {
        if (!live) return
        setTemplate(t)
        setAssignees(Object.fromEntries(t.tasks.map((task) => [task.id, task.defaultAssignee?.id ?? ''])))
      })
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load the template'))
    return () => {
      live = false
    }
  }, [templateId])

  // ONB-23: add-on templates, e.g. a client's own steps, stacked after the main one.
  useEffect(() => {
    let live = true
    Promise.all(addOnIds.map((id) => getTemplate(id)))
      .then((list) => {
        if (!live) return
        setAddOns(list)
        setAssignees((current) => {
          const next = { ...current }
          list.flatMap((t) => t.tasks).forEach((task) => {
            if (!(task.id in next)) next[task.id] = task.defaultAssignee?.id ?? ''
          })
          return next
        })
      })
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load the template'))
    return () => {
      live = false
    }
  }, [addOnIds])

  const seen = new Set<string>()
  const tasks = [...(template?.tasks ?? []), ...addOns.filter((t) => t.id !== templateId).flatMap((t) => t.tasks)].filter((task) => {
    const key = task.title.trim().toLowerCase()
    if (seen.has(key)) return false
    seen.add(key)
    return true
  })
  const autoName = [name.trim(), jobTitle.trim(), clientName.trim()].filter(Boolean).join(' · ')

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    if (!template) return
    setError(null)
    setSaving(true)
    try {
      const packet = await createPacket({
        templateId,
        applicationId: candidate?.applicationId ?? null,
        newHireName: name,
        newHireEmail: email || undefined,
        jobTitle: jobTitle || undefined,
        clientName: clientName || undefined,
        joiningDate: joiningDate || null,
        assignments: tasks.filter((t) => !t.newHire).map((task) => ({ templateTaskId: task.id, assigneeId: assignees[task.id] || null })),
        name: packetName.trim() || undefined,
        addOnTemplateIds: addOnIds.filter((id) => id !== templateId),
      })
      navigate(`/onboarding/packets/${packet.summary.id}`)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not start onboarding')
      setSaving(false)
    }
  }

  return (
    <Card>
      <form className="stack" onSubmit={onSubmit} aria-label="New onboarding packet">
        <h2>{candidate ? `Start onboarding for ${candidate.name}` : 'New onboarding packet'}</h2>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        {active.length === 0 && <p className="muted">There are no active templates. Create one under Onboarding templates first.</p>}
        <div className="onb-grid">
          <label className="field">
            Template
            <select className="input" value={templateId} onChange={(e) => setTemplateId(e.target.value)} required>
              {active.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            Packet name
            <input className="input" value={packetName} onChange={(e) => setPacketName(e.target.value)} placeholder={autoName || 'Name · role · client'} />
          </label>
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
            <input className="input" value={clientName} onChange={(e) => setClientName(e.target.value)} placeholder="If deployed to a client" />
          </label>
          <label className="field">
            Joining date
            <input className="input" type="date" value={joiningDate} onChange={(e) => setJoiningDate(e.target.value)} />
          </label>
        </div>
        {active.length > 1 && (
          <fieldset className="field" style={{ border: 0, padding: 0, margin: 0 }}>
            <legend>Add tasks from other templates too (optional)</legend>
            <div className="row" style={{ flexWrap: 'wrap', gap: 'var(--space-3)' }}>
              {active
                .filter((t) => t.id !== templateId)
                .map((t) => (
                  <label key={t.id} className="row" style={{ gap: 4 }}>
                    <input
                      type="checkbox"
                      checked={addOnIds.includes(t.id)}
                      onChange={(e) => setAddOnIds(e.target.checked ? [...addOnIds, t.id] : addOnIds.filter((x) => x !== t.id))}
                    />
                    {t.name}
                  </label>
                ))}
            </div>
          </fieldset>
        )}
        {template && (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Task from the template</th>
                  <th>Due</th>
                  <th>Assign to</th>
                </tr>
              </thead>
              <tbody>
                {tasks.map((task) => (
                  <tr key={task.id}>
                    <td>
                      <div className="onb-task-title">{task.title}</div>
                      <div className="muted">{task.categoryLabel}</div>
                    </td>
                    <td className="muted">{offsetLabel(task.dueOffsetDays)}</td>
                    <td>
                      <select
                        className="input"
                        aria-label={`Assign ${task.title}`}
                        value={assignees[task.id] ?? ''}
                        onChange={(e) => setAssignees({ ...assignees, [task.id]: e.target.value })}
                      >
                        <option value="">Unassigned</option>
                        {options.assignees.map((p) => (
                          <option key={p.id} value={p.id}>
                            {personLabel(p)}
                          </option>
                        ))}
                      </select>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <p className="muted">
          {email.trim()
            ? `When you start, we email ${name.trim().split(' ')[0] || 'the new hire'} the invite to their portal from your Gmail. `
            : 'Add their personal email and we email them the invite to their portal when you start. '}
          You can add tasks, change assignees and set due dates on the packet afterwards.
        </p>
        <div className="row">
          <Button type="submit" disabled={saving || !template || !name.trim()}>
            Start onboarding
          </Button>
          <Button variant="ghost" onClick={onCancel}>
            Cancel
          </Button>
        </div>
      </form>
    </Card>
  )
}

export function OnboardingPage() {
  const [packets, setPackets] = useState<PacketSummary[] | null>(null)
  const [ready, setReady] = useState<OfferedCandidate[]>([])
  const [templates, setTemplates] = useState<TemplateSummary[]>([])
  const [options, setOptions] = useState<OnboardingOptions | null>(null)
  const [starting, setStarting] = useState<{ candidate: OfferedCandidate | null } | null>(null)
  const [showFinished, setShowFinished] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    Promise.all([listPackets(), listReady(), listTemplates(), getOptions()])
      .then(([p, r, t, o]) => {
        setPackets(p)
        setReady(r)
        setTemplates(t)
        setOptions(o)
      })
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load onboarding'))
  }, [])

  useEffect(load, [load])

  const visible = (packets ?? []).filter((p) => showFinished || p.status === 'ACTIVE')

  return (
    <div className="stack">
      <PageHeader
        title="Onboarding"
        description="One packet per new hire, built from a template. Assign each task to the person who does it."
        actions={
          <Button onClick={() => setStarting({ candidate: null })} disabled={!options}>
            New packet
          </Button>
        }
      />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {starting && options && (
        <NewPacketForm
          key={starting.candidate?.applicationId ?? 'manual'}
          candidate={starting.candidate}
          templates={templates}
          options={options}
          onCancel={() => setStarting(null)}
        />
      )}
      {ready.length > 0 && (
        <Card>
          <h2>Ready to onboard</h2>
          <p className="muted">Candidates at Offer sent or Joined in the ATS who don’t have a packet yet.</p>
          {ready.map((c) => (
            <div key={c.applicationId} className="onb-ready-row">
              <div>
                <div className="onb-task-title">{c.name}</div>
                <div className="muted">
                  {c.jobTitle}
                  {c.clientName ? ` · ${c.clientName}` : ''} · {c.stageLabel}
                </div>
              </div>
              <Button size="sm" variant="secondary" onClick={() => setStarting({ candidate: c })}>
                Start onboarding
              </Button>
            </div>
          ))}
        </Card>
      )}
      <Card>
        <div className="row" style={{ justifyContent: 'space-between' }}>
          <h2>Packets</h2>
          <label className="row" style={{ gap: 4 }}>
            <input type="checkbox" checked={showFinished} onChange={(e) => setShowFinished(e.target.checked)} />
            Show completed and cancelled
          </label>
        </div>
        {!packets && !error && <p className="muted">Loading…</p>}
        {packets && visible.length === 0 && <p className="muted">No packets in progress. Start one from a candidate above or with New packet.</p>}
        {visible.length > 0 && (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>New hire</th>
                  <th>Joining</th>
                  <th>Template</th>
                  <th>Progress</th>
                  <th>Needs attention</th>
                </tr>
              </thead>
              <tbody>
                {visible.map((p) => (
                  <tr key={p.id}>
                    <td>
                      <Link to={`/onboarding/packets/${p.id}`} className="onb-task-title">
                        {p.newHireName}
                      </Link>
                      <div className="muted">
                        {p.jobTitle ?? '—'}
                        {p.clientName ? ` · ${p.clientName}` : ''}
                      </div>
                    </td>
                    <td>{formatDate(p.joiningDate)}</td>
                    <td className="muted">{p.templateName ?? '—'}</td>
                    <td>
                      <Progress done={p.done} total={p.total} />
                    </td>
                    <td>
                      {p.status !== 'ACTIVE' && <Badge tone={p.status === 'CANCELLED' ? 'danger' : 'primary'}>{p.statusLabel}</Badge>}
                      {p.status === 'ACTIVE' && p.unassigned > 0 && <span className="onb-flag">{p.unassigned} unassigned</span>}
                      {p.status === 'ACTIVE' && p.overdue > 0 && <span className="onb-flag onb-flag-danger">{p.overdue} overdue</span>}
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
