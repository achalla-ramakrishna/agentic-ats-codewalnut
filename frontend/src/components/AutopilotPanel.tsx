import { useCallback, useEffect, useState } from 'react'
import {
  approveAllAutopilot,
  approveAutopilot,
  autopilotConnectUrl,
  dismissAutopilot,
  getAutopilot,
  runAutopilot,
  saveAutopilot,
  type AutopilotRules as Rules,
  type AutopilotView,
} from '../api/autopilot'
import { listInterviewers, type Interviewer } from '../api/interviewers'
import { AutopilotRules } from './AutopilotRules'
import { takeHomeTemplates, type TakeHomeTemplate } from '../api/takeHome'
import { listReviewers, type Reviewer } from '../api/aiReviews'
import { Badge, Button, Card } from './ui'
import { InboxPanel } from './InboxPanel'
import { ScoutProcess } from './ScoutProcess'

const when = (iso: string) =>
  new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit', timeZone: 'Asia/Kolkata' })

/**
 * INT-61: Scout runs the fixed hiring process of this opening, on or off with one button. PIPE-43: the older Autopilot with rules of its
 * own, for an opening Scout doesn't run. It moves candidates forward on its own every 30 minutes (Coffee Chat → AI interview →
 * coding assignment → personal interview booked on Google Meet), reminds, and sends soft rejections (after your
 * approval unless you turn that off), emailing you a short digest.
 */
