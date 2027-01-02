import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'

/** How long the mouse rests on a line before its details open, so that crossing the table opens nothing, and how long they stay after it. */
const REST = 300
const STAY = 200

/**
 * PIPE-78: one line of the notes with more behind it. Pointing at it, or reaching it with the keyboard, shows the details beside it;
 * pressing it opens their page or file. A line without one opens its details instead, also on a phone, where nothing can be pointed
 * with. Escape closes them. The details are only asked for once they are open.
 */
export function Peek({ term, label, title, to, className, children }: { term: string; label: string; title: string; to?: string | null; className?: string; children: ReactNode }) {
  const [open, setOpen] = useState(false)
  const [up, setUp] = useState(false)
  const line = useRef<HTMLDivElement>(null)
  const timer = useRef<number | undefined>(undefined)

  useEffect(() => () => window.clearTimeout(timer.current), [])
  useEffect(() => {
    if (!open) return
    const escape = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(false)
    document.addEventListener('keydown', escape)
    return () => document.removeEventListener('keydown', escape)
  }, [open])

  function show() {
    window.clearTimeout(timer.current)
    // In the lower half of the window the details grow upwards, so they stay in view.
    setUp((line.current?.getBoundingClientRect().top ?? 0) > window.innerHeight / 2)
    setOpen(true)
  }
  function soon(what: () => void, wait: number) {
    window.clearTimeout(timer.current)
    timer.current = window.setTimeout(what, wait)
  }

  const shared = { className: 'peek-open', 'aria-expanded': open, 'aria-label': `${term}: ${label}` }
  return (
    <div
      ref={line}
      className={`peek ${className ?? ''}`}
      onPointerEnter={(e) => e.pointerType !== 'touch' && soon(show, REST)}
      onPointerLeave={(e) => e.pointerType !== 'touch' && soon(() => setOpen(false), STAY)}
      onBlur={(e) => !e.currentTarget.contains(e.relatedTarget) && setOpen(false)}
    >
      <dt>{term}</dt>
      <dd>
        {!to ? (
          <button type="button" {...shared} onClick={() => (open ? setOpen(false) : show())}>
            {label}
          </button>
        ) : /^(https:|\/api\/)/.test(to) ? (
          <a href={to} target="_blank" rel="noreferrer" {...shared} onFocus={show}>
            {label}
          </a>
        ) : (
          <Link to={to} {...shared} onFocus={show}>
            {label}
          </Link>
        )}
        {open && (
          <div className={`peek-card${up ? ' is-up' : ''}`} role="group" aria-label={title}>
            <strong>{title}</strong>
            {children}
          </div>
        )}
      </dd>
    </div>
  )
}
