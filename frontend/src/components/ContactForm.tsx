import { useState, type FormEvent } from 'react'
import type { StartKey } from '../api/openingDashboard'
import { addNote } from '../api/tracker'
import { logContact, type ContactHow } from '../api/workflow'
import { Button } from './ui'

const HOW: [ContactHow, string][] = [
  ['CALL', 'Call'],
  ['WHATSAPP', 'WhatsApp'],
  ['EMAIL', 'Email'],
  ['MEETING', 'In person'],
  ['OTHER', 'Other'],
]

/** Notes what was said outside the app (PIPE-59), at one hiring step if given (PIPE-61). The candidate isn't told. */
export function ContactForm({
  applicationId,
  step,
  plainNote = false,
  onSaved,
  onClose,
}: {
  applicationId: string
  step?: StartKey
  /** They may also write a note that isn't about a contact. */
  plainNote?: boolean
  onSaved: () => void
  onClose: () => void
}) {
  const [how, setHow] = useState<ContactHow | 'NOTE'>('CALL')
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function save(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await (how === 'NOTE' ? addNote(applicationId, note.trim(), step) : logContact(applicationId, how, note.trim(), step))
      onSaved()
    } catch (x) {
      setError(x instanceof Error ? x.message : 'Could not save it')
      setBusy(false)
    }
  }

  return (
    <form className="stack" onSubmit={(e) => void save(e)}>
      <p style={{ margin: 0 }}>
        {plainNote ? 'For the hiring team. The candidate isn’t told.' : 'For a call or message outside the app. The candidate isn’t told.'}
      </p>
      <label className="field">
        How
        <select className="select" value={how} onChange={(e) => setHow(e.target.value as ContactHow | 'NOTE')}>
          {HOW.map(([key, label]) => (
            <option key={key} value={key}>
              {label}
            </option>
          ))}
          {plainNote && <option value="NOTE">Just a note</option>}
        </select>
      </label>
      <label className="field">
        {how === 'NOTE' ? 'Note' : 'What was said (optional, kept in History)'}
        <textarea className="textarea form-text" rows={4} maxLength={2000} value={note} onChange={(e) => setNote(e.target.value)} />
      </label>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div className="row">
        <Button type="submit" disabled={busy || (how === 'NOTE' && !note.trim())}>
          Save
        </Button>
        <Button type="button" variant="ghost" onClick={onClose}>
          Cancel
        </Button>
      </div>
    </form>
  )
}