export function AutopilotPanel({ jobId }: { jobId: string }) {
  const [view, setView] = useState<AutopilotView | null>(null)
  const [rules, setRules] = useState<Rules | null>(null)
  const [interviewers, setInterviewers] = useState<Interviewer[]>([])
  const [reviewers, setReviewers] = useState<Reviewer[]>([])
  const [templates, setTemplates] = useState<TakeHomeTemplate[]>([])
  const [notify, setNotify] = useState('')
  const [evalTo, setEvalTo] = useState('')
  const [hireTo, setHireTo] = useState('')
  const [busy, setBusy] = useState(false)
  const [version, setVersion] = useState(0)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(() => {
    const r = new URLSearchParams(window.location.search).get('autopilot')
    return r === 'connected'
      ? 'Connected: the Autopilot now sends from that Google account.'
      : r === 'no-refresh-token'
        ? "Google didn't give lasting access. Remove the app under myaccount.google.com → Security → Third-party access, then connect again."
        : null
  })

  const load = useCallback(() => {
    getAutopilot(jobId)
      .then((v) => {
        setView(v)
        setRules(v.rules)
        setNotify(v.rules.notifyEmails.join(', '))
        setEvalTo(v.rules.evaluationTo.join(', '))
        setHireTo(v.rules.hireTo.join(', '))
      })
      .catch((e: Error) => setError(e.message))
  }, [jobId])
  useEffect(load, [load])
  useEffect(() => {
    listInterviewers(jobId).then(setInterviewers).catch(() => setInterviewers([]))
    listReviewers().then(setReviewers).catch(() => setReviewers([]))
    takeHomeTemplates().then(setTemplates).catch(() => setTemplates([]))
  }, [jobId])

  async function run(work: () => Promise<string | void>) {
    setBusy(true)
    setError(null)
    try {
      const m = await work()
      if (m) setMessage(m)
      load()
      setVersion((v) => v + 1)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong')
    } finally {
      setBusy(false)
    }
  }

  if (error && !view)
    return (
      <p role="alert" className="alert alert-error">
        {error}
      </p>
    )
  if (!view || !rules) return <p className="muted">Loading…</p>

  const set = (patch: Partial<Rules>) => setRules({ ...rules, ...patch })
  const scout = view.rules.enabled && view.rules.fixedProcess
  const older = view.rules.enabled && !scout

  return (
    <div className="stack">
      <ScoutProcess
        jobId={jobId}
        on={scout}
        busy={busy}
        canStart={!!view.accountEmail}
        version={version}
        onSwitch={(on) =>
          void run(async () => {
            // Only the switch is saved: what somebody typed in the older rules below isn't.
            await saveAutopilot(jobId, { ...view.rules, enabled: on, fixedProcess: on })
            return on ? 'Scout is on. It looks every 30 minutes, and you get an email with what it did.' : 'Scout is off. Nothing goes out by itself.'
          })
        }
      />
      <Card>
        <div className="stack" style={{ gap: 8 }}>
          <div>
            {view.accountEmail ? (
              <span>
                ✉️ Sends email and Meet invites from <strong>{view.accountEmail}</strong>{' '}
                <a href={autopilotConnectUrl(`/jobs/${jobId}?tab=autopilot`)}>Change</a>
              </span>
            ) : (
              <span className="row" style={{ gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                <span>It needs a Google account to send from while nobody is signed in (e.g. hiring@codewalnut.com).</span>
                <Button size="sm" disabled={!view.canConnect} onClick={() => window.location.assign(autopilotConnectUrl(`/jobs/${jobId}?tab=autopilot`, true))}>
                  🔗 Connect the account it sends from
                </Button>
              </span>
            )}
          </div>
          {view.accountEmail && <InboxPanel returnTo={`/jobs/${jobId}?tab=autopilot`} />}
          {message && <div className="alert alert-info">{message}</div>}
          {error && (
            <p role="alert" className="alert alert-error">
              {error}
            </p>
          )}
        </div>
      </Card>

      {view.proposals.length > 0 && (
        <Card>
          <div className="stack" style={{ gap: 6 }}>
            <div className="row" style={{ justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
              <h3 style={{ margin: 0 }}>Soft rejections waiting for you ({view.proposals.length})</h3>
              <Button
                size="sm"
                disabled={busy}
                onClick={() =>
                  run(async () => {
                    if (!window.confirm(`Send ${view.proposals.length} soft rejection emails and move them to Rejected?`)) return
                    const r = await approveAllAutopilot(jobId)
                    return `Sent ${r.approved} soft rejection${r.approved === 1 ? '' : 's'}.`
                  })
                }
              >
                ✉️ Send all ({view.proposals.length})
              </Button>
            </div>
            {view.proposals.map((p) => (
              <div key={p.id} className="row" style={{ justifyContent: 'space-between', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                <span>
                  <strong>{p.candidateName}</strong> <span className="muted">· {p.detail?.replace(/^Proposed: /, '')}</span>
                </span>
                <span className="row" style={{ gap: 6 }}>
                  <Button size="sm" variant="secondary" disabled={busy} onClick={() => run(async () => (await approveAutopilot(p.id), `Sent ${p.candidateName} a soft rejection.`))}>
                    Send rejection
                  </Button>
                  <Button size="sm" variant="ghost" disabled={busy} onClick={() => run(async () => (await dismissAutopilot(p.id), `Kept ${p.candidateName} in the process.`))}>
                    Keep them
                  </Button>
                </span>
              </div>
            ))}
          </div>
        </Card>
      )}

      {!scout && (
      <Card>
        <details open={older}>
          <summary>
            <strong>Older Autopilot</strong> {older ? <Badge tone="primary">On · checks every 30 minutes</Badge> : <span className="muted">Off</span>}
          </summary>
          <div className="stack" style={{ gap: 10, marginTop: 10 }}>
            <p className="muted" style={{ margin: 0 }}>
              The way before Scout, with its own order and rules: Coffee Chat, AI interview, coding assignment, then the personal interview, with
              reminders and soft rejections. Turning Scout on replaces it.
            </p>
            <div className="row" style={{ justifyContent: 'space-between', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
              <h3 style={{ margin: 0 }}>Rules</h3>
              <label className="row" style={{ gap: 6, alignItems: 'center' }}>
                <strong>Autopilot</strong>
                <select value={rules.enabled ? 'on' : 'off'} onChange={(e) => set({ enabled: e.target.value === 'on' })} aria-label="Autopilot on or off">
                  <option value="off">Off</option>
                  <option value="on">On for this opening</option>
                </select>
              </label>
            </div>
            <AutopilotRules
              rules={rules}
              set={set}
              interviewers={interviewers}
              reviewers={reviewers}
              templates={templates}
              emails={{ digest: notify, evaluation: evalTo, hire: hireTo }}
              setEmails={(e: Partial<{ digest: string; evaluation: string; hire: string }>) => {
                if (e.digest !== undefined) setNotify(e.digest)
                if (e.evaluation !== undefined) setEvalTo(e.evaluation)
                if (e.hire !== undefined) setHireTo(e.hire)
              }}
            />
            <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
              <Button
                disabled={busy}
                onClick={() =>
                  run(async () => {
                    const list = (x: string) => x.split(',').map((v) => v.trim()).filter(Boolean)
                    await saveAutopilot(jobId, {
                      ...rules,
                      fixedProcess: false,
                      reviewers: rules.reviewers.filter(Boolean),
                      skillMap: rules.skillMap.filter((r) => r.skill.trim() && r.email),
                      notifyEmails: list(notify),
                      evaluationTo: list(evalTo),
                      hireTo: list(hireTo),
                    })
                    return rules.enabled ? 'Saved. The Autopilot is on and checks every 30 minutes.' : 'Saved. The Autopilot is off.'
                  })
                }
              >
                Save rules
              </Button>
              <Button variant="secondary" disabled={busy || !view.rules.enabled} onClick={() => run(async () => (await runAutopilot(jobId)).message)}>
                ▶ Run now
              </Button>
            </div>
          </div>
        </details>
      </Card>
      )}

      <Card>
        <h3 style={{ marginTop: 0 }}>Activity</h3>
        {view.activity.length === 0 ? (
          <p className="muted" style={{ margin: 0 }}>Nothing yet.</p>
        ) : (
          <div style={{ overflowX: 'auto' }}>
            <table className="table" style={{ width: '100%' }}>
              <tbody>
                {view.activity.map((a) => (
                  <tr key={a.id}>
                    <td className="muted" style={{ whiteSpace: 'nowrap' }}>
                      {when(a.createdAt)}
                    </td>
                    <td>{a.label}</td>
                    <td>
                      <strong>{a.candidateName}</strong>
                    </td>
                    <td className={a.status === 'FAILED' ? 'alert-error' : 'muted'}>{a.detail}</td>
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
