import { useState } from 'react'
import { buildPlan, groupBySteps, offsetLabel, PLAN_AREAS, type PlanTask } from '../api/onboarding'
import { Button } from './ui'

/**
 * ONB-28: HR describes the client, project and tech stack; the AI drafts a readiness plan in steps (mentor, agentic
 * engineering, great PRs, the stack, the client's culture, people and domain, architecture, Day 1 at the client).
 * HR keeps what they want; nothing is saved until then.
 */
export function PlanBuilder({
  clientName = '',
  role = '',
  addLabel = 'Add',
  onAdd,
  onClose,
}: {
  clientName?: string
  role?: string
  addLabel?: string
  onAdd: (tasks: PlanTask[]) => void
  onClose: () => void
}) {
  const [client, setClient] = useState(clientName)
  const [project, setProject] = useState('')
  const [jobRole, setJobRole] = useState(role)
  const [stack, setStack] = useState('')
  const [site, setSite] = useState('')
  const [notes, setNotes] = useState('')
  const [focus, setFocus] = useState<string[]>(PLAN_AREAS.map((a) => a.key))
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [plan, setPlan] = useState<{ tasks: (PlanTask & { keep: boolean })[]; ai: boolean; used: string[] } | null>(null)

  async function build() {
    setBusy(true)
    setError(null)
    try {
      const result = await buildPlan({
        clientName: client.trim() || undefined,
        project: project.trim() || undefined,
        role: jobRole.trim() || undefined,
        techStack: stack.trim() || undefined,
        clientSite: site.trim() || undefined,
        notes: notes.trim() || undefined,
        focus,
      })
      setPlan({ tasks: result.tasks.map((t) => ({ ...t, keep: true })), ai: result.ai, used: result.usedKnowledge })
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not build the plan')
    } finally {
      setBusy(false)
    }
  }

  const kept = plan?.tasks.filter((t) => t.keep) ?? []

  return (
    <section className="plan-builder stack" aria-label="Build a readiness plan with AI">
      <div>
        <h3 style={{ margin: 0 }}>Build a readiness plan with AI</h3>
        <p className="muted" style={{ margin: 0 }}>
          Say where they're going and what the project uses. The AI drafts the steps, tasks and checklists so they're
          ready on Day 1. You choose what to keep.
        </p>
      </div>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div className="onb-form-grid">
        <label className="field">
          Client
          <input className="input" value={client} onChange={(e) => setClient(e.target.value)} placeholder="e.g. Sabre" />
        </label>
        <label className="field">
          Project
          <input className="input" value={project} onChange={(e) => setProject(e.target.value)} placeholder="e.g. Fares engine" />
        </label>
        <label className="field">
          Role
          <input className="input" value={jobRole} onChange={(e) => setJobRole(e.target.value)} placeholder="e.g. Java Developer" />
        </label>
        <label className="field">
          Tech stack
          <input
            className="input"
            value={stack}
            onChange={(e) => setStack(e.target.value)}
            placeholder="e.g. Front end React, back end Spring Boot, MongoDB"
          />
        </label>
        <label className="field">
          Client office (optional)
          <textarea
            className="input"
            rows={2}
            value={site}
            onChange={(e) => setSite(e.target.value)}
            placeholder="Where to report, who meets them, where to collect the laptop and ID card"
          />
        </label>
        <label className="field">
          Anything else (optional)
          <textarea
            className="input"
            rows={2}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            placeholder="e.g. Payments domain, works in the US time zone"
          />
        </label>
      </div>
      <fieldset className="plan-areas" style={{ border: 0, padding: 0, margin: 0 }}>
        <legend className="muted" style={{ marginBottom: 'var(--space-1)' }}>
          Cover
        </legend>
        {PLAN_AREAS.map((a) => (
          <label key={a.key}>
            <input
              type="checkbox"
              checked={focus.includes(a.key)}
              onChange={(e) => setFocus(e.target.checked ? [...focus, a.key] : focus.filter((f) => f !== a.key))}
            />
            {a.label}
          </label>
        ))}
      </fieldset>
      <div className="row">
        <Button onClick={() => void build()} disabled={busy || focus.length === 0}>
          {busy ? 'Building…' : plan ? 'Build again' : 'Build plan'}
        </Button>
        <Button variant="ghost" onClick={onClose}>
          Close
        </Button>
      </div>

      {plan && (
        <div aria-label="Planned tasks">
          <p className="muted" style={{ margin: 0 }}>
            {plan.ai ? 'Drafted by AI · please check before adding.' : 'Built from the standard readiness plan (no AI).'}
            {plan.used.length > 0 && <> Used: {plan.used.join('; ')}.</>}
          </p>
          {groupBySteps(plan.tasks, (t) => t.step).map((group) => (
            <div key={group.step} className="plan-step">
              <h4>{group.step}</h4>
              {group.items.map((t) => (
                <label key={t.title} className="plan-task">
                  <input
                    type="checkbox"
                    checked={t.keep}
                    aria-label={`Keep ${t.title}`}
                    onChange={(e) =>
                      setPlan({ ...plan, tasks: plan.tasks.map((x) => (x === t ? { ...x, keep: e.target.checked } : x)) })
                    }
                  />
                  <span>
                    <strong>{t.title}</strong>
                    <span className="muted">
                      {' · '}
                      {t.newHire ? 'the new hire' : 'the team'}
                      {t.typeName && ` · ${t.typeName}`}
                      {t.dueOffsetDays != null && ` · ${offsetLabel(t.dueOffsetDays)}`}
                    </span>
                    {t.description && <div className="onb-task-desc">{t.description}</div>}
                    {t.subtasks.length > 0 && (
                      <ul>
                        {t.subtasks.map((s) => (
                          <li key={s}>{s}</li>
                        ))}
                      </ul>
                    )}
                  </span>
                </label>
              ))}
            </div>
          ))}
          <div className="row" style={{ marginTop: 'var(--space-3)' }}>
            <Button onClick={() => onAdd(kept)} disabled={kept.length === 0}>
              {addLabel} {kept.length} task{kept.length === 1 ? '' : 's'}
            </Button>
          </div>
        </div>
      )}
    </section>
  )
}
