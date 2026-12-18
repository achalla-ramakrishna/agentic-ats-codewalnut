import { useEffect, useState } from 'react'
import { handsOnInterviewers, type HandsOnPerson } from '../api/handsOn'
import { sendTakeHome, takeHomeTemplates, type TakeHomeTemplate } from '../api/takeHome'
import { Button } from './ui'

/** ASMT-52: send the ticked candidates a take-home coding assignment (Greenfield or Repair). */
export function SendTakeHome({ applicationIds, onDone }: { applicationIds: string[]; onDone: (message: string) => void }) {
  const [templates, setTemplates] = useState<TakeHomeTemplate[]>([])
  const [people, setPeople] = useState<HandsOnPerson[]>([])
  const [template, setTemplate] = useState('REPAIR')
  const [revision, setRevision] = useState('main')
  const [hours, setHours] = useState(6)
  const [days, setDays] = useState(5)
  const [reviewer, setReviewer] = useState('')
  const [github, setGithub] = useState('')
  const [email, setEmail] = useState(true)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    takeHomeTemplates().then(setTemplates).catch(() => setTemplates([]))
    handsOnInterviewers().then(setPeople).catch(() => setPeople([]))
  }, [])

  const chosen = templates.find((t) => t.key === template)

  async function send() {
    setBusy(true)
    setError(null)
    try {
      const r = await sendTakeHome({
        applicationIds,
        template,
        revision,
        effortHours: hours,
        dueDays: days,
        reviewerEmail: reviewer || null,
        reviewerGithub: github.trim() || null,
        email,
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
      <fieldset className="stack" style={{ gap: 6, border: 0, padding: 0, margin: 0 }}>
        <legend style={{ fontWeight: 600 }}>Assignment</legend>
        {templates.map((t) => (
          <label key={t.key} className="row" style={{ gap: 8, alignItems: 'flex-start' }}>
            <input type="radio" name="take-home" checked={template === t.key} onChange={() => setTemplate(t.key)} />
            <span>
              <strong>{t.title}</strong>
              <br />
              <span className="muted">{t.summary}</span>
            </span>
          </label>
        ))}
      </fieldset>
      {chosen && (
        <p className="muted" style={{ margin: 0, fontSize: 13 }}>
          Starter repository:{' '}
          <a href={chosen.repoUrl} target="_blank" rel="noreferrer">
            {chosen.repoUrl.replace('https://github.com/', '')}
          </a>
          . The repository says 4–8 hours with a 6-hour plan. Pin a commit (e.g. the latest one shown on GitHub) so every candidate gets the
          same code.
        </p>
      )}
      <div className="row" style={{ gap: 12, flexWrap: 'wrap' }}>
        <label className="stack" style={{ gap: 4 }}>
          <span style={{ fontWeight: 600 }}>Start from (branch, tag or commit)</span>
          <input value={revision} onChange={(e) => setRevision(e.target.value)} aria-label="Start from" maxLength={100} />
        </label>
        <label className="stack" style={{ gap: 4 }}>
          <span style={{ fontWeight: 600 }}>Effort cap</span>
          <select value={hours} onChange={(e) => setHours(Number(e.target.value))} aria-label="Effort cap">
            {[2, 3, 4, 6, 8].map((h) => (
              <option key={h} value={h}>
                up to {h} hours
              </option>
            ))}
          </select>
        </label>
        <label className="stack" style={{ gap: 4 }}>
          <span style={{ fontWeight: 600 }}>Hand in within</span>
          <select value={days} onChange={(e) => setDays(Number(e.target.value))} aria-label="Hand in within">
            {[2, 3, 5, 7].map((d) => (
              <option key={d} value={d}>
                {d} days
              </option>
            ))}
          </select>
        </label>
      </div>
      <div className="row" style={{ gap: 12, flexWrap: 'wrap' }}>
        <label className="stack" style={{ gap: 4 }}>
          <span style={{ fontWeight: 600 }}>Reviewer</span>
          <select value={reviewer} onChange={(e) => setReviewer(e.target.value)} aria-label="Reviewer">
            <option value="">Hiring team</option>
            {people.map((p) => (
              <option key={p.email} value={p.email}>
                {p.name}
              </option>
            ))}
          </select>
        </label>
        <label className="stack" style={{ gap: 4, flex: 1, minWidth: 200 }}>
          <span style={{ fontWeight: 600 }}>Reviewer's GitHub username(s)</span>
          <input
            value={github}
            onChange={(e) => setGithub(e.target.value)}
            aria-label="Reviewer's GitHub usernames"
            placeholder="e.g. dhaval-cw"
            maxLength={200}
          />
          <span className="muted" style={{ fontSize: 12 }}>
            Candidates add them to their private repository so the reviewer can open the pull request.
          </span>
        </label>
      </div>
      <label className="row" style={{ gap: 6, alignItems: 'center' }}>
        <input type="checkbox" checked={email} onChange={(e) => setEmail(e.target.checked)} />
        Email each candidate their link from my Gmail
      </label>
      {error && (
        <p className="alert alert-error" role="alert">
          {error}
        </p>
      )}
      <div>
        <Button disabled={busy || !template} onClick={send}>
          {busy ? 'Sending…' : `💻 Send to ${applicationIds.length} candidate${applicationIds.length === 1 ? '' : 's'}`}
        </Button>
      </div>
    </div>
  )
}
