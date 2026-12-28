import { useState } from 'react'
import type { StepNote } from '../api/openingDashboard'

const AT_FIRST = 2
const LONG = 220

const day = (iso: string) =>
  new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' })

/** PIPE-61: what was said and sent at one hiring step, newest first. */
export function StepNotes({ label, name, notes }: { label: string; name: string; notes: StepNote[] }) {
  const [all, setAll] = useState(false)
  if (notes.length === 0) return null
  const first = name.split(' ')[0]
  return (
    <>
      <ul className="step-notes" aria-label={`Notes: ${label}`}>
        {(all ? notes : notes.slice(0, AT_FIRST)).map((n, i) => (
          <li key={`${n.at}-${i}`}>
            <div className="muted">
              {[title(n, first), n.in ? null : n.who, day(n.at)].filter(Boolean).join(' · ')}
            </div>
            {n.text && <NoteText text={n.text} />}
          </li>
        ))}
      </ul>
      {notes.length > AT_FIRST && (
        <button type="button" className="link-button" aria-expanded={all} onClick={() => setAll(!all)}>
          {all ? 'Show fewer notes' : `Show all ${notes.length} notes`}
        </button>
      )}
    </>
  )
}

function title(n: StepNote, first: string) {
  if (n.in) return `${n.how} from ${first}`
  return /^(Email|WhatsApp)/.test(n.how) ? `${n.how} to ${first}` : n.how
}

function NoteText({ text }: { text: string }) {
  const [open, setOpen] = useState(false)
  const long = text.length > LONG
  return (
    <div className="step-note-text">
      {long && !open ? `${text.slice(0, LONG).trimEnd()}…` : text}
      {long && (
        <>
          {' '}
          <button type="button" className="link-button" aria-expanded={open} onClick={() => setOpen(!open)}>
            {open ? 'Show less' : 'Read all'}
          </button>
        </>
      )}
    </div>
  )
}
