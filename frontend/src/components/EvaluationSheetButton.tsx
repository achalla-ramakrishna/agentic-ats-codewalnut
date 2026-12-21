import { useState } from 'react'
import { getEvaluationSheet, sendEvaluationSheet, type EvaluationSheet } from '../api/openingDashboard'
import { Button } from './ui'

/** PIPE-52: build a candidate's evaluation sheet (résumé, AI scores, reviews, coding, interview feedback, notes) and email it. */
export function EvaluationSheetButton({ applicationId }: { applicationId: string }) {
  const [sheet, setSheet] = useState<EvaluationSheet | null>(null)
  const [to, setTo] = useState('')
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  async function open() {
    setError(null)
    setMessage(null)
    try {
      const s = await getEvaluationSheet(applicationId)
      setSheet(s)
      setTo(s.to.join(', '))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not build the sheet')
    }
  }

  async function send() {
    const list = to
      .split(/[,\s]+/)
      .map((x) => x.trim())
      .filter(Boolean)
    if (list.length === 0) {
      setError('Add at least one email address.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      const r = await sendEvaluationSheet(applicationId, list)
      setMessage(`Sent to ${r.to.join(', ')}.`)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not send the sheet')
    } finally {
      setBusy(false)
    }
  }

  if (!sheet)
    return (
      <div className="stack" style={{ gap: 4 }}>
        <div>
          <Button size="sm" variant="secondary" onClick={() => void open()}>
            📋 Evaluation sheet
          </Button>
        </div>
        {error && (
          <p role="alert" className="alert alert-error">
            {error}
          </p>
        )}
      </div>
    )
  return (
    <div className="stack" style={{ gap: 8 }}>
      <strong>{sheet.subject}</strong>
      <pre className="eval-sheet" aria-label="Evaluation sheet">
        {sheet.body}
      </pre>
      <label className="field">
        Email it to (from your Gmail)
        <input className="input" aria-label="Send the sheet to" value={to} onChange={(e) => setTo(e.target.value)} />
      </label>
      <div className="row" style={{ gap: 8 }}>
        <Button size="sm" disabled={busy} onClick={() => void send()}>
          Send
        </Button>
        <Button size="sm" variant="ghost" onClick={() => setSheet(null)}>
          Close
        </Button>
      </div>
      {message && <div className="alert alert-info">{message}</div>}
      {error && (
        <p role="alert" className="alert alert-error">
          {error}
        </p>
      )}
    </div>
  )
}
