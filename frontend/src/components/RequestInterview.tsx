import { useEffect, useState } from 'react'
import { handsOnInterviewers, type HandsOnPerson } from '../api/handsOn'
import { fillTemplate, IR_TEMPLATES, requestInterviews } from '../api/interviewRequests'
import { listInterviewers, type Interviewer } from '../api/interviewers'
import { People } from './AutopilotRules'
import { Button } from './ui'

/**
 * PIPE-40: send the ticked candidates' profiles to the interviewers for a personal interview. Grove emails each
 * candidate a link to give their time windows, emails the interviewers (and the scheduler) the profiles, and moves the
 * candidates to "Selected for interview".
 */
export function RequestInterview({
  applicationIds,
  jobId,
  jobTitle,
  onDone,
}: {
  applicationIds: string[]
  jobId?: string
  jobTitle: string
  onDone: (message: string) => void
}) {
  const n = applicationIds.length
  const [people, setPeople] = useState<HandsOnPerson[] | null>(null)
  const [interviewers, setInterviewers] = useState<Set<string>>(new Set())
  const [picks, setPicks] = useState<string[]>([''])
  const [choices, setChoices] = useState<Interviewer[]>([])
  const [scheduler, setScheduler] = useState('')
  const [template, setTemplate] = useState<string>(IR_TEMPLATES[0].key)
  const [subject, setSubject] = useState(fillTemplate(IR_TEMPLATES[0].subject, n, jobTitle))
  const [message, setMessage] = useState<string>(IR_TEMPLATES[0].message)
  const [minutes, setMinutes] = useState(60)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    handsOnInterviewers().then(setPeople).catch(() => setPeople([]))
    listInterviewers(jobId).then(setChoices).catch(() => setChoices([]))
  }, [jobId])

  function pickTemplate(key: string) {
    const t = IR_TEMPLATES.find((x) => x.key === key) ?? IR_TEMPLATES[0]
    setTemplate(t.key)
    setSubject(fillTemplate(t.subject, n, jobTitle))
    setMessage(t.message)
  }

  async function send() {
    setBusy(true)
    setError(null)
    try {
      const r = await requestInterviews({
        applicationIds,
        interviewerEmails: [...interviewers],
        schedulerEmail: scheduler || null,
        durationMinutes: minutes,
        subject,
        message,
      })
      onDone(r.message)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="stack">
      <p className="muted" style={{ margin: 0 }}>
        Each candidate gets an email asking for 2–3 time windows. The interviewers (and the scheduler) get the profiles, and
        pick a time from the windows under <strong>Interview requests</strong>; the Google Meet invite then goes to everyone.
        The candidates move to <strong>Selected for interview</strong>.
      </p>
      <fieldset className="stack" style={{ gap: 4, border: 0, padding: 0, margin: 0 }}>
        <legend style={{ fontWeight: 600 }}>Interviewers</legend>
        <People
          people={choices.map((p) => ({
            email: p.email,
            label: `${p.matches.length ? '✓ ' : ''}${p.name}${p.skills.length ? ` (${p.skills.join(', ')})` : ''}`,
          }))}
          value={picks}
          onChange={(emails) => {
            setPicks(emails)
            setInterviewers(new Set(emails.filter(Boolean)))
          }}
          add="+ Add interviewer"
          aria="Interviewer"
        />
        {jobId && choices.some((p) => p.matches.length > 0) && (
          <span className="muted" style={{ fontSize: 12 }}>
            ✓ = their skills fit this opening.
          </span>
        )}
      </fieldset>
      <label className="stack" style={{ gap: 4 }}>
        <span style={{ fontWeight: 600 }}>Who schedules it (optional)</span>
        <select value={scheduler} onChange={(e) => setScheduler(e.target.value)} aria-label="Scheduler">
          <option value="">Nobody else: the interviewers pick the time</option>
          {(people ?? []).map((p) => (
            <option key={p.email} value={p.email}>
              {p.name}
            </option>
          ))}
        </select>
      </label>
      <div className="row" style={{ gap: 12, flexWrap: 'wrap' }}>
        <label className="stack" style={{ gap: 4 }}>
          <span style={{ fontWeight: 600 }}>Email template</span>
          <select value={template} onChange={(e) => pickTemplate(e.target.value)} aria-label="Email template">
            {IR_TEMPLATES.map((t) => (
              <option key={t.key} value={t.key}>
                {t.label}
              </option>
            ))}
          </select>
        </label>
        <label className="stack" style={{ gap: 4 }}>
          <span style={{ fontWeight: 600 }}>Length</span>
          <select value={minutes} onChange={(e) => setMinutes(Number(e.target.value))} aria-label="Length">
            {[30, 45, 60, 90].map((m) => (
              <option key={m} value={m}>
                {m} minutes
              </option>
            ))}
          </select>
        </label>
      </div>
      <label className="stack" style={{ gap: 4 }}>
        <span style={{ fontWeight: 600 }}>Subject</span>
        <input value={subject} onChange={(e) => setSubject(e.target.value)} aria-label="Subject" maxLength={200} />
      </label>
      <label className="stack" style={{ gap: 4 }}>
        <span style={{ fontWeight: 600 }}>Message to the interviewers</span>
        <textarea rows={4} value={message} onChange={(e) => setMessage(e.target.value)} aria-label="Message to the interviewers" />
        <span className="muted" style={{ fontSize: 12 }}>
          The profiles (résumé headline, AI interview score and a link to it) are added under your message.
        </span>
      </label>
      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}
      <div className="row" style={{ gap: 8 }}>
        <Button disabled={busy || interviewers.size === 0 || !subject.trim()} onClick={send}>
          {busy ? 'Sending…' : `🤝 Send to ${interviewers.size || 'the'} interviewer${interviewers.size === 1 ? '' : 's'}`}
        </Button>
      </div>
    </div>
  )
}
