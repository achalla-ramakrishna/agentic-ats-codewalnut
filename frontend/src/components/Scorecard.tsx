import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { getScorecard, saveTestsRun, scoreText, versionSheetUrl, type Scorecard as Card, type ScorecardState, type ScorecardVersion } from '../api/takeHome'
import { Dialog } from './Dialog'
import { Badge, Button } from './ui'

const STATE: Record<ScorecardState, string> = {
  SUBMITTED: 'Submitted, not reviewed yet',
  READING: 'The AI is reading the code',
  BLOCKED: 'Access blocked',
  FAILED: 'Not reviewed',
  REVIEWED: 'Scored by the AI',
  VERIFIED: 'Tests verified',
}

const SEVERITY = { HIGH: 'High', MEDIUM: 'Medium', LOW: 'Low' } as const

const day = (iso: string) =>
  new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', year: 'numeric', hour: 'numeric', minute: '2-digit', timeZone: 'Asia/Kolkata' })

/** Asked again every 15 seconds while the AI is reading. */
function useScorecard(takeHomeId: string) {
  const [card, setCard] = useState<Card | null>(null)
  const [error, setError] = useState<string | null>(null)
  const load = useCallback(() => {
    getScorecard(takeHomeId)
      .then((c) => {
        setCard(c)
        setError(null)
      })
      .catch((e: Error) => setError(e.message))
  }, [takeHomeId])
  useEffect(load, [load])
  const reading = card?.state === 'READING'
  useEffect(() => {
    if (!reading) return
    const timer = window.setInterval(load, 15_000)
    return () => window.clearInterval(timer)
  }, [reading, load])
  return { card, error, setCard }
}

function Problem({ text }: { text: string }) {
  return (
    <div role="alert" className="alert alert-error">
      {text}
    </div>
  )
}

/** ASMT-59: under the coding step: where the review of the code stands, its score and its sheet. It never says whether they passed. */
export function Scorecard({ takeHomeId, name }: { takeHomeId: string; name: string }) {
  const { card, error, setCard } = useScorecard(takeHomeId)
  const [open, setOpen] = useState(false)
  const [running, setRunning] = useState(false)
  if (error) return <Problem text={`The scorecard couldn't be loaded: ${error}`} />
  if (!card) return null
  const v = card.versions[0]

  return (
    <div className="stack code-review scorecard" role="group" aria-label={`Scorecard: ${name}`}>
      <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
        {v && <strong className="code-review-score">{scoreText(v.score, v.most)}</strong>}
        <Badge tone={card.state === 'BLOCKED' || card.state === 'FAILED' ? 'danger' : card.state === 'VERIFIED' ? 'primary' : 'neutral'}>{STATE[card.state]}</Badge>
        {card.pending && <Badge tone="neutral">Your team hasn’t decided yet</Badge>}
        {v?.outdated && <Badge tone="danger">They sent another link since</Badge>}
      </div>
      {v && v.toCheck.length > 0 && (
        <div className="alert alert-info">
          <strong>Check this before you decide</strong>
          {v.toCheck.map((w) => (
            <div key={w.title}>
              {w.title}: {w.text}
            </div>
          ))}
        </div>
      )}
      {card.problem && <div>{card.problem}</div>}
      {v && (
        <>
          <div className="muted">
            Version {v.number} · {day(v.finishedAt)} · {v.evidence} ·{' '}
            <a href={v.commitUrl} target="_blank" rel="noreferrer">
              {v.workLabel}, version {v.commit.slice(0, 7)}
            </a>
          </div>
          {v.testsRun && (
            <div>
              {v.testsRun.by} ran the tests on {day(v.testsRun.at)}: <strong>{v.testsRun.passed ? 'they passed' : 'not all passed'}</strong>. {v.testsRun.note}
            </div>
          )}
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <a className="btn btn-sm btn-secondary" href={versionSheetUrl(v.id)} target="_blank" rel="noreferrer">
              View scorecard
            </a>
            <Button size="sm" variant="ghost" aria-expanded={open} onClick={() => setOpen(!open)}>
              {open ? 'Close preview' : 'Preview'}
            </Button>
            <Button size="sm" variant="ghost" onClick={() => setRunning(true)}>
              I ran the tests
            </Button>
          </div>
          {open && <Preview card={card} />}
        </>
      )}
      {running && v && (
        <Dialog title={`Tests of ${name}`} onClose={() => setRunning(false)}>
          <TestsRunForm
            version={v}
            onClose={() => setRunning(false)}
            onSaved={(c) => {
              setCard(c)
              setRunning(false)
            }}
          />
        </Dialog>
      )}
    </div>
  )
}

