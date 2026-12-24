import { useState, type ReactNode } from 'react'
import './tracker.css'

/** A titled section that loads what is in it only once it is opened. */
export function Fold({ title, hint, open = false, children }: { title: string; hint?: string; open?: boolean; children: ReactNode }) {
  const [shown, setShown] = useState(open)
  const [seen, setSeen] = useState(open)
  return (
    <section className="fold">
      <h2>
        <button
          type="button"
          aria-expanded={shown}
          onClick={() => {
            setShown(!shown)
            setSeen(true)
          }}
        >
          <span aria-hidden="true">{shown ? '▾' : '▸'}</span> {title}
          {hint && <span className="muted"> {hint}</span>}
        </button>
      </h2>
      {seen && (
        <div className="stack" hidden={!shown}>
          {children}
        </div>
      )}
    </section>
  )
}
