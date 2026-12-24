import type { ReactNode } from 'react'
import {
  ATTENDANCE_LABEL,
  RATING_LABEL,
  type Attendance,
  type Competency,
  type HrFacts,
  type Rating,
  type Recommendation,
} from '../api/interviews'
import { ScaleRow } from './ScaleRow'
import { Badge, Button } from './ui'
import type { FeedbackFormState } from './useFeedbackForm'

const ATTENDANCES: Attendance[] = ['HELD', 'ENDED_EARLY', 'CANDIDATE_NO_SHOW', 'INTERVIEWER_COULD_NOT_JOIN']
const SCALE = [1, 2, 3, 4].map((value) => ({ value, label: RATING_LABEL[value] }))

const isAccepted = (r: Recommendation | null) => r === 'YES' || r === 'STRONG_YES'
const isStrong = (r: Recommendation | null) => r === 'STRONG_YES' || r === 'STRONG_NO'
const decision = (accepted: boolean, strong: boolean): Recommendation =>
  accepted ? (strong ? 'STRONG_YES' : 'YES') : strong ? 'STRONG_NO' : 'NO'

export function AttendanceField({ f }: { f: FeedbackFormState }) {
  return (
    <fieldset className="plain-fieldset">
      <legend>How did it go?</legend>
      <div className="row" style={{ flexWrap: 'wrap', gap: 8 }}>
        {ATTENDANCES.map((a) => (
          <button
            key={a}
            type="button"
            aria-pressed={f.form.attendance === a}
            className={`chip${f.form.attendance === a ? ' chip-on' : ''}`}
            onClick={() => f.set({ attendance: a })}
          >
            {ATTENDANCE_LABEL[a]}
          </button>
        ))}
      </div>
    </fieldset>
  )
}

interface RatingRowsProps {
  areas: Competency[]
  ratings: Rating[]
  onChange: (name: string, patch: Partial<Rating>) => void
  notePlaceholder: string
  /** Offer "Not discussed" and show which areas the JD must have (the detailed form). */
  detailed?: boolean
}

export function RatingRows({ areas, ratings, onChange, notePlaceholder, detailed }: RatingRowsProps) {
  return areas.map((c) => {
    const r = ratings.find((x) => x.competency === c.name)
    return (
      <ScaleRow
        key={c.name}
        name={c.name}
        badge={
          detailed && c.need === 'MUST' ? <Badge tone="primary">Must have</Badge> : detailed && c.need === 'NICE' ? <Badge>Nice to have</Badge> : null
        }
        guidance={c.guidance}
        options={SCALE}
        value={r?.rating ?? null}
        onChange={(rating) => onChange(c.name, { rating, notDiscussed: null })}
        other={
          detailed
            ? {
                label: 'Not discussed',
                on: r?.notDiscussed === true,
                onClick: () => onChange(c.name, { rating: null, notDiscussed: r?.notDiscussed ? null : true }),
              }
            : undefined
        }
        note={r?.note ?? ''}
        onNote={(note) => onChange(c.name, { note })}
        noteLabel={`${c.name} note`}
        notePlaceholder={notePlaceholder}
      />
    )
  })
}

export function TextField({ label, value, onChange, max = 5000 }: { label: string; value: string; onChange: (v: string) => void; max?: number }) {
  return (
    <label className="field">
      {label}
      <textarea className="textarea form-text" maxLength={max} value={value} onChange={(e) => onChange(e.target.value)} />
    </label>
  )
}

/** Accepted or Rejected, and why (INT-45, INT-50). */
export function DecisionField({ f }: { f: FeedbackFormState }) {
  const { recommendation } = f.form
  const strong = isStrong(recommendation)
  return (
    <>
      <fieldset className="plain-fieldset stack" style={{ gap: 8 }}>
        <legend>Your decision (required)</legend>
        <div className="row" style={{ flexWrap: 'wrap', gap: 8 }}>
          {[true, false].map((accepted) => {
            const on = recommendation !== null && isAccepted(recommendation) === accepted
            return (
              <button
                key={String(accepted)}
                type="button"
                aria-pressed={on}
                className={`btn ${on ? (accepted ? 'btn-primary' : 'btn-danger') : 'btn-secondary'}`}
                style={{ minWidth: 150 }}
                onClick={() => f.set({ recommendation: decision(accepted, strong) })}
              >
                {accepted ? 'Accepted' : 'Rejected'}
              </button>
            )
          })}
        </div>
        {recommendation && (
          <label className="row" style={{ gap: 8, alignItems: 'center', fontSize: 14 }}>
            <input
              type="checkbox"
              checked={strong}
              onChange={(e) => f.set({ recommendation: decision(isAccepted(recommendation), e.target.checked) })}
            />
            I feel strongly about this
          </label>
        )}
      </fieldset>
      <TextField label="Reason (required)" value={f.form.reason} onChange={(reason) => f.set({ reason })} max={2000} />
      <span className="muted" style={{ fontSize: 12 }}>
        This is your view as the interviewer. Nothing is sent to the candidate; the hiring team makes the final decision.
      </span>
    </>
  )
}

/** INT-51: what the offer needs, asked in the HR round. */
export function HrFactsFields({ f }: { f: FeedbackFormState }) {
  const { hr } = f.form
  if (!hr) return null
  const set = (patch: Partial<HrFacts>) => f.set({ hr: { ...hr, ...patch } })
  return (
    <fieldset className="plain-fieldset">
      <legend>For the offer</legend>
      <div className="grid-2">
        <label className="field">
          Expected pay a year
          <input className="input" maxLength={200} value={hr.expectedPay ?? ''} onChange={(e) => set({ expectedPay: e.target.value })} />
        </label>
        <label className="field">
          Notice period
          <input className="input" maxLength={200} value={hr.noticePeriod ?? ''} onChange={(e) => set({ noticePeriod: e.target.value })} />
        </label>
        <label className="field">
          Can join on
          <input className="input" type="date" value={hr.canJoinOn ?? ''} onChange={(e) => set({ canJoinOn: e.target.value || null })} />
        </label>
      </div>
    </fieldset>
  )
}

/** The error, the buttons and where the draft stands. */
export function SaveFeedback({ f, children }: { f: FeedbackFormState; children?: ReactNode }) {
  return (
    <>
      <span className="muted" style={{ fontSize: 12 }}>
        Only CodeWalnut staff see feedback. The candidate and client contacts never do. Other panel members see yours once
        they&apos;ve given their own.
      </span>
      {f.error && (
        <div role="alert" className="alert alert-error">
          {f.error}
        </div>
      )}
      <div className="row" style={{ alignItems: 'center', flexWrap: 'wrap' }}>
        <Button type="submit" disabled={f.busy}>
          {f.busy ? 'Saving…' : f.submitted ? 'Update feedback' : 'Submit feedback'}
        </Button>
        {!f.submitted && (
          <Button variant="secondary" onClick={() => void f.saveDraft()} disabled={f.busy}>
            Save draft
          </Button>
        )}
        {children}
        {!f.submitted && (
          <span className="muted" role="status" style={{ fontSize: 13 }}>
            {f.draftSavedAt
              ? `Draft saved at ${new Date(f.draftSavedAt).toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit' })} · only you can see it`
              : 'Your notes save automatically as a private draft while you type.'}
          </span>
        )}
      </div>
    </>
  )
}