/** The same preview where a list already shows the score; loaded when it is opened. */
export function ScorecardPreview({ takeHomeId }: { takeHomeId: string }) {
  const { card, error } = useScorecard(takeHomeId)
  if (error) return <Problem text={`The preview couldn't be loaded: ${error}`} />
  return card ? <Preview card={card} /> : <p className="muted">Loading…</p>
}

function Preview({ card }: { card: Card }) {
  const [v, ...earlier] = card.versions
  if (!v) return null
  return (
    <div className="stack" style={{ gap: 10 }}>
      {v.summary && <div>{v.summary}</div>}
      <table className="scorecard-areas">
        <tbody>
          {v.scores.map((s) => (
            <tr key={s.label}>
              <th scope="row">{s.label}</th>
              <td className="scorecard-points">{s.most === 0 ? 'Not asked' : `${s.points}/${s.most}`}</td>
              <td className="muted">{s.reason}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <Lines title="Strengths" lines={v.strengths} />
      <Lines title="Gaps" lines={v.gaps} />
      {v.nextStep && (
        <div>
          <strong>Next step:</strong> {v.nextStep}
        </div>
      )}
      <div className="muted">
        Provisional, and only comparable between people who had the same task.
        {v.most !== 100 && ` ${100 - v.most} points weren't asked for or couldn't be judged, so this is no full score.`}
        {v.standard &&
          (!v.checked
            ? " The independent check (Aegis) couldn't be done: check the facts with extra care."
            : v.corrected === 0
              ? ' The independent check (Aegis) found nothing to correct.'
              : ` The independent check (Aegis) corrected ${v.corrected} ${v.corrected === 1 ? 'thing' : 'things'}.`)}
        {v.note && ` They were asked for: ${v.note}`}
      </div>
      {earlier.length > 0 && (
        <div>
          <strong>Earlier scorecards</strong>
          <ul className="plain-list">
            {earlier.map((e) => (
              <li key={e.id}>
                <a href={versionSheetUrl(e.id)} target="_blank" rel="noreferrer">
                  Version {e.number}: {scoreText(e.score, e.most)}
                </a>{' '}
                <span className="muted">{day(e.finishedAt)}</span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  )
}

function Lines({ title, lines }: { title: string; lines: ScorecardVersion['gaps'] }) {
  if (lines.length === 0) return null
  return (
    <div>
      <strong>{title}</strong>
      <ul className="plain-list">
        {lines.map((l) => (
          <li key={l.title + l.text}>
            {l.severity && <span className="muted">{SEVERITY[l.severity]}: </span>}
            {l.title}: {l.text}
          </li>
        ))}
      </ul>
    </div>
  )
}

/** Someone on our side ran the candidate's tests on their own computer. */
function TestsRunForm({ version, onSaved, onClose }: { version: ScorecardVersion; onSaved: (card: Card) => void; onClose: () => void }) {
  const [passed, setPassed] = useState(true)
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function save(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      onSaved(await saveTestsRun(version.id, { passed, note: note.trim() }))
    } catch (x) {
      setError(x instanceof Error ? x.message : 'Could not save it')
      setBusy(false)
    }
  }

  return (
    <form className="stack" onSubmit={(e) => void save(e)}>
      <p style={{ margin: 0 }}>
        For version {version.commit.slice(0, 7)} of their code. It changes neither the score nor the candidate’s status, and the candidate isn’t told.
      </p>
      <fieldset className="plain-fieldset row" style={{ flexWrap: 'wrap' }}>
        <legend>How did they go?</legend>
        <label className="row" style={{ gap: 6 }}>
          <input type="radio" name="passed" checked={passed} onChange={() => setPassed(true)} /> They passed
        </label>
        <label className="row" style={{ gap: 6 }}>
          <input type="radio" name="passed" checked={!passed} onChange={() => setPassed(false)} /> Not all passed
        </label>
      </fieldset>
      <label className="field">
        What did you run, and what happened?
        <textarea className="textarea form-text" rows={3} maxLength={1000} required value={note} onChange={(e) => setNote(e.target.value)} />
      </label>
      {error && <Problem text={error} />}
      <div className="row" style={{ gap: 8 }}>
        <Button type="submit" disabled={busy || !note.trim()}>
          {busy ? 'Saving…' : 'Save'}
        </Button>
        <Button type="button" variant="ghost" onClick={onClose}>
          Cancel
        </Button>
      </div>
    </form>
  )
}
