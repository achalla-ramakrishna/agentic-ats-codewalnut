import { useEffect, useState } from 'react'
import { listInterviewers, setInterviewerSkills, type Interviewer } from '../api/interviewers'
import { Button } from './ui'
import './InterviewerPicker.css'

/**
 * PIPE-44: pick interviewers, seeing what each one interviews for. With an opening, those whose skills match come
 * first and are marked; skills can be edited in place (the hiring team, or the interviewer for themselves).
 */
export function InterviewerPicker({
  jobId,
  selected,
  onChange,
  canEditSkills,
}: {
  jobId?: string
  selected: string[]
  onChange: (emails: string[]) => void
  canEditSkills: boolean
}) {
  const [people, setPeople] = useState<Interviewer[] | null>(null)
  const [editing, setEditing] = useState<string | null>(null)
  const [draft, setDraft] = useState('')
  const [onlyMatching, setOnlyMatching] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const load = () =>
    listInterviewers(jobId)
      .then(setPeople)
      .catch(() => setPeople([]))
  useEffect(() => {
    void load()
  }, [jobId]) // oxlint-disable-line react-hooks/exhaustive-deps

  if (!people) return <span className="muted">Loading interviewers…</span>
  if (people.length === 0) return <span className="muted">No one with interviewing access yet. Add them under Users.</span>

  const anyMatch = !!jobId && people.some((p) => p.matches.length > 0)
  const shown = anyMatch && onlyMatching ? people.filter((p) => p.matches.length > 0 || selected.includes(p.email)) : people
  const toggle = (email: string) => onChange(selected.includes(email) ? selected.filter((x) => x !== email) : [...selected, email])

  async function save(email: string) {
    setError(null)
    try {
      await setInterviewerSkills(email, draft.split(',').map((s) => s.trim()).filter(Boolean))
      setEditing(null)
      await load()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save')
    }
  }

  return (
    <div className="stack" style={{ gap: 6 }}>
      {jobId && (
        <span className="muted" style={{ fontSize: 12 }}>
          {anyMatch
            ? 'Interviewers whose skills fit this opening come first (✓ shows the matching skills).'
            : 'No interviewer has skills that match this opening yet: add each interviewer’s skills below.'}
          {anyMatch && (
            <>
              {' '}
              <button type="button" className="link-button" onClick={() => setOnlyMatching(!onlyMatching)}>
                {onlyMatching ? `Show everyone (${people.length})` : 'Show only matching'}
              </button>
            </>
          )}
        </span>
      )}
      <div className="interviewer-grid">
        {shown.map((p) => (
          <div key={p.email} className={`interviewer-card${selected.includes(p.email) ? ' picked' : ''}`}>
            <label className="row" style={{ gap: 6, alignItems: 'center' }}>
              <input type="checkbox" checked={selected.includes(p.email)} onChange={() => toggle(p.email)} aria-label={p.name} />
              <strong>{p.name}</strong>
              {p.upcoming > 0 && <span className="muted" style={{ fontSize: 12 }}>· {p.upcoming} booked</span>}
            </label>
            {editing === p.email ? (
              <div className="row" style={{ gap: 4, flexWrap: 'wrap' }}>
                <input
                  value={draft}
                  onChange={(e) => setDraft(e.target.value)}
                  placeholder="Java, Spring Boot, React"
                  aria-label={`Skills for ${p.name}`}
                  style={{ flex: 1, minWidth: 140 }}
                />
                <Button size="sm" onClick={() => void save(p.email)}>
                  Save
                </Button>
              </div>
            ) : (
              <div className="interviewer-skills">
                {p.skills.length === 0 ? (
                  <span className="muted">No skills yet</span>
                ) : (
                  p.skills.map((s) => (
                    <span key={s} className={`skill-chip${p.matches.includes(s) ? ' match' : ''}`}>
                      {p.matches.includes(s) ? '✓ ' : ''}
                      {s}
                    </span>
                  ))
                )}
                {canEditSkills && (
                  <button
                    type="button"
                    className="link-button"
                    onClick={() => {
                      setEditing(p.email)
                      setDraft(p.skills.join(', '))
                    }}
                    aria-label={`Edit skills for ${p.name}`}
                  >
                    ✏️
                  </button>
                )}
              </div>
            )}
          </div>
        ))}
      </div>
      {error && (
        <p role="alert" className="alert alert-error">
          {error}
        </p>
      )}
    </div>
  )
}
