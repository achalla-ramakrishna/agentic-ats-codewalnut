import { useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import {
  feedbackOpen,
  formatWhen,
  getFeedback,
  getPack,
  ROUND_LABEL,
  type AiMatch,
  type FeedbackPage,
  type InterviewPack,
} from '../api/interviews'
import { workLabel } from '../api/takeHome'
import { AttendanceField, DecisionField, RatingRows, SaveFeedback, TextField } from '../components/FeedbackFields'
import { Badge, Card, PageHeader } from '../components/ui'
import { useFeedbackForm } from '../components/useFeedbackForm'
import '../components/tracker.css'

const MATCHES: { value: AiMatch; label: string }[] = [
  { value: 'YES', label: 'Yes' },
  { value: 'PARTLY', label: 'Partly' },
  { value: 'NO', label: 'No' },
]

function Part({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Card>
      <section aria-label={title} className="stack" style={{ gap: 10 }}>
        <h2 style={{ margin: 0, fontSize: 18 }}>{title}</h2>
        {children}
      </section>
    </Card>
  )
}

const isLink = (url: string | null): url is string => !!url && /^https?:\/\//i.test(url)

function CodingResult({ coding }: { coding: NonNullable<InterviewPack['coding']> }) {
  const facts = [
    ['Reason', coding.reason],
    ['What was good', coding.good],
    ['What needs improving', coding.improve],
    ['Ask about', coding.ask],
    ['Review', coding.reviewNotes],
  ].filter(([, text]) => text)
  return (
    <div className="alert alert-info stack" style={{ gap: 6 }}>
      <div>
        {coding.verdict ? (
          <>
            {coding.reviewer ?? 'The reviewer'} decided <strong>{coding.verdict}</strong>
          </>
        ) : (
          <>Not reviewed yet ({coding.status}).</>
        )}
        {coding.scores.length > 0 && <> · {coding.scores.map((s) => `${s.area.split(':')[0]} ${s.score}/5`).join(' · ')}</>}
      </div>
      {facts.map(([label, text]) => (
        <div key={label} style={{ whiteSpace: 'pre-wrap' }}>
          <strong>{label}:</strong> {text}
        </div>
      ))}
      {isLink(coding.prUrl) && (
        <a href={coding.prUrl} target="_blank" rel="noreferrer">
          Open {workLabel(coding.prUrl).toLowerCase()}
        </a>
      )}
    </div>
  )
}

function DetailedForm({ page, pack, onSaved }: { page: FeedbackPage; pack: InterviewPack; onSaved: () => void }) {
  const f = useFeedbackForm(page, true, onSaved)
  const { form } = f
  const detail = form.detail
  const jd = page.competencies.filter((c) => c.need === 'MUST' || c.need === 'NICE')
  const general = page.competencies.filter((c) => c.need !== 'MUST' && c.need !== 'NICE')
  // Numbered by what this candidate had: no coding assignment or AI interview, no part for it.
  const titles = ['What the JD asks for', ...(pack.coding ? ['Coding Assignment'] : []), 'In Person Interview']
    .concat(pack.aiInterviews.length > 0 ? ['AI Interview'] : [])
    .concat('Overall')
  const part = (name: string) => `${titles.indexOf(name) + 1}. ${name}`

  return (
    <form
      className="stack form-part"
      aria-label="Detailed feedback"
      onSubmit={(e: FormEvent) => {
        e.preventDefault()
        void f.submit()
      }}
    >
      <Card>
        <AttendanceField f={f} />
      </Card>
      {f.scored && detail && (
        <>
          <p className="muted" style={{ margin: 0 }}>
            1 Weak · 2 Below the bar · 3 Meets the bar · 4 Strong
          </p>
          <Part title={part('What the JD asks for')}>
            {jd.length === 0 ? (
              <p className="muted" style={{ margin: 0 }}>
                This opening&apos;s JD names no skills yet, so there is nothing to go through here.
              </p>
            ) : (
              <div>
                <RatingRows areas={jd} ratings={form.ratings} onChange={f.setRating} notePlaceholder="What did they show?" detailed />
              </div>
            )}
          </Part>
          {pack.coding && (
            <Part title={part('Coding Assignment')}>
              <CodingResult coding={pack.coding} />
              <div>
                <RatingRows areas={page.codingAreas ?? []} ratings={detail.coding ?? []} onChange={f.setCoding} notePlaceholder="What did they show?" detailed />
              </div>
            </Part>
          )}
          <Part title={part('In Person Interview')}>
            <div>
              <RatingRows areas={general} ratings={form.ratings} onChange={f.setRating} notePlaceholder="What did they show?" detailed />
            </div>
            <TextField label="Questions you asked and how they answered" value={form.questionsAsked} onChange={(questionsAsked) => f.set({ questionsAsked })} />
          </Part>
          {pack.aiInterviews.length > 0 && (
            <Part title={part('AI Interview')}>
              {pack.aiInterviews.map((a) => (
                <div key={a.inviteId} className="alert alert-info">
                  <strong>{a.title}</strong> {a.score != null && <Badge tone="primary">{a.score}/100</Badge>}
                  {a.summary && <div>{a.summary}</div>}
                </div>
              ))}
              <fieldset className="plain-fieldset">
                <legend>Does it match what you saw?</legend>
                <div className="row" style={{ gap: 8 }}>
                  {MATCHES.map((m) => (
                    <button
                      key={m.value}
                      type="button"
                      aria-pressed={detail.aiMatch === m.value}
                      className={`chip${detail.aiMatch === m.value ? ' chip-on' : ''}`}
                      onClick={() => f.setDetail({ aiMatch: detail.aiMatch === m.value ? null : m.value })}
                    >
                      {m.label}
                    </button>
                  ))}
                </div>
              </fieldset>
              {(detail.aiMatch === 'PARTLY' || detail.aiMatch === 'NO' || detail.aiDifference) && (
                <TextField label="What was different?" value={detail.aiDifference ?? ''} onChange={(aiDifference) => f.setDetail({ aiDifference })} max={2000} />
              )}
            </Part>
          )}
          <Part title={part('Overall')}>
            <div className="grid-2">
              <TextField label="Strengths" value={form.strengths} onChange={(strengths) => f.set({ strengths })} />
              <TextField label="Concerns" value={form.concerns} onChange={(concerns) => f.set({ concerns })} />
            </div>
            <TextField label="For the HR round to check" value={detail.forHr ?? ''} onChange={(forHr) => f.setDetail({ forHr })} max={2000} />
            <DecisionField f={f} />
          </Part>
        </>
      )}
      <Card>
        <div className="stack" style={{ gap: 12 }}>
          <TextField label={f.scored ? 'Anything else' : 'What happened'} value={form.notes} onChange={(notes) => f.set({ notes })} />
          <SaveFeedback f={f} />
        </div>
      </Card>
    </form>
  )
}

/** INT-50: feedback that goes through the JD, the coding assignment, the interview and the AI interview, one part each. */
export function DetailedFeedbackPage() {
  const { id = '' } = useParams()
  const navigate = useNavigate()
  const [loaded, setLoaded] = useState<{ page: FeedbackPage; pack: InterviewPack } | null>(null)
  const [error, setError] = useState<string | null>(null)
  const back = `/interviews/${id}/feedback`

  useEffect(() => {
    Promise.all([getFeedback(id), getPack(id)])
      .then(([page, pack]) => setLoaded({ page, pack }))
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load the interview'))
  }, [id])

  if (error) {
    return (
      <div role="alert" className="alert alert-error">
        {error}
      </div>
    )
  }
  if (!loaded) return <p className="muted">Loading…</p>
  const { page, pack } = loaded
  const i = page.interview
  return (
    <div className="stack">
      <PageHeader
        title={`Detailed feedback: ${i.candidateName}`}
        description={`${i.round ? `${ROUND_LABEL[i.round]} · ` : ''}${i.jobTitle} · ${formatWhen(i)}`}
        actions={
          <Link className="btn btn-secondary" to={back}>
            Back to the interview
          </Link>
        }
      />
      {page.canSubmit && page.detailed && feedbackOpen(i) ? (
        <DetailedForm page={page} pack={pack} onSaved={() => navigate(back, { state: { saved: true } })} />
      ) : (
        <div className="alert alert-info">You can&apos;t give detailed feedback on this interview.</div>
      )}
    </div>
  )
}
