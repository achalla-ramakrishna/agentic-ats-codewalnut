import type { ReactNode } from 'react'
import type { AutopilotRules as Rules } from '../api/autopilot'
import type { Reviewer } from '../api/aiReviews'
import type { Interviewer } from '../api/interviewers'
import type { TakeHomeTemplate } from '../api/takeHome'
import { Button } from './ui'
import './AutopilotRules.css'

/**
 * PIPE-47: the Autopilot's rules as a short, numbered flow: each step says when it happens and who does it, with
 * dropdowns for people and a Skill → Interviewer table for the personal interview.
 */
export function AutopilotRules({
  rules,
  set,
  interviewers,
  reviewers,
  templates,
  emails,
  setEmails,
}: {
  rules: Rules
  set: (patch: Partial<Rules>) => void
  interviewers: Interviewer[]
  reviewers: Reviewer[]
  templates: TakeHomeTemplate[]
  emails: { digest: string; evaluation: string; hire: string }
  setEmails: (patch: Partial<{ digest: string; evaluation: string; hire: string }>) => void
}) {
  const label = (p: Interviewer) => (p.skills.length ? `${p.name} (${p.skills.join(', ')})` : p.name)
  const number = (key: keyof Rules, aria: string, suffix = '') => (
    <span className="ap-inline">
      <input
        type="number"
        min={0}
        max={100}
        value={rules[key] as number}
        onChange={(e) => set({ [key]: Number(e.target.value) } as Partial<Rules>)}
        aria-label={aria}
      />
      {suffix}
    </span>
  )

  return (
    <div className="ap-flow">
      <Step n={1} title="☕ AI Coffee Chat" note="the 15-minute introductory call" on={rules.coffeeChat} toggle={(v) => set({ coffeeChat: v })}>
        <Line>
          Send when the résumé matches the job at least {number('resumeMin', 'Résumé match to start', '%')}
          <span className="muted">(0 = don't wait for a résumé score)</span>
        </Line>
        <Line>Go on when the Coffee Chat scores at least {number('chatMin', 'Coffee Chat score to go on')}</Line>
      </Step>

      <Step n={2} title="🧠 AI interview" on={rules.aiInterview} toggle={(v) => set({ aiInterview: v })}>
        <Line>
          Go on when
          <select
            value={rules.needReviewer ? 'reviewer' : 'score'}
            onChange={(e) => set({ needReviewer: e.target.value === 'reviewer' })}
            aria-label="AI interview: go on when"
          >
            <option value="reviewer">a reviewer says Select</option>
            <option value="score">the AI score is high enough</option>
          </select>
          {!rules.needReviewer && number('interviewMin', 'AI interview score to go on')}
        </Line>
        {rules.needReviewer && (
          <Line>
            Reviewed by
            <People
              people={reviewers.map((r) => ({ email: r.email, label: `${r.name} (${r.toReview} waiting)` }))}
              value={rules.reviewers}
              onChange={(reviewers) => set({ reviewers })}
              add="+ Add reviewer"
              aria="Reviewer"
            />
            <span className="muted">each interview goes to whoever has fewest waiting</span>
          </Line>
        )}
      </Step>

      <Step
        n={3}
        title="💻 Coding assignment"
        on={!!rules.codingTemplate}
        toggle={(v) => set({ codingTemplate: v ? rules.codingTemplate ?? 'REPAIR' : null })}
      >
        <Line>
          Send
          <select value={rules.codingTemplate ?? 'REPAIR'} onChange={(e) => set({ codingTemplate: e.target.value })} aria-label="Coding assignment">
            <option value="REPAIR">Repair: fix an existing app</option>
            <option value="GREENFIELD">Greenfield: build from a spec</option>
          </select>
          from
          <input
            className="ap-short"
            value={rules.codingRevision ?? 'main'}
            onChange={(e) => set({ codingRevision: e.target.value })}
            aria-label="Coding start from"
          />
          reviewed by
          <select value={rules.codingReviewer ?? ''} onChange={(e) => set({ codingReviewer: e.target.value || null })} aria-label="Coding reviewer">
            <option value="">the hiring team</option>
            {interviewers.map((p) => (
              <option key={p.email} value={p.email}>
                {p.name}
              </option>
            ))}
          </select>
        </Line>
        {templates
          .filter((t) => t.key === (rules.codingTemplate ?? 'REPAIR'))
          .map((t) => (
            <div key={t.key} className="ap-repo">
              <div>
                📦{' '}
                <a href={t.repoUrl} target="_blank" rel="noreferrer">
                  {t.repoUrl.replace('https://github.com/', '')}
                </a>{' '}
                ·{' '}
                <a href={`${t.repoUrl}/commits`} target="_blank" rel="noreferrer">
                  latest commits
                </a>{' '}
                <span className="muted">(copy one into “from” so every candidate gets the same code)</span>
              </div>
              <div>{t.summary}</div>
              <div className="muted">
                <strong>Stack:</strong> {t.stack}
              </div>
              <div className="muted">
                <strong>Time:</strong> {t.timebox} · cap set to {t.defaultHours} hours, due in 5 days
              </div>
              <div className="muted">
                <strong>They hand in:</strong> {t.handIn.join(' · ')}
              </div>
            </div>
          ))}
        <Line>Go on when the review says Hire</Line>
      </Step>

      <Step n={4} title="🤝 Personal interview on Google Meet">
        <span className="muted">Who interviews depends on the skill the opening and the candidate need:</span>
        <table className="ap-map">
          <thead>
            <tr>
              <th>Skill</th>
              <th>Interviewer</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {rules.skillMap.map((row, i) => (
              <tr key={i}>
                <td>
                  <input
                    value={row.skill}
                    placeholder="e.g. Java"
                    onChange={(e) => set({ skillMap: rules.skillMap.map((r, j) => (j === i ? { ...r, skill: e.target.value } : r)) })}
                    aria-label={`Skill ${i + 1}`}
                  />
                </td>
                <td>
                  <select
                    value={row.email}
                    onChange={(e) => set({ skillMap: rules.skillMap.map((r, j) => (j === i ? { ...r, email: e.target.value } : r)) })}
                    aria-label={`Interviewer for skill ${i + 1}`}
                  >
                    <option value="">Choose…</option>
                    {interviewers.map((p) => (
                      <option key={p.email} value={p.email}>
                        {label(p)}
                      </option>
                    ))}
                  </select>
                </td>
                <td>
                  <button
                    type="button"
                    className="link-button"
                    onClick={() => set({ skillMap: rules.skillMap.filter((_, j) => j !== i) })}
                    aria-label={`Remove skill ${i + 1}`}
                  >
                    ✕
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        <div>
          <Button size="sm" variant="secondary" onClick={() => set({ skillMap: [...rules.skillMap, { skill: '', email: '' }] })}>
            + Add skill
          </Button>
        </div>
        <Line>
          When no skill matches
          <select
            value={rules.fallbackInterviewer ?? ''}
            onChange={(e) => set({ fallbackInterviewer: e.target.value || null })}
            aria-label="Fallback interviewer"
          >
            <option value="">wait for a person</option>
            {interviewers.map((p) => (
              <option key={p.email} value={p.email}>
                {p.name}
              </option>
            ))}
          </select>
        </Line>
        <Line>
          Length
          <select value={rules.interviewMinutes} onChange={(e) => set({ interviewMinutes: Number(e.target.value) })} aria-label="Interview length">
            {[30, 45, 60, 90].map((m) => (
              <option key={m} value={m}>
                {m} min
              </option>
            ))}
          </select>
          · also invite
          <select value={rules.schedulerEmail ?? ''} onChange={(e) => set({ schedulerEmail: e.target.value || null })} aria-label="Also invite">
            <option value="">nobody else</option>
            {interviewers.map((p) => (
              <option key={p.email} value={p.email}>
                {p.name}
              </option>
            ))}
          </select>
        </Line>
        <span className="muted">The candidate gives their free times; the Meet is booked when the interviewer is free.</span>
      </Step>

      <Step n={5} title="📋 Evaluation sheet">
        <Line>
          Send to
          <input
            className="ap-wide"
            value={emails.evaluation}
            onChange={(e) => setEmails({ evaluation: e.target.value })}
            aria-label="Evaluation sheet to"
            placeholder="you@codewalnut.com"
          />
        </Line>
        <Line>
          If recommended to hire, also to
          <input
            className="ap-wide"
            value={emails.hire}
            onChange={(e) => setEmails({ hire: e.target.value })}
            aria-label="If hire, also send to"
            placeholder="angel@…, nattu@…"
          />
        </Line>
      </Step>

      <Step n={6} title="✉️ Saying no kindly" on={rules.rejectEnabled} toggle={(v) => set({ rejectEnabled: v })}>
        <Line>
          Propose a kind rejection when a reviewer says Don't progress, the coding review says No hire, the interviewers say no, or an AI
          score is below {number('rejectBelow', 'AI score below which they don’t make it')}
        </Line>
        <Line>
          Missed deadlines: one reminder per link (never at the weekend), then one second chance — the link open 2 more days, or a short live
          exercise on reply. Only if that is missed too is closing as “assessment not completed” proposed. A missed Coffee Chat is never a
          reason to reject; it’s flagged for you.
        </Line>
        <Line>
          <label className="ap-inline">
            <input type="checkbox" checked={rules.rejectAsk} onChange={(e) => set({ rejectAsk: e.target.checked })} />
            Ask me before sending each one (recommended)
          </label>
        </Line>
      </Step>

      <div className="ap-line ap-digest">
        📬 Email a digest of what it did to
        <input
          className="ap-wide"
          value={emails.digest}
          onChange={(e) => setEmails({ digest: e.target.value })}
          aria-label="Email the digest to"
          placeholder="you@codewalnut.com"
        />
      </div>
    </div>
  )
}

function Step({
  n,
  title,
  note,
  on,
  toggle,
  children,
}: {
  n: number
  title: string
  note?: string
  on?: boolean
  toggle?: (on: boolean) => void
  children: ReactNode
}) {
  return (
    <section className={`ap-step${on === false ? ' off' : ''}`} aria-label={title}>
      <div className="ap-step-head">
        <span className="ap-num">{n}</span>
        <strong>{title}</strong>
        {note && <span className="muted">· {note}</span>}
        {toggle && (
          <select value={on ? 'on' : 'off'} onChange={(e) => toggle(e.target.value === 'on')} aria-label={`${title}: on or off`}>
            <option value="on">On</option>
            <option value="off">Skip</option>
          </select>
        )}
      </div>
      {on !== false && <div className="ap-step-body">{children}</div>}
    </section>
  )
}

function Line({ children }: { children: ReactNode }) {
  return <div className="ap-line">{children}</div>
}

/** A list of dropdowns, one per person, with + Add and ✕. */
export function People({
  people,
  value,
  onChange,
  add,
  aria,
}: {
  people: { email: string; label: string }[]
  value: string[]
  onChange: (emails: string[]) => void
  add: string
  aria: string
}) {
  return (
    <span className="ap-people">
      {value.map((email, i) => (
        <span key={i} className="ap-inline">
          <select
            value={email}
            onChange={(e) => onChange(value.map((x, j) => (j === i ? e.target.value : x)))}
            aria-label={`${aria} ${i + 1}`}
          >
            <option value="">Choose…</option>
            {people.map((p) => (
              <option key={p.email} value={p.email}>
                {p.label}
              </option>
            ))}
          </select>
          <button type="button" className="link-button" onClick={() => onChange(value.filter((_, j) => j !== i))} aria-label={`Remove ${aria} ${i + 1}`}>
            ✕
          </button>
        </span>
      ))}
      <Button size="sm" variant="secondary" onClick={() => onChange([...value, ''])}>
        {add}
      </Button>
    </span>
  )
}
