import { useCallback, useEffect, useState } from 'react'
import { autopilotConnectUrl } from '../api/autopilot'
import {
  getOnboardingAutopilot,
  runOnboardingAutopilot,
  saveOnboardingAutopilot,
  type OnboardingAutopilotPanel as Panel,
  type OnboardingAutopilotRules as Rules,
} from '../api/onboardingAutopilot'
import { InboxPanel } from './InboxPanel'
import { Badge, Button, Card } from './ui'
import './InboxPanel.css'

const list = (s: string) =>
  s
    .split(/[,\s]+/)
    .map((x) => x.trim())
    .filter(Boolean)

/** ONB-41: the Onboarding Autopilot — chases owners, new hires, approvers and trainers so you don't have to. */
export function OnboardingAutopilotPanel() {
  const [panel, setPanel] = useState<Panel | null>(null)
  const [rules, setRules] = useState<Rules | null>(null)
  const [escalate, setEscalate] = useState('')
  const [notify, setNotify] = useState('')
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const show = (p: Panel) => {
    setPanel(p)
    setRules(p.rules)
    setEscalate(p.rules.escalateTo.join(', '))
    setNotify(p.rules.notifyEmails.join(', '))
  }
  const load = useCallback(() => {
    getOnboardingAutopilot()
      .then(show)
      .catch((e: Error) => setError(e.message))
  }, [])
  useEffect(load, [load])

  if (!panel || !rules) return null
  const set = (patch: Partial<Rules>) => setRules({ ...rules, ...patch })
  const num = (key: keyof Rules, label: string, max: number) => (
    <label className="field" style={{ maxWidth: 220 }}>
      {label}
      <input
        className="input"
        type="number"
        min={0}
        max={max}
        aria-label={label}
        value={rules[key] as number}
        onChange={(e) => set({ [key]: Number(e.target.value) } as Partial<Rules>)}
      />
    </label>
  )

  async function save(enabled = rules!.enabled) {
    setBusy(true)
    setError(null)
    try {
      show(await saveOnboardingAutopilot({ ...rules!, enabled, escalateTo: list(escalate), notifyEmails: list(notify) }))
      setMessage(enabled ? 'Saved. The Onboarding Autopilot checks every 30 minutes.' : 'Saved. The Onboarding Autopilot is off.')
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card>
      <div className="stack">
        <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
          <h2 style={{ margin: 0 }}>🤖 Onboarding Autopilot</h2>
          <div className="row" style={{ gap: 8 }}>
            <Badge tone={rules.enabled ? 'primary' : 'neutral'}>{rules.enabled ? 'On · checks every 30 minutes' : 'Off'}</Badge>
            <Button size="sm" variant="ghost" aria-expanded={open} onClick={() => setOpen(!open)}>
              {open ? 'Hide' : 'Set up'}
            </Button>
          </div>
        </div>
        <p className="muted" style={{ margin: 0 }}>
          Drives every active packet for you: follows up with task owners who haven’t started a day after getting a task, reminds them before and on the due date, escalates overdue tasks, nudges new hires about
          their portal, reminds approvers, chases trainers to pick induction times (and sends the Meet invites), and emails a Day-1 readiness
          check. It only sends emails and invites — it never changes owners, cancels tasks or signs off Day 1.
        </p>
        {open && (
          <>
            <div>
              {panel.account ? (
                <span>
                  ✉️ Sends from <strong>{panel.account}</strong> (shared with the hiring Autopilot){' '}
                  <a href={autopilotConnectUrl('/onboarding')}>Change</a>
                </span>
              ) : (
                <span className="row" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                  <span>It needs a Google account to send from (e.g. hr@codewalnut.com).</span>
                  <Button size="sm" onClick={() => window.location.assign(autopilotConnectUrl('/onboarding', true))}>
                    🔗 Connect the account it sends from
                  </Button>
                </span>
              )}
            </div>
            <div className="onb-grid">
              {num('followUpDays', 'Remind owners who haven’t started after (days)', 14)}
              {num('remindBeforeDays', 'Remind owners this many days before the due date', 14)}
              {num('escalateAfterDays', 'Escalate when this many days overdue', 30)}
              {num('approvalAfterHours', 'Remind approvers after (hours)', 240)}
              {num('day1Days', 'Day-1 check this many days before joining', 14)}
            </div>
            <label className="field">
              Escalate overdue tasks to (emails)
              <input className="input" aria-label="Escalate to" value={escalate} onChange={(e) => setEscalate(e.target.value)} placeholder="hr@…, manager@…" />
            </label>
            <label className="field">
              Send the digest and Day-1 check to (emails)
              <input className="input" aria-label="Digest to" value={notify} onChange={(e) => setNotify(e.target.value)} />
            </label>
            <label className="row" style={{ gap: 6 }}>
              <input type="checkbox" checked={rules.nudgeNewHire} onChange={(e) => set({ nudgeNewHire: e.target.checked })} /> Nudge new hires
              about portal steps (every 3 days, from 2 weeks before joining)
            </label>
            <label className="row" style={{ gap: 6 }}>
              <input type="checkbox" checked={rules.inductionFollowup} onChange={(e) => set({ inductionFollowup: e.target.checked })} />{' '}
              Chase trainers to pick induction times, and send Meet invites for accepted times
            </label>
            <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
              <Button disabled={busy} onClick={() => void save(!rules.enabled)}>
                {rules.enabled ? 'Turn off' : 'Turn on'}
              </Button>
              <Button variant="secondary" disabled={busy} onClick={() => void save()}>
                Save rules
              </Button>
              <Button
                variant="ghost"
                disabled={busy || !rules.enabled}
                onClick={() => {
                  setBusy(true)
                  void runOnboardingAutopilot()
                    .then((r) => setMessage(r.message))
                    .catch((e: Error) => setError(e.message))
                    .finally(() => {
                      setBusy(false)
                      load()
                    })
                }}
              >
                Run now
              </Button>
            </div>
            {message && <div className="alert alert-info">{message}</div>}
            {error && (
              <p role="alert" className="alert alert-error">
                {error}
              </p>
            )}
            <h3 style={{ margin: 0 }}>What it did</h3>
            {panel.recent.length === 0 ? (
              <p className="muted">Nothing yet.</p>
            ) : (
              <ul className="inbox-list">
                {panel.recent.slice(0, 30).map((a) => (
                  <li key={a.id}>
                    {a.status === 'FAILED' ? '⚠ ' : ''}
                    <strong>{a.label}</strong>
                    {a.newHireName ? ` · ${a.newHireName}` : ''} <span className="muted">{new Date(a.createdAt).toLocaleString()}</span>
                    <div className="muted">{a.detail}</div>
                  </li>
                ))}
              </ul>
            )}
            {panel.account && <InboxPanel returnTo="/onboarding" />}
          </>
        )}
      </div>
    </Card>
  )
}
