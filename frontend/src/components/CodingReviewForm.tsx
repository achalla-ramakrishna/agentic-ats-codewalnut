import { useState, type FormEvent } from 'react'
import { reviewTakeHome, TAKE_HOME_VERDICT, takeHomeJob, workLabel, type TakeHome, type TakeHomeReviewInput, type TakeHomeVerdict } from '../api/takeHome'
import { JobDescription } from './JobDescription'
import { ScaleRow } from './ScaleRow'
import { Button } from './ui'

const SCORES = [1, 2, 3, 4, 5].map((value) => ({ value }))
const VERDICTS: TakeHomeVerdict[] = ['NO_HIRE', 'MAYBE', 'HIRE']

/**
 * ASMT-55: the reviewer's form for a coding pull request: a score and a comment per area, what was good, what to improve,
 * what the interviewer should ask about, and a decision with its reason. The candidate never sees it.
 */
export function CodingReviewForm({ r, onDraft, onSaved }: { r: TakeHome; onDraft: () => void; onSaved: () => void }) {
  const [form, setForm] = useState<TakeHomeReviewInput>(() => ({
    scores: r.draft?.scores ?? r.scores,
    comments: r.draft?.comments ?? r.review?.comments ?? {},
    good: r.draft?.good ?? r.review?.good ?? '',
    improve: r.draft?.improve ?? r.review?.improve ?? '',
    ask: r.draft?.ask ?? r.review?.ask ?? '',
    reason: r.draft?.reason ?? r.review?.reason ?? r.reviewNotes ?? '',
    verdict: r.draft?.verdict ?? r.verdict,
  }))
  const [jd, setJd] = useState<{ title: string; description: string | null } | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const set = (patch: Partial<TakeHomeReviewInput>) => setForm((f) => ({ ...f, ...patch }))

  function score(area: string, value: number | null) {
    setForm((f) => {
      const { [area]: _, ...rest } = f.scores
      return { ...f, scores: value == null ? rest : { ...rest, [area]: value } }
    })
  }

  async function save(draft: boolean) {
    setError(null)
    if (!draft && !form.verdict) {
      setError('Choose Rejected, Maybe or Accepted.')
      return
    }
    if (!draft && !form.reason.trim()) {
      setError('Write the reason for your decision.')
      return
    }
    setBusy(true)
    try {
      await reviewTakeHome(r.id, form, draft)
      ;(draft ? onDraft : onSaved)()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save your review')
    } finally {
      setBusy(false)
    }
  }

  async function toggleJd() {
    if (jd) {
      setJd(null)
      return
    }
    try {
      setJd(await takeHomeJob(r.id))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not open the JD')
    }
  }

  function box(label: string, key: 'good' | 'improve' | 'ask') {
    return (
      <label className="field">
        {label}
        <textarea className="textarea form-text" maxLength={5000} value={form[key]} onChange={(e) => set({ [key]: e.target.value })} />
      </label>
    )
  }

  return (
    <form
      className="stack form-part"
      aria-label={`Review of ${r.candidateName}'s coding assignment`}
      onSubmit={(e: FormEvent) => {
        e.preventDefault()
        void save(false)
      }}
    >
      <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
        <Button size="sm" variant="secondary" aria-expanded={jd != null} onClick={() => void toggleJd()}>
          {jd ? 'Close JD' : 'Open JD'}
        </Button>
        {r.prUrl && (
          <a className="btn btn-secondary btn-sm" href={r.prUrl} target="_blank" rel="noreferrer">
            Open {workLabel(r.prUrl).toLowerCase()}
          </a>
        )}
      </div>
      {jd && (
        <section aria-label="Job description">
          <h3 style={{ margin: 0 }}>{jd.title}</h3>
          {jd.description?.trim() ? <JobDescription text={jd.description} /> : <p className="muted">This opening has no job description yet.</p>}
        </section>
      )}
      <div>
        <strong>Score each area</strong>
        <div className="muted" style={{ fontSize: 13 }}>
          1 is weak, 5 is excellent. Leave an area blank if you can&apos;t tell.
        </div>
      </div>
      {r.rubric.map((area) => {
        const [name, ...rest] = area.split(':')
        return (
          <ScaleRow
            key={area}
            name={name}
            guidance={rest.join(':').trim() || undefined}
            options={SCORES}
            value={form.scores[area] ?? null}
            onChange={(v) => score(area, v)}
            note={form.comments[area] ?? ''}
            onNote={(note) => set({ comments: { ...form.comments, [area]: note } })}
            noteLabel={`Comment on ${name}`}
            notePlaceholder="Comment (optional)"
          />
        )
      })}
      <div className="grid-2">
        {box('What was good', 'good')}
        {box('What needs improving', 'improve')}
      </div>
      {box('What the interviewer should ask about', 'ask')}
      <fieldset className="plain-fieldset">
        <legend>Your decision (required)</legend>
        <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
          {VERDICTS.map((v) => (
            <Button key={v} variant={form.verdict === v ? 'primary' : 'secondary'} aria-pressed={form.verdict === v} onClick={() => set({ verdict: v })}>
              {TAKE_HOME_VERDICT[v]}
            </Button>
          ))}
        </div>
      </fieldset>
      <label className="field">
        Reason (required)
        <textarea className="textarea form-text" maxLength={2000} value={form.reason} onChange={(e) => set({ reason: e.target.value })} />
      </label>
      <span className="muted" style={{ fontSize: 12 }}>
        The interviewer and the hiring team see this review. The candidate never does.
      </span>
      {error && (
        <p role="alert" className="alert alert-error">
          {error}
        </p>
      )}
      <div className="row" style={{ gap: 8 }}>
        <Button type="submit" disabled={busy}>
          {busy ? 'Saving…' : 'Save review'}
        </Button>
        {r.status !== 'REVIEWED' && (
          <Button variant="secondary" disabled={busy} onClick={() => void save(true)}>
            Save draft
          </Button>
        )}
      </div>
    </form>
  )
}
