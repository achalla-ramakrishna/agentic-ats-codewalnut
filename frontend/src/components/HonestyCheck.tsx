import { useState } from 'react'

/** What the candidate agrees to before an AI interview, Coffee Chat or Tech Interview starts (AINT-38). */
export const HONESTY_POINTS = [
  'I will answer every question in my own words. I won’t read answers out from notes, ChatGPT, another screen or a phone.',
  'I’m on my own: nobody is helping me or telling me answers.',
  'I won’t copy the questions into AI tools or search for answers while I’m doing this.',
  'I understand the team watches the recordings, and answers that sound read out are flagged to them.',
]

/**
 * The honesty check: the candidate ticks each point. onChange(true) once all are ticked; the Start button waits for
 * it, and the server won't start an AI interview without it.
 */
export function HonestyCheck({ onChange }: { onChange: (agreed: boolean) => void }) {
  const [ticked, setTicked] = useState<boolean[]>(HONESTY_POINTS.map(() => false))
  const all = ticked.every(Boolean)
  return (
    <fieldset className="stack" style={{ gap: 8, border: '1px solid var(--color-border)', borderRadius: 8, padding: 12, margin: 0 }}>
      <legend style={{ fontWeight: 600, padding: '0 4px' }}>Before you start: will you answer honestly?</legend>
      {HONESTY_POINTS.map((point, i) => (
        <label key={point} style={{ display: 'flex', gap: 8, alignItems: 'flex-start', flexWrap: 'nowrap' }}>
          <input
            type="checkbox"
            style={{ marginTop: 3, flex: '0 0 auto' }}
            checked={ticked[i]}
            onChange={(e) => {
              const next = ticked.map((t, j) => (j === i ? e.target.checked : t))
              setTicked(next)
              onChange(next.every(Boolean))
            }}
          />
          <span style={{ flex: 1 }}>{point}</span>
        </label>
      ))}
      <span className="muted" style={{ fontSize: 13 }}>
        {all ? '✅ Thank you. You can start now.' : 'Tick each one to start. We want to hear how you think, not a perfect answer.'}
      </span>
    </fieldset>
  )
}
