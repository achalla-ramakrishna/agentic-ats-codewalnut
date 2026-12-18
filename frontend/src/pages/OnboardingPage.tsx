import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import {
  createPacket,
  formatDate,
  getOptions,
  getTemplate,
  groupBySteps,
  listPackets,
  listReady,
  listTemplates,
  NEW_HIRE,
  offsetLabel,
  personLabel,
  sessionDescription,
  type OfferedCandidate,
  type OnboardingOptions,
  type PacketSummary,
  type PlanTask,
  type Template,
  type TaskFile,
  type TemplateSummary,
  type TemplateTask,
} from '../api/onboarding'
import { FileChips, UploadButton } from '../components/OnboardingWork'
import { PlanBuilder } from '../components/PlanBuilder'
import { ClientPicker } from '../components/ClientPicker'
import { linesOf } from '../components/Steps'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import { OnboardingAutopilotPanel } from '../components/OnboardingAutopilotPanel'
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

/** An extra task added while starting the packet (ONB-25). */
interface ExtraTask {
  key: number
  title: string
  typeId: string
  assigneeId: string
  approverId: string
  dueDate: string
  doneMeans: string
  files: TaskFile[]
  description: string
  /** ONB-26 */
  step: string
  /** ONB-27: one item per line. */
  subtasks: string
}

let extraKey = 0

/** joining date + days, as yyyy-mm-dd; '' when there is no joining date. */
function addDays(date: string, days: number | null): string {
  if (!date || days == null) return ''
  const d = new Date(`${date}T00:00:00Z`)
  d.setUTCDate(d.getUTCDate() + days)
  return d.toISOString().slice(0, 10)
}

