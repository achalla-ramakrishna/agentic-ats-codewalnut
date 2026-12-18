import { useCallback, useEffect, useState } from 'react'
import {
  approveAllAutopilot,
  approveAutopilot,
  autopilotConnectUrl,
  dismissAutopilot,
  getAutopilot,
  runAutopilot,
  saveAutopilot,
  type AutopilotRules,
  type AutopilotView,
} from '../api/autopilot'
import { handsOnInterviewers, type HandsOnPerson } from '../api/handsOn'
import { InterviewerPicker } from './InterviewerPicker'
import { listReviewers, type Reviewer } from '../api/aiReviews'
import { Badge, Button, Card } from './ui'

const when = (iso: string) =>
  new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit', timeZone: 'Asia/Kolkata' })

/**
 * PIPE-43: the hiring Autopilot. It moves candidates forward on its own every 30 minutes (Coffee Chat → AI interview →
 * coding assignment → personal interview booked on Google Meet), reminds, and sends soft rejections (after your
 * approval unless you turn that off), emailing you a short digest.
 */
export function AutopilotPanel({ jobId }: { jobId: string }) {
  const [view, setView] = useState<AutopilotView | null>(null)
  const [rules, setRules] = useState<AutopilotRules | null>(null)
  const [people, setPeople] = useState<HandsOnPerson[]>([])
  const [reviewers, setReviewers] = useState<Reviewer[]>([])
  const [notify, setNotify] = useState('')
  const [evalTo, setEvalTo] = useState('')
  const [hireTo, setHireTo] = useState('')
  const [busy, setBusy] = useState(false)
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
    handsOnInterviewers().then(setPeople).catch(() => setPeople([]))
    listReviewers().then(setReviewers).catch(() => setReviewers([]))
  }, [])

  async function run(work: () => Promise<string | void>) {
    setBusy(true)
    setError(null)
    try {
      const m = await work()
      if (m) setMessage(m)
      load()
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

  const set = (patch: Partial<AutopilotRules>) => setRules({ ...rules, ...patch })
  const num = (key: keyof AutopilotRules, label: string) => (
    <label className="row" style={{ gap: 6, alignItems: 'center' }}>
      <input
        type="number"
        min={0}
        max={100}
        style={{ width: 64 }}
        value={rules[key] as number}
        onChange={(e) => set({ [key]: Number(e.target.value) } as Partial<AutopilotRules>)}
        aria-label={label}
      />
      {label}
    </label>
  )

  return (
    <div className="stack">
      <Card>
        <div className="stack" style={{ gap: 8 }}>
          <div className="row" style={{ justifyContent: 'space-between', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
            <h3 style={{ margin: 0 }}>🤖 Hiring Autopilot</h3>
            <Badge tone={view.rules.enabled ? 'primary' : 'neutral'}>{view.rules.enabled ? 'On · checks every 30 minutes' : 'Off'}</Badge>
          </div>
          <p className="muted" style={{ margin: 0 }}>
            Moves candidates forward on its own: Coffee Chat → AI interview → coding assignment → personal interview booked on Google Meet
            in a slot the interviewers are free, with reminders and soft rejections. You get an email digest. It never moves anyone past
            Selected for interview: Shortlisted and offers stay with you.
          </p>
          <div>
            {view.accountEmail ? (
              <span>
                ✉️ Sends email and Meet invites from <strong>{view.accountEmail}</strong>{' '}
                <a href={autopilotConnectUrl(`/jobs/${jobId}?tab=autopilot`)}>Change</a>
              </span>
            ) : (
              <span className="row" style={{ gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                <span>It needs a Google account to send from while nobody is signed in (e.g. hiring@codewalnut.com).</span>
                <Button size="sm" disabled={!view.canConnect} onClick={() => window.location.assign(autopilotConnectUrl(`/jobs/${jobId}?tab=autopilot`))}>
                  🔗 Connect the account it sends from
                </Button>
              </span>
            )}
          </div>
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

      <Card>
        <div className="stack" style={{ gap: 10 }}>
          <h3 style={{ margin: 0 }}>Rules</h3>
          <label className="row" style={{ gap: 6, alignItems: 'center' }}>
            <input type="checkbox" checked={rules.enabled} onChange={(e) => set({ enabled: e.target.checked })} />
            <strong>Autopilot on for this opening</strong>
          </label>
          <fieldset className="stack" style={{ gap: 4, border: 0, padding: 0, margin: 0 }}>
            <legend style={{ fontWeight: 600 }}>Steps</legend>
            {num('resumeMin', '% minimum résumé match to start (0 = don’t wait for a résumé score)')}
            <label className="row" style={{ gap: 6, alignItems: 'center' }}>
              <input type="checkbox" checked={rules.coffeeChat} onChange={(e) => set({ coffeeChat: e.target.checked })} />
              ☕ AI Coffee Chat first (the 15-minute introductory call)
            </label>
            {rules.coffeeChat && num('chatMin', 'Coffee Chat score to go on')}
            <label className="row" style={{ gap: 6, alignItems: 'center' }}>
              <input type="checkbox" checked={rules.aiInterview} onChange={(e) => set({ aiInterview: e.target.checked })} />
              🧠 Then the AI interview (AI Tech Interview)
            </label>
            {rules.aiInterview && (
              <>
                <label className="row" style={{ gap: 6, alignItems: 'center' }}>
                  <input type="checkbox" checked={rules.needReviewer} onChange={(e) => set({ needReviewer: e.target.checked })} />
                  Wait for a reviewer to say Select
                </label>
                {rules.needReviewer && (
                  <div className="stack" style={{ gap: 4, marginLeft: 22 }}>
                    <span className="muted" style={{ fontSize: 12 }}>
                      Reviewers: each submitted AI interview goes to one of them (skills that fit first, then whoever has fewest waiting), who is emailed.
                    </span>
                    <div className="interviewer-grid">
                      {reviewers.map((r) => (
                        <label key={r.email} className={`interviewer-card${rules.reviewers.includes(r.email) ? ' picked' : ''}`}>
                          <span className="row" style={{ gap: 6, alignItems: 'center' }}>
                            <input
                              type="checkbox"
                              checked={rules.reviewers.includes(r.email)}
                              onChange={() =>
                                set({
                                  reviewers: rules.reviewers.includes(r.email)
                                    ? rules.reviewers.filter((x) => x !== r.email)
                                    : [...rules.reviewers, r.email],
                                })
                              }
                              aria-label={`Reviewer ${r.name}`}
                            />
                            <strong>{r.name}</strong>
                          </span>
                          <span className="muted" style={{ fontSize: 12 }}>
                            {r.toReview} waiting · {r.reviewed} reviewed
                          </span>
                        </label>
                      ))}
                    </div>
                  </div>
                )}
                {!rules.needReviewer && num('interviewMin', 'AI interview score to go on')}
              </>
            )}
            <label className="row" style={{ gap: 6, alignItems: 'center', flexWrap: 'wrap' }}>
              💻 Coding assignment:
              <select
                value={rules.codingTemplate ?? ''}
                onChange={(e) => set({ codingTemplate: e.target.value || null })}
                aria-label="Coding assignment"
              >
                <option value="">None</option>
                <option value="REPAIR">Repair: fix an existing app</option>
                <option value="GREENFIELD">Greenfield: build from a spec</option>
              </select>
              {rules.codingTemplate && (
                <>
                  from
                  <input
                    style={{ width: 90 }}
                    value={rules.codingRevision ?? 'main'}
                    onChange={(e) => set({ codingRevision: e.target.value })}
                    aria-label="Coding start from"
                  />
                  reviewed by
                  <select value={rules.codingReviewer ?? ''} onChange={(e) => set({ codingReviewer: e.target.value || null })} aria-label="Coding reviewer">
                    <option value="">Hiring team</option>
                    {people.map((p) => (
                      <option key={p.email} value={p.email}>
                        {p.name}
                      </option>
                    ))}
                  </select>
                </>
              )}
            </label>
          </fieldset>
          <fieldset className="stack" style={{ gap: 4, border: 0, padding: 0, margin: 0 }}>
            <legend style={{ fontWeight: 600 }}>🤝 Personal interview on Google Meet</legend>
            <span className="muted" style={{ fontSize: 12 }}>
              Tick everyone who may take this opening's interviews. For each candidate the Autopilot picks those whose skills match the opening and
              the candidate's résumé, least busy first.
            </span>
            <InterviewerPicker jobId={jobId} selected={rules.interviewers} onChange={(interviewers) => set({ interviewers })} canEditSkills />
            <div className="row" style={{ gap: 12, flexWrap: 'wrap', alignItems: 'center' }}>
              <label className="row" style={{ gap: 6, alignItems: 'center' }}>
                <input type="checkbox" checked={rules.pickBySkill} onChange={(e) => set({ pickBySkill: e.target.checked })} />
                Pick by skill
              </label>
              <label className="row" style={{ gap: 6, alignItems: 'center' }}>
                Interviewers per interview
                <select
                  value={rules.interviewersPerInterview}
                  onChange={(e) => set({ interviewersPerInterview: Number(e.target.value) })}
                  aria-label="Interviewers per interview"
                  disabled={!rules.pickBySkill}
                >
                  {[1, 2, 3].map((n) => (
                    <option key={n} value={n}>
                      {n}
                    </option>
                  ))}
                </select>
              </label>
            </div>
            <div className="row" style={{ gap: 12, flexWrap: 'wrap', alignItems: 'center' }}>
              <label className="row" style={{ gap: 6, alignItems: 'center' }}>
                Length
                <select value={rules.interviewMinutes} onChange={(e) => set({ interviewMinutes: Number(e.target.value) })} aria-label="Interview length">
                  {[30, 45, 60, 90].map((m) => (
                    <option key={m} value={m}>
                      {m} min
                    </option>
                  ))}
                </select>
              </label>
              <label className="row" style={{ gap: 6, alignItems: 'center' }}>
                Also invite
                <select value={rules.schedulerEmail ?? ''} onChange={(e) => set({ schedulerEmail: e.target.value || null })} aria-label="Also invite">
                  <option value="">Nobody else</option>
                  {people.map((p) => (
                    <option key={p.email} value={p.email}>
                      {p.name}
                    </option>
                  ))}
                </select>
              </label>
            </div>
            <span className="muted" style={{ fontSize: 12 }}>
              Candidates give their free times; the Autopilot books the first slot the interviewers are free (3 hours ahead at the earliest).
            </span>
          </fieldset>
          <fieldset className="stack" style={{ gap: 4, border: 0, padding: 0, margin: 0 }}>
            <legend style={{ fontWeight: 600 }}>✉️ Soft rejections</legend>
            <label className="row" style={{ gap: 6, alignItems: 'center' }}>
              <input type="checkbox" checked={rules.rejectEnabled} onChange={(e) => set({ rejectEnabled: e.target.checked })} />
              Send a kind rejection when someone doesn't make it
            </label>
            {rules.rejectEnabled && (
              <>
                {num('rejectBelow', 'AI score below which they don’t make it')}
                <span className="muted" style={{ fontSize: 12 }}>
                  Also: a reviewer says Don't progress, the coding review says No hire, or they don't take a test within 2 days of the due date.
                  Scores between the two bars wait for a person.
                </span>
                <label className="row" style={{ gap: 6, alignItems: 'center' }}>
                  <input type="checkbox" checked={rules.rejectAsk} onChange={(e) => set({ rejectAsk: e.target.checked })} />
                  Ask me before sending each batch (recommended)
                </label>
              </>
            )}
          </fieldset>
          <fieldset className="stack" style={{ gap: 4, border: 0, padding: 0, margin: 0 }}>
            <legend style={{ fontWeight: 600 }}>📋 Evaluation sheet after the personal interview</legend>
            <span className="muted" style={{ fontSize: 12 }}>
              Once the interviewers give feedback, the sheet (résumé match, Coffee Chat, AI interview and reviewers, coding assignment, interview
              feedback) is emailed. If they recommend hiring, it also goes to the people who take it forward.
            </span>
            <label className="stack" style={{ gap: 4 }}>
              <span>Send it to</span>
              <input value={evalTo} onChange={(e) => setEvalTo(e.target.value)} aria-label="Evaluation sheet to" placeholder="you@codewalnut.com" />
            </label>
            <label className="stack" style={{ gap: 4 }}>
              <span>If they recommend hiring, also send it to</span>
              <input value={hireTo} onChange={(e) => setHireTo(e.target.value)} aria-label="If hire, also send to" placeholder="angel@…, nattu@…" />
            </label>
          </fieldset>
          <label className="stack" style={{ gap: 4 }}>
            <span style={{ fontWeight: 600 }}>Email the digest to</span>
            <input value={notify} onChange={(e) => setNotify(e.target.value)} aria-label="Email the digest to" placeholder="you@codewalnut.com, angel@…" />
          </label>
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <Button
              disabled={busy}
              onClick={() =>
                run(async () => {
                  await saveAutopilot(jobId, {
                    ...rules,
                    notifyEmails: notify.split(',').map((x) => x.trim()).filter(Boolean),
                    evaluationTo: evalTo.split(',').map((x) => x.trim()).filter(Boolean),
                    hireTo: hireTo.split(',').map((x) => x.trim()).filter(Boolean),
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
      </Card>

      <Card>
        <h3 style={{ marginTop: 0 }}>Activity</h3>
        {view.activity.length === 0 ? (
          <p className="muted" style={{ margin: 0 }}>Nothing yet.</p>
        ) : (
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
        )}
      </Card>
    </div>
  )
}
