import { useState } from 'react'

const OTHER = '__other__'

/**
 * Which client the new hire joins: picked from the company's clients (Sabre, Maersk, ...), or typed when it's a
 * new one. With no clients known yet it is a plain text box.
 */
export function ClientPicker({
  clients,
  value,
  onChange,
  label = 'Client',
}: {
  clients: string[]
  value: string
  onChange: (value: string) => void
  label?: string
}) {
  const known = clients.some((c) => c.toLowerCase() === value.trim().toLowerCase())
  const [typing, setTyping] = useState(!known && value.trim() !== '')
  if (clients.length === 0) {
    return (
      <label className="field">
        {label}
        <input className="input" value={value} onChange={(e) => onChange(e.target.value)} placeholder="e.g. Sabre" />
      </label>
    )
  }
  const selected = typing ? OTHER : known ? (clients.find((c) => c.toLowerCase() === value.trim().toLowerCase()) ?? '') : ''
  return (
    <div className="field">
      <label className="field">
        {label}
        <select
          className="input"
          value={selected}
          onChange={(e) => {
            if (e.target.value === OTHER) {
              setTyping(true)
              onChange('')
            } else {
              setTyping(false)
              onChange(e.target.value)
            }
          }}
        >
          <option value="">Which client?</option>
          {clients.map((c) => (
            <option key={c} value={c}>
              {c}
            </option>
          ))}
          <option value={OTHER}>Another client…</option>
        </select>
      </label>
      {typing && (
        <input
          className="input"
          aria-label={`${label} name`}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder="Client name"
          autoFocus
        />
      )}
    </div>
  )
}
