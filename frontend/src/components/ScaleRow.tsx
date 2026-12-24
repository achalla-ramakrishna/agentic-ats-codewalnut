import type { ReactNode } from 'react'

interface Props {
  /** Short name; also what screen readers hear. */
  name: string
  badge?: ReactNode
  guidance?: string
  options: { value: number; label?: string }[]
  value: number | null
  onChange: (value: number | null) => void
  /** Another answer beside the numbers, e.g. "Not discussed". */
  other?: { label: string; on: boolean; onClick: () => void }
  note: string
  onNote: (note: string) => void
  noteLabel: string
  notePlaceholder: string
}

/** One thing to rate: its name, the scale as buttons, and a line beside it for what the person saw. */
export function ScaleRow({ name, badge, guidance, options, value, onChange, other, note, onNote, noteLabel, notePlaceholder }: Props) {
  return (
    <div className="scale-row">
      <div>
        <strong>{name}</strong> {badge}
        {guidance && (
          <div className="muted" style={{ fontSize: 12 }}>
            {guidance}
          </div>
        )}
      </div>
      <div className="stack" style={{ gap: 6 }}>
        <div className="row" role="group" aria-label={name} style={{ gap: 6, flexWrap: 'wrap' }}>
          {options.map((o) => (
            <button
              key={o.value}
              type="button"
              title={o.label}
              aria-label={`${name}: ${o.value}${o.label ? ` ${o.label}` : ''}`}
              aria-pressed={value === o.value}
              className={`chip${value === o.value ? ' chip-on' : ''}`}
              onClick={() => onChange(value === o.value ? null : o.value)}
            >
              {o.value}
            </button>
          ))}
          {other && (
            <button
              type="button"
              aria-label={`${name}: ${other.label}`}
              aria-pressed={other.on}
              className={`chip${other.on ? ' chip-on' : ''}`}
              onClick={other.onClick}
            >
              {other.label}
            </button>
          )}
        </div>
        <input className="input" aria-label={noteLabel} placeholder={notePlaceholder} maxLength={2000} value={note} onChange={(e) => onNote(e.target.value)} />
      </div>
    </div>
  )
}
