import { useState, type FormEvent } from 'react'
import type { HrFacts } from '../api/interviews'
import { offerDay, rupees, type OfferInput } from '../api/offers'
import { Button } from './ui'

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`

function inDays(days: number) {
  const d = new Date()
  d.setDate(d.getDate() + days)
  return iso(d)
}

/** "12,50,000" or "₹1250000" as a number; NaN when it isn't one. */
const amount = (text: string) => (text.trim() === '' ? 0 : /^[₹\d,\s]+$/.test(text) ? Number(text.replace(/[₹,\s]/g, '')) : NaN)

/** What the candidate said in the HR round (INT-51), next to the figures being typed. */
export function HrRoundFacts({ hr }: { hr: HrFacts | null }) {
  const facts = [
    hr?.expectedPay && `expects ${hr.expectedPay}`,
    hr?.noticePeriod && `notice period ${hr.noticePeriod}`,
    hr?.canJoinOn && `can join on ${offerDay(hr.canJoinOn)}`,
  ].filter(Boolean)
  return (
    <p className="muted" style={{ margin: 0 }}>
      From the HR round: {facts.length > 0 ? facts.join(' · ') : 'no pay or joining date was noted.'}
    </p>
  )
}

interface Props {
  start: Partial<OfferInput>
  hr: HrFacts | null
  saveLabel: string
  onSave: (input: OfferInput) => Promise<void>
  onCancel: () => void
}

/** OFR-10: the offer's figures and dates. Pay is per year, in rupees. */
export function OfferForm({ start, hr, saveLabel, onSave, onCancel }: Props) {
  const [jobTitle, setJobTitle] = useState(start.jobTitle ?? '')
  const [fixed, setFixed] = useState(start.fixedPay ? start.fixedPay.toLocaleString('en-IN') : '')
  const [variable, setVariable] = useState(start.variablePay ? start.variablePay.toLocaleString('en-IN') : '')
  const [bonus, setBonus] = useState(start.joiningBonus ? start.joiningBonus.toLocaleString('en-IN') : '')
  const [joiningDate, setJoiningDate] = useState(start.joiningDate ?? hr?.canJoinOn ?? inDays(30))
  const [replyBy, setReplyBy] = useState(start.replyBy ?? inDays(7))
  const [note, setNote] = useState(start.noteForFinance ?? '')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const total = amount(fixed) + amount(variable)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    const pay = [amount(fixed), amount(variable), amount(bonus)]
    if (pay.some(Number.isNaN)) {
      setError('Write pay as a number, for example 12,50,000.')
      return
    }
    if (!jobTitle.trim() || pay[0] < 1 || !joiningDate || !replyBy) {
      setError('Fill in the job title, the fixed pay and both dates.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      await onSave({ jobTitle: jobTitle.trim(), fixedPay: pay[0], variablePay: pay[1], joiningBonus: pay[2], joiningDate, replyBy, noteForFinance: note })
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save the offer')
      setBusy(false)
    }
  }

  const pay = (label: string, value: string, set: (v: string) => void) => (
    <label className="field">
      {label}
      <input className="input" inputMode="numeric" maxLength={20} value={value} onChange={(e) => set(e.target.value)} />
    </label>
  )

  return (
    <form className="stack form-part list-row-wide" aria-label="Offer" onSubmit={onSubmit}>
      <HrRoundFacts hr={hr} />
      <div className="grid-2">
        <label className="field">
          Job title in the offer
          <input className="input" maxLength={200} value={jobTitle} onChange={(e) => setJobTitle(e.target.value)} />
        </label>
        {pay('Fixed pay a year (₹)', fixed, setFixed)}
        {pay('Variable pay a year (₹)', variable, setVariable)}
        {pay('Joining bonus (₹)', bonus, setBonus)}
        <label className="field">
          Joining date
          <input className="input" type="date" value={joiningDate} onChange={(e) => setJoiningDate(e.target.value)} />
        </label>
        <label className="field">
          Reply by
          <input className="input" type="date" value={replyBy} onChange={(e) => setReplyBy(e.target.value)} />
        </label>
      </div>
      {total > 0 && <div>Total a year: {rupees(total)}</div>}
      <label className="field">
        Note for Finance (optional)
        <textarea className="textarea form-text" maxLength={2000} value={note} onChange={(e) => setNote(e.target.value)} />
      </label>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div className="row">
        <Button type="submit" disabled={busy}>
          {busy ? 'Saving…' : saveLabel}
        </Button>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  )
}