/**
 * ONB-05, ONB-23, ONB-25: who is joining and how to reach them; the template's tasks with who does and who approves
 * each, and documents for them; extra tasks this hire needs; then start.
 */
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
  const activeTypes = options.types.filter((t) => t.active)
  const [templateId, setTemplateId] = useState(active[0]?.id ?? '')
  const [template, setTemplate] = useState<Template | null>(null)
  const [name, setName] = useState(candidate?.name ?? '')
  const [email, setEmail] = useState(candidate?.email ?? '')
  const [phone, setPhone] = useState('')
  const [mentorId, setMentorId] = useState('')
  const [jobTitle, setJobTitle] = useState(candidate?.jobTitle ?? '')
  const [clientName, setClientName] = useState(candidate?.clientName ?? '')
  const [joiningDate, setJoiningDate] = useState('')
  const [packetName, setPacketName] = useState('')
  const [addOnIds, setAddOnIds] = useState<string[]>([])
  const [addOns, setAddOns] = useState<Template[]>([])
  const [assignees, setAssignees] = useState<Record<string, string>>({})
  const [approvers, setApprovers] = useState<Record<string, string>>({})
  const [files, setFiles] = useState<Record<string, TaskFile[]>>({})
  const [extras, setExtras] = useState<ExtraTask[]>([])
  const [planning, setPlanning] = useState(false)
  /** Template tasks left out of this packet, e.g. generic training a readiness plan replaces. */
  const [leftOut, setLeftOut] = useState<Set<string>>(new Set())
  /** ONB-36: plan sessions added to this hire's Induction program. */
  const [sessions, setSessions] = useState<PlanTask[]>([])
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
  const typeOf = (id: string | null) => options.types.find((t) => t.id === id)
  /** "As the type: Any admin" for the approver select. */
  const defaultApprover = (typeId: string | null, override: TemplateTask['approver'] = null) => {
    const type = typeOf(typeId)
    if (type?.approvalLevel === 'NONE' && !override) return 'No approval needed'
    if (override) return `As the template: ${personLabel(override)}`
    return `As the type: ${type?.approver ? personLabel(type.approver) : 'any admin'}`
  }
  const setExtra = (key: number, patch: Partial<ExtraTask>) => setExtras(extras.map((x) => (x.key === key ? { ...x, ...patch } : x)))
  const blankExtra = (): ExtraTask => ({
    key: ++extraKey,
    title: '',
    typeId: activeTypes[0]?.id ?? '',
    assigneeId: '',
    approverId: '',
    dueDate: '',
    doneMeans: '',
    files: [],
    description: '',
    step: '',
    subtasks: '',
  })
  /** ONB-28: the AI's readiness plan becomes extra tasks, skipping what the template already has. */
  function addPlan(all: PlanTask[]) {
    // ONB-36: learning goes into the Induction program as sessions, not separate tasks.
    const planSessions = all.filter((p) => p.session)
    const seen = new Set(sessions.map((p) => p.title.toLowerCase()))
    setSessions([...sessions, ...planSessions.filter((p) => !seen.has(p.title.toLowerCase()))])
    const planned = all.filter((p) => !p.session)
    const have = new Set([...tasks.map((t) => t.title.toLowerCase()), ...extras.map((x) => x.title.toLowerCase())])
    const added = planned
      .filter((p) => !have.has(p.title.toLowerCase()))
      .map((p) => ({
        ...blankExtra(),
        title: p.title,
        description: p.description ?? '',
        typeId: p.typeId ?? activeTypes[0]?.id ?? '',
        assigneeId: p.newHire ? NEW_HIRE : '',
        dueDate: addDays(joiningDate, p.dueOffsetDays),
        doneMeans: p.doneMeans ?? '',
        step: p.step ?? '',
        subtasks: p.subtasks.join('\n'),
      }))
    setExtras([...extras.filter((x) => x.title.trim()), ...added])
    // The plan's client-specific learning replaces the template's generic learning in the same steps.
    const planSteps = new Set(added.map((x) => x.step).filter(Boolean))
    const replaced = tasks.filter((t) => t.newHire && t.asks.length === 0 && t.step && planSteps.has(t.step))
    setLeftOut(new Set([...leftOut, ...replaced.map((t) => t.id)]))
    setPlanning(false)
  }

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
        newHirePhone: phone.trim() || undefined,
        mentorId: mentorId || null,
        jobTitle: jobTitle || undefined,
        clientName: clientName || undefined,
        joiningDate: joiningDate || null,
        assignments: tasks.map((task) => ({
          leaveOut: leftOut.has(task.id) || undefined,
          templateTaskId: task.id,
          assigneeId: task.newHire ? null : assignees[task.id] || null,
          approverId: approvers[task.id] || null,
          fileIds: (files[task.id] ?? []).map((f) => f.id),
        })),
        name: packetName.trim() || undefined,
        inductionSessions: sessions.map((p) => ({
          title: p.title,
          description: sessionDescription(p),
          replaces: p.replaces ?? null,
        })),
        addOnTemplateIds: addOnIds.filter((id) => id !== templateId),
        extraTasks: extras
          .filter((x) => x.title.trim())
          .map((x) => ({
            title: x.title.trim(),
            typeId: x.typeId || null,
            category: x.typeId ? null : 'OTHER',
            newHire: x.assigneeId === NEW_HIRE,
            assigneeId: x.assigneeId && x.assigneeId !== NEW_HIRE ? x.assigneeId : null,
            approverId: x.approverId || null,
            dueDate: x.dueDate || null,
            doneMeans: x.doneMeans.trim() || null,
            fileIds: x.files.map((f) => f.id),
            description: x.description.trim() || undefined,
            step: x.step.trim() || null,
            subtasks: linesOf(x.subtasks),
          })),
      })
      navigate(`/onboarding/packets/${packet.summary.id}`)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not start onboarding')
      setSaving(false)
    }
  }

  const people = options.assignees.map((p) => (
    <option key={p.id} value={p.id}>
      {personLabel(p)}
    </option>
  ))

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

        <h3>1. Who is joining</h3>
        <div className="onb-grid">
          <label className="field">
            New hire
            <input className="input" value={name} onChange={(e) => setName(e.target.value)} required />
          </label>
          <label className="field">
            Personal email
            <input className="input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="Their portal invite goes here" />
          </label>
          <label className="field">
            Mobile number
            <input className="input" type="tel" value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="+91 98765 43210" />
          </label>
          <label className="field">
            Role
            <input className="input" value={jobTitle} onChange={(e) => setJobTitle(e.target.value)} />
          </label>
          <ClientPicker clients={options.clients ?? []} value={clientName} onChange={setClientName} />
          <label className="field">
            Mentor
            <select className="input" value={mentorId} onChange={(e) => setMentorId(e.target.value)}>
              <option value="">Choose later</option>
              {(options.mentors ?? []).map((m) => (
                <option key={m.id} value={m.id}>
                  {personLabel(m)}
                </option>
              ))}
            </select>
            <span className="muted">Guides them through the induction; they get an email.</span>
          </label>
          <label className="field">
            Joining date
            <input className="input" type="date" value={joiningDate} onChange={(e) => setJoiningDate(e.target.value)} />
          </label>
          <label className="field">
            Packet name
            <input className="input" value={packetName} onChange={(e) => setPacketName(e.target.value)} placeholder={autoName || 'Name · role · client'} />
          </label>
        </div>

        <h3>2. Tasks from the template</h3>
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
                  <th>Task</th>
                  <th>Due</th>
                  <th>Done by</th>
                  <th>Approved by</th>
                </tr>
              </thead>
              {groupBySteps(tasks, (t) => t.step).map((group) => (
              <tbody key={group.step}>
                <tr className="onb-step-row">
                  <th colSpan={4} scope="rowgroup">
                    {group.step}
                  </th>
                </tr>
                {group.items.map((task) => (
                  <tr key={task.id} className={leftOut.has(task.id) ? 'onb-left-out' : undefined}>
                    <td>
                      <label className="row onb-include">
                        <input
                          type="checkbox"
                          aria-label={`Include ${task.title}`}
                          checked={!leftOut.has(task.id)}
                          onChange={(e) => {
                            const next = new Set(leftOut)
                            if (e.target.checked) next.delete(task.id)
                            else next.add(task.id)
                            setLeftOut(next)
                          }}
                        />
                        <span className="onb-task-title">{task.title}</span>
                      </label>
                      {leftOut.has(task.id) && <div className="muted">Left out of this packet</div>}
                      <div className="muted">
                        {task.categoryLabel}
                        {(task.subtasks ?? []).length > 0 && ` · ${(task.subtasks ?? []).length}-item checklist`}
                      </div>
                      <FileChips
                        files={[...task.files, ...(files[task.id] ?? [])]}
                        canRemove={(f) => (files[task.id] ?? []).some((x) => x.id === f.id)}
                        onRemove={(f) => setFiles({ ...files, [task.id]: (files[task.id] ?? []).filter((x) => x.id !== f.id) })}
                      />
                      <div style={{ marginTop: 'var(--space-1)' }}>
                        <UploadButton
                          label="+ Document"
                          onError={setError}
                          onUploaded={(up) => setFiles((cur) => ({ ...cur, [task.id]: [...(cur[task.id] ?? []), ...up] }))}
                        />
                      </div>
                    </td>
                    <td className="muted">{offsetLabel(task.dueOffsetDays)}</td>
                    <td>
                      {task.newHire ? (
                        <span className="muted">The new hire (portal)</span>
                      ) : (
                        <select
                          className="input"
                          aria-label={`Assign ${task.title}`}
                          value={assignees[task.id] ?? ''}
                          onChange={(e) => setAssignees({ ...assignees, [task.id]: e.target.value })}
                        >
                          <option value="">Unassigned</option>
                          {people}
                        </select>
                      )}
                    </td>
                    <td>
                      <select
                        className="input"
                        aria-label={`Approver for ${task.title}`}
                        value={approvers[task.id] ?? ''}
                        onChange={(e) => setApprovers({ ...approvers, [task.id]: e.target.value })}
                      >
                        <option value="">{defaultApprover(task.typeId, task.approver)}</option>
                        {people}
                      </select>
                    </td>
                  </tr>
                ))}
              </tbody>
              ))}
            </table>
          </div>
        )}

        <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
          <h3 style={{ margin: 0 }}>3. Extra tasks for this hire</h3>
          {!planning && (
            <Button variant="secondary" onClick={() => setPlanning(true)}>
              ✨ Build a readiness plan with AI
            </Button>
          )}
        </div>
        <p className="muted">
          Anything the template doesn’t cover, e.g. a client NDA or VPN, or a readiness plan for the client and project.
          Pick who does it and who approves it, and attach the documents they need.
        </p>
        {planning && (
          <PlanBuilder
            clients={options.clients ?? []}
            clientName={clientName}
            role={jobTitle}
            addLabel="Add"
            onAdd={addPlan}
            onClose={() => setPlanning(false)}
          />
        )}
        {sessions.length > 0 && (
          <div className="onb-template-task stack" aria-label="Induction sessions from the plan">
            <strong>Added to the Induction program</strong>
            <p className="muted" style={{ margin: 0 }}>
              These become sessions of this hire’s Induction program. A session with the same name as the template’s
              takes this plan’s description instead.
            </p>
            <ul className="stack" style={{ margin: 0, paddingLeft: '1.2em' }}>
              {sessions.map((p) => (
                <li key={p.title}>
                  <span className="row" style={{ justifyContent: 'space-between', gap: 8 }}>
                    <span>
                      {p.title}
                      {p.replaces && <span className="muted"> · replaces “{p.replaces}”</span>}
                    </span>
                    <Button
                      variant="secondary"
                      aria-label={`Remove session ${p.title}`}
                      onClick={() => setSessions(sessions.filter((s) => s.title !== p.title))}
                    >
                      Remove
                    </Button>
                  </span>
                </li>
              ))}
            </ul>
          </div>
        )}
        {extras.map((x, i) => (
          <div key={x.key} className="onb-template-task stack" aria-label={`Extra task ${i + 1}`}>
            <div className="onb-grid">
              <label className="field">
                Task
                <input className="input" value={x.title} onChange={(e) => setExtra(x.key, { title: e.target.value })} placeholder="e.g. Sign the Sabre NDA" />
              </label>
              <label className="field">
                Type
                <select className="input" value={x.typeId} onChange={(e) => setExtra(x.key, { typeId: e.target.value })}>
                  {activeTypes.map((t) => (
                    <option key={t.id} value={t.id}>
                      {t.name}
                    </option>
                  ))}
                </select>
              </label>
              <label className="field">
                Done by
                <select className="input" value={x.assigneeId} onChange={(e) => setExtra(x.key, { assigneeId: e.target.value })}>
                  <option value="">Unassigned</option>
                  <option value={NEW_HIRE}>The new hire (portal)</option>
                  {people}
                </select>
              </label>
              <label className="field">
                Approved by
                <select className="input" value={x.approverId} onChange={(e) => setExtra(x.key, { approverId: e.target.value })}>
                  <option value="">{defaultApprover(x.typeId)}</option>
                  {people}
                </select>
              </label>
              <label className="field">
                Due
                <input className="input" type="date" value={x.dueDate} onChange={(e) => setExtra(x.key, { dueDate: e.target.value })} />
              </label>
              <label className="field">
                Done means
                <input className="input" value={x.doneMeans} onChange={(e) => setExtra(x.key, { doneMeans: e.target.value })} placeholder="e.g. Signed NDA attached" />
              </label>
              <label className="field">
                Step
                <input className="input" value={x.step} onChange={(e) => setExtra(x.key, { step: e.target.value })} placeholder="e.g. Client and domain" />
              </label>
              <label className="field">
                Checklist (one per line)
                <textarea
                  className="input"
                  rows={2}
                  value={x.subtasks}
                  onChange={(e) => setExtra(x.key, { subtasks: e.target.value })}
                />
              </label>
            </div>
            <FileChips files={x.files} onRemove={(f) => setExtra(x.key, { files: x.files.filter((y) => y.id !== f.id) })} />
            <div className="row">
              <UploadButton
                label="+ Document"
                onError={setError}
                onUploaded={(up) => setExtras((cur) => cur.map((y) => (y.key === x.key ? { ...y, files: [...y.files, ...up] } : y)))}
              />
              <Button size="sm" variant="ghost" onClick={() => setExtras(extras.filter((y) => y.key !== x.key))}>
                Remove task
              </Button>
            </div>
          </div>
        ))}
        <div>
          <Button
            variant="secondary"
            onClick={() =>
              setExtras([...extras, blankExtra()])
            }
          >
            + Add a task
          </Button>
        </div>

        <p className="muted">
          {email.trim()
            ? `When you start, we email ${name.trim().split(' ')[0] || 'the new hire'} the invite to their portal from your Gmail. `
            : 'Add their personal email and we email them the invite to their portal when you start. '}
          You can change anything on the packet afterwards.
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
      <OnboardingAutopilotPanel />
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
