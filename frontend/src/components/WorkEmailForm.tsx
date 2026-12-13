import { useState, type FormEvent } from 'react'
import { setWorkEmail } from '../api/onboarding'
import { Button } from './ui'

/**
 * ONB-37: record the new hire's company email once it is created. From then on they sign in to their portal with it,
 * and their personal email no longer opens it. Recording it finishes the company email task.
 */
export function WorkEmailForm({
  packetId,
  newHireName,
  current,
  active,
  disabled,
  onSaved,
  onError,
}: {
  packetId: string
  newHireName: string
  current: string | null | undefined
  /** False while the address waits for the task's checklist to be ticked. */
  active: boolean
  disabled?: boolean
  onSaved: (notice: string | null) => void
  onError: (message: string) => void
}) {
  const [editing, setEditing] = useState(!current)
  const [email, setEmail] = useState(current ?? '')
  const [saving, setSaving] = useState(false)
  const first = newHireName.split(' ')[0]

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setSaving(true)
    try {
      const result = await setWorkEmail(packetId, email.trim())
      setEditing(false)
      onSaved(result.notice)
    } catch (e) {
      onError(e instanceof Error ? e.message : 'Could not save the company email')
    } finally {
      setSaving(false)
    }
  }

  if (!editing && current) {
    return (
      <div className="row onb-work-email" style={{ gap: 'var(--space-2)', flexWrap: 'wrap' }}>
        {active ? (
          <span>
            ✓ Company email: <strong>{current}</strong> · {first} signs in with it now
          </span>
        ) : (
          <span>
            Company email: <strong>{current}</strong> ·{' '}
            <span className="muted">tick the checklist to finish; {first} switches to it then</span>
          </span>
        )}
        {!disabled && (
          <Button size="sm" variant="ghost" onClick={() => setEditing(true)}>
            Change
          </Button>
        )}
      </div>
    )
  }
  return (
    <form className="stack onb-work-email" style={{ gap: 'var(--space-1)' }} onSubmit={(e) => void onSubmit(e)}>
      <label className="field">
        {first}’s company email
        <div className="row" style={{ gap: 'var(--space-2)' }}>
          <input
            className="input"
            type="email"
            required
            value={email}
            disabled={disabled || saving}
            onChange={(e) => setEmail(e.target.value)}
            placeholder={`e.g. ${first.toLowerCase()}@codewalnut.com`}
          />
          <Button type="submit" size="sm" disabled={disabled || saving || !email.trim()}>
            {saving ? 'Saving…' : 'Save'}
          </Button>
          {current && (
            <Button size="sm" variant="ghost" onClick={() => setEditing(false)}>
              Cancel
            </Button>
          )}
        </div>
      </label>
      <span className="muted">
        When the checklist is ticked, the task is done and {first} signs in to their onboarding with this email instead
        of their personal one. We email and WhatsApp them to say so.
      </span>
    </form>
  )
}
