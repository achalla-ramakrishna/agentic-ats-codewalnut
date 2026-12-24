import { ATTENDANCE_LABEL, RATING_LABEL, RECOMMENDATION_LABEL, type AiMatch, type Feedback, type Rating } from '../api/interviews'
import { Badge, Card } from './ui'

const AI_MATCH: Record<AiMatch, string> = { YES: 'Yes', PARTLY: 'Partly', NO: 'No' }

function Ratings({ of }: { of: Rating[] }) {
  if (of.length === 0) return null
  return (
    <ul style={{ margin: 0, paddingLeft: 18 }}>
      {of.map((r) => (
        <li key={r.competency}>
          {r.competency}:{' '}
          {r.rating == null ? (
            'Not discussed'
          ) : (
            <>
              <strong>{r.rating}</strong> {RATING_LABEL[r.rating]}
            </>
          )}
          {r.note ? <span className="muted"> · {r.note}</span> : null}
        </li>
      ))}
    </ul>
  )
}

function Line({ label, text }: { label: string; text: string | null | undefined }) {
  return text ? (
    <div style={{ whiteSpace: 'pre-wrap' }}>
      <strong>{label}:</strong> {text}
    </div>
  ) : null
}

const answered = (ratings: Rating[] | null | undefined) => (ratings ?? []).filter((r) => r.rating != null || r.notDiscussed)

/** One person's feedback in full, short or detailed. */
export function FeedbackCard({ feedback, title }: { feedback: Feedback; title: string }) {
  const { recommendation, detail, hr } = feedback
  const coding = answered(detail?.coding)
  return (
    <Card>
      <div className="stack" style={{ gap: 8 }}>
        <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
          <strong>{title}</strong>
          <div className="row" style={{ gap: 6 }}>
            {feedback.attendance !== 'HELD' && <Badge>{ATTENDANCE_LABEL[feedback.attendance]}</Badge>}
            {recommendation && (
              <Badge tone={recommendation === 'YES' || recommendation === 'STRONG_YES' ? 'primary' : 'danger'}>
                {RECOMMENDATION_LABEL[recommendation]}
              </Badge>
            )}
            {feedback.averageRating != null && <Badge>Average {feedback.averageRating} / 4</Badge>}
          </div>
        </div>
        <Line label="Reason" text={feedback.reason} />
        <Ratings of={answered(feedback.ratings)} />
        {coding.length > 0 && (
          <div>
            <strong>Coding assignment</strong>
            <Ratings of={coding} />
          </div>
        )}
        {detail?.aiMatch && (
          <Line label="Does the AI interview match" text={AI_MATCH[detail.aiMatch] + (detail.aiDifference ? `. ${detail.aiDifference}` : '')} />
        )}
        <Line label="Strengths" text={feedback.strengths} />
        <Line label="Concerns" text={feedback.concerns} />
        <Line label="Questions asked" text={feedback.questionsAsked} />
        <Line label="For the HR round to check" text={detail?.forHr} />
        <Line label="Expected pay a year" text={hr?.expectedPay} />
        <Line label="Notice period" text={hr?.noticePeriod} />
        <Line
          label="Can join on"
          text={hr?.canJoinOn && new Date(`${hr.canJoinOn}T00:00`).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })}
        />
        <Line label="Notes" text={feedback.notes} />
        <span className="muted" style={{ fontSize: 12 }}>
          {new Date(feedback.updatedAt).toLocaleString('en-IN')}
        </span>
      </div>
    </Card>
  )
}
