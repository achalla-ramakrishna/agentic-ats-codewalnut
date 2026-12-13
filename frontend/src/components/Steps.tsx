import { useEffect, useId, useRef, type KeyboardEvent, type ReactNode } from 'react'
import './Steps.css'

export interface StepTab {
  step: string
  /** Omit to show only how many tasks the step has (e.g. in a template). */
  done?: number
  total: number
}

/**
 * ONB-26: a packet's steps as tabs ("Paperwork", "Agentic engineering", ...), one panel at a time, with Previous
 * and Next to move along. Arrow keys move between tabs.
 */
export function StepTabs({
  steps,
  active,
  onChange,
  label,
  children,
}: {
  steps: StepTab[]
  active: string
  onChange: (step: string) => void
  label: string
  children: ReactNode
}) {
  const id = useId()
  const listRef = useRef<HTMLDivElement>(null)
  const index = Math.max(0, steps.findIndex((s) => s.step === active))
  const current = steps[index]
  const previous = index > 0 ? steps[index - 1] : null
  const next = index < steps.length - 1 ? steps[index + 1] : null

  useEffect(() => {
    const tab = listRef.current?.querySelector<HTMLElement>('[aria-selected="true"]')
    tab?.scrollIntoView?.({ block: 'nearest', inline: 'nearest' })
  }, [index])

  function onKeyDown(event: KeyboardEvent) {
    const move = event.key === 'ArrowRight' ? 1 : event.key === 'ArrowLeft' ? -1 : 0
    if (!move) return
    event.preventDefault()
    const target = (index + move + steps.length) % steps.length
    onChange(steps[target].step)
    listRef.current?.querySelectorAll<HTMLElement>('[role="tab"]')[target]?.focus()
  }

  if (!current) return null
  return (
    <div className="steps">
      <div className="steps-list" role="tablist" aria-label={label} ref={listRef} onKeyDown={onKeyDown}>
        {steps.map((s, i) => {
          const selected = i === index
          const complete = s.done !== undefined && s.total > 0 && s.done === s.total
          return (
            <button
              key={s.step}
              type="button"
              role="tab"
              id={`${id}-tab-${i}`}
              data-step={s.step}
              aria-selected={selected}
              aria-controls={`${id}-panel`}
              tabIndex={selected ? 0 : -1}
              className={`steps-tab${selected ? ' is-active' : ''}${complete ? ' is-complete' : ''}`}
              onClick={() => onChange(s.step)}
            >
              <span className="steps-dot" aria-hidden="true">
                {complete ? '✓' : i + 1}
              </span>
              <span className="steps-name">{s.step}</span>
              <span className="steps-count">{s.done === undefined ? s.total : `${s.done}/${s.total}`}</span>
            </button>
          )
        })}
      </div>
      <div role="tabpanel" id={`${id}-panel`} aria-labelledby={`${id}-tab-${index}`} className="steps-panel">
        {children}
      </div>
      <div className="steps-nav">
        {previous ? (
          <button type="button" className="btn btn-ghost" onClick={() => onChange(previous.step)}>
            ← {previous.step}
          </button>
        ) : (
          <span />
        )}
        <span className="muted">
          Step {index + 1} of {steps.length}
        </span>
        {next ? (
          <button type="button" className="btn btn-secondary" onClick={() => onChange(next.step)}>
            Next: {next.step} →
          </button>
        ) : (
          <span />
        )}
      </div>
    </div>
  )
}

export interface ChecklistItem {
  id: string
  title: string
  done: boolean
  doneBy?: string | null
}

/** ONB-27: a task's sub-tasks, ticked one by one. */
export function Checklist({
  items,
  label,
  disabled,
  onToggle,
}: {
  items: ChecklistItem[]
  label: string
  disabled?: boolean
  onToggle?: (item: ChecklistItem, done: boolean) => void
}) {
  if (items.length === 0) return null
  const done = items.filter((i) => i.done).length
  return (
    <div className="checklist">
      <div className="checklist-head">
        <span className="muted">
          {done} of {items.length} done
        </span>
        <span className="checklist-bar" aria-hidden="true">
          <span style={{ width: `${Math.round((100 * done) / items.length)}%` }} />
        </span>
      </div>
      <ul aria-label={label}>
        {items.map((item) => (
          <li key={item.id} className={item.done ? 'is-done' : undefined}>
            <label>
              <input
                type="checkbox"
                checked={item.done}
                disabled={disabled || !onToggle}
                onChange={(e) => onToggle?.(item, e.target.checked)}
              />
              <span>{item.title}</span>
            </label>
            {item.done && item.doneBy && <span className="checklist-by">{item.doneBy}</span>}
          </li>
        ))}
      </ul>
    </div>
  )
}

/** "a\nb" → ["a", "b"]: sub-tasks typed one per line. */
export const linesOf = (text: string) =>
  text
    .split('\n')
    .map((l) => l.trim())
    .filter(Boolean)
