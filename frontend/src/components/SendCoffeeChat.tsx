import { useEffect, useState } from 'react'
import { notTaken, sendCoffeeChats, type NotTaken } from '../api/aiInterviews'
import { listJobs, type Job } from '../api/tracker'
import { Button, Card } from './ui'

/**
 * ☕ Send Coffee Chat (AINT-34): pick an opening, see who hasn't taken any AI interview yet, tick the first N (or by
 * hand) and send them the opening's AI Coffee Chat in one go. The Coffee Chat is made for the opening on first use.
 */
export function SendCoffeeChat({
  initialJob,
  onSent,
  onClose,
}: {
  initialJob: string
  onSent: () => void
  onClose: () => void
}) {
  const [job, setJob] = useState(initialJob)
  const [jobs, setJobs] = useState<Job[]>([])

  useEffect(() => {
    listJobs()
      .then((all) => setJobs(all.filter((j) => j.status === 'OPEN').sort((a, b) => a.title.localeCompare(b.title))))
      .catch((e: Error) => setError(e.message))
  }, [])
  const [people, setPeople] = useState<NotTaken[] | null>(null)
  const [picked, setPicked] = useState<Set<string>>(new Set())
  const [first, setFirst] = useState(10)
  const [days, setDays] = useState(2)
  const [email, setEmail] = useState(true)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState<string | null>(null)

  useEffect(() => {
    setPeople(null)
    setPicked(new Set())
    if (!job) return
    notTaken(job)
      .then(setPeople)
      .catch((e: Error) => setError(e.message))
  }, [job])

  const reachable = (people ?? []).filter((p) => p.hasEmail)
  const toggle = (id: string) =>
    setPicked((s) => {
      const n = new Set(s)
      if (n.has(id)) n.delete(id)
      else n.add(id)
      return n
    })

  async function send() {
    if (!window.confirm(`Send the ☕ AI Coffee Chat to ${picked.size} candidate(s), due in ${days} days?`)) return
    setBusy(true)
    setError(null)
    try {
      const r = await sendCoffeeChats([...picked], days, email)
      setDone(`Sent the AI Coffee Chat to ${r.sent.length}.` + (r.skipped.length ? ` Not sent to ${r.skipped.length}: ${r.skipped.join('; ')}` : ''))
      setPicked(new Set())
      setPeople(await notTaken(job))
      onSent()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card className="stack" style={{ gap: 10 }}>
      <div className="row" style={{ justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
        <h2 className="aii-h2" style={{ margin: 0 }}>
          ☕ Send the AI Coffee Chat to people who haven’t taken an AI interview
        </h2>
        <Button size="sm" variant="ghost" onClick={onClose}>
          Close
        </Button>
      </div>
      <select aria-label="Opening for the Coffee Chat" value={job} onChange={(e) => setJob(e.target.value)} style={{ maxWidth: 360 }}>
        <option value="">Choose the opening…</option>
        {jobs.map((j) => (
          <option key={j.id} value={j.id}>
            {j.title}
          </option>
        ))}
      </select>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {done && (
        <div role="status" className="alert">
          {done}
        </div>
      )}
      {job && people == null && !error && <p className="muted">Loading…</p>}
      {people != null && people.length === 0 && <p className="muted">Everyone in this opening has taken an AI interview or has a Coffee Chat waiting.</p>}
      {people != null && people.length > 0 && (
        <>
          <div className="aii-actions">
            <span>
              {people.length} haven’t taken one ({reachable.length} with an email). Tick the first{' '}
              <input type="number" min={1} max={100} aria-label="How many" value={first} onChange={(e) => setFirst(Number(e.target.value))} style={{ width: 56 }} />{' '}
              <Button size="sm" variant="ghost" onClick={() => setPicked(new Set(reachable.slice(0, first).map((p) => p.applicationId)))}>
                Tick
              </Button>
            </span>
            <label>
              Due in{' '}
              <input type="number" min={1} max={14} aria-label="Days to finish" value={days} onChange={(e) => setDays(Number(e.target.value))} style={{ width: 52 }} />{' '}
              days
            </label>
            <label>
              <input type="checkbox" checked={email} onChange={(e) => setEmail(e.target.checked)} /> Email them the link
            </label>
            <Button size="sm" disabled={busy || picked.size === 0} onClick={() => void send()}>
              ☕ Send Coffee Chat ({picked.size})
            </Button>
          </div>
          <ul className="aii-people">
            {people.map((p) => (
              <li key={p.applicationId}>
                <label>
                  <input
                    type="checkbox"
                    aria-label={`Tick ${p.candidateName}`}
                    disabled={!p.hasEmail}
                    checked={picked.has(p.applicationId)}
                    onChange={() => toggle(p.applicationId)}
                  />{' '}
                  {p.candidateName}
                </label>{' '}
                <span className="muted aii-small">· {p.hasEmail ? p.note : 'No email: add it on their profile first'}</span>
              </li>
            ))}
          </ul>
          <p className="muted aii-small" style={{ margin: 0 }}>
            They’re listed in the opening’s order. To pick the strongest, sort the opening’s Candidates tab by best match and tick by hand here.
          </p>
        </>
      )}
    </Card>
  )
}
