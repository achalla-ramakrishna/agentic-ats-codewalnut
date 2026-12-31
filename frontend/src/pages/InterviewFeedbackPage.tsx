import { useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom'
import { ROUND_LABEL, formatWhen, getFeedback, feedbackOpen, type FeedbackPage } from '../api/interviews'
import { useMe } from '../auth/AuthContext'
import { CandidatePack } from '../components/CandidatePack'
import { JobDescription } from '../components/JobDescription'
import { CodingRoomPanel } from '../components/CodingRoomPanel'
import { Conversation } from '../components/Conversation'
import { FeedbackCard } from '../components/FeedbackCard'
import { AttendanceField, DecisionField, HrFactsFields, RatingRows, SaveFeedback, TextField } from '../components/FeedbackFields'
import { Button, Card, PageHeader } from '../components/ui'
import { useFeedbackForm } from '../components/useFeedbackForm'
import '../components/tracker.css'

/** The short form (INT-25). "Give detailed feedback" opens the one that goes through the JD (INT-50). */
function FeedbackForm({ page, onSaved }: { page: FeedbackPage; onSaved: (p: FeedbackPage) => void }) {
  const f = useFeedbackForm(page, false, onSaved)
  const navigate = useNavigate()
  const { form } = f
  // Nice-to-haves are on the detailed form; here only if already rated.
  const areas = page.competencies.filter((c) => c.need !== 'NICE' || form.ratings.some((r) => r.competency === c.name && r.rating != null))

  async function openDetailed() {
    if (f.unsaved.current) {
      if (f.submitted ? !window.confirm('Leave without saving your changes here?') : !(await f.saveDraft())) return
    }
    navigate(`/interviews/${page.interview.id}/feedback/details`)
  }

  return (
    <form
      className="stack form-part"
      aria-label="Interview feedback"
      onSubmit={(e: FormEvent) => {
        e.preventDefault()
        void f.submit()
      }}
    >
      {page.detailed && f.scored && (
        <div className="row" style={{ justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
          <span className="muted" style={{ fontSize: 14 }}>
            More to say? Go through the JD, the coding assignment and the AI interview one by one.
          </span>
          <Button variant="secondary" size="sm" onClick={() => void openDetailed()}>
            Give detailed feedback
          </Button>
        </div>
      )}
      <AttendanceField f={f} />
      {f.scored && (
        <>
          <div>
            <strong>Rate each area</strong>
            {page.areasFrom && <div style={{ fontSize: 13 }}>{page.areasFrom}</div>}
            <div className="muted" style={{ fontSize: 13 }}>
              1 Weak · 2 Below the bar · 3 Meets the bar · 4 Strong. Leave an area blank if you didn&apos;t cover it.
            </div>
          </div>
          <div>
            <RatingRows areas={areas} ratings={form.ratings} onChange={f.setRating} notePlaceholder="Evidence (optional)" />
          </div>
          <div className="grid-2">
            <TextField label="Strengths" value={form.strengths} onChange={(strengths) => f.set({ strengths })} />
            <TextField label="Concerns" value={form.concerns} onChange={(concerns) => f.set({ concerns })} />
          </div>
          <TextField
            label="Questions you asked (so the next round doesn't repeat them)"
            value={form.questionsAsked}
            onChange={(questionsAsked) => f.set({ questionsAsked })}
          />
          <HrFactsFields f={f} />
          <DecisionField f={f} />
        </>
      )}
      <TextField
        label={f.scored ? 'Anything else (audio, setup, logistics)' : 'What happened'}
        value={form.notes}
        onChange={(notes) => f.set({ notes })}
      />
      <SaveFeedback f={f} />
    </form>
  )
}

/**
 * The interviewer's one screen: the Meet link, the candidate's details (INT-46) and the feedback form (INT-24…INT-27,
 * INT-44, INT-45). Staff only; the candidate never gets this link.
 */
export function InterviewFeedbackPage() {
  const { id = '' } = useParams()
  const me = useMe()
  const canOpenJobs = me.navigation.some((n) => n.key === 'jobs')
  const [page, setPage] = useState<FeedbackPage | null>(null)
  const [error, setError] = useState<string | null>(null)
  // Back from the detailed form, which saves and returns here.
  const [saved, setSaved] = useState((useLocation().state as { saved?: boolean } | null)?.saved === true)
  const [showJd, setShowJd] = useState(false)

  useEffect(() => {
    getFeedback(id)
      .then(setPage)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load the interview'))
  }, [id])

  if (error) {
    return (
      <div role="alert" className="alert alert-error">
        {error}
      </div>
    )
  }
  if (!page) return <p className="muted">Loading…</p>
  const i = page.interview
  const now = Date.now()
  const open = feedbackOpen(i)
  const inProgress = i.status === 'SCHEDULED' && new Date(i.startAt).getTime() <= now && now < new Date(i.endAt).getTime()

  return (
    <div className="stack">
      <PageHeader
        title={`Interview: ${i.candidateName}`}
        description={`${i.round ? `${ROUND_LABEL[i.round]} · ` : ''}${i.jobTitle} · ${formatWhen(i)}`}
        actions={
          <div className="row">
            {i.meetLink && i.status === 'SCHEDULED' && (
              <a className="btn btn-primary" href={i.meetLink} target="_blank" rel="noreferrer">
                📹 Join Google Meet
              </a>
            )}
            <Button variant="secondary" aria-expanded={showJd} onClick={() => setShowJd((s) => !s)}>
              {showJd ? 'Close JD' : 'Open JD'}
            </Button>
            <Link className="btn btn-secondary" to={`/interview-kits/${i.jobId}`}>
              Interview kit
            </Link>
            <Link className="btn btn-secondary" to="/interview-questions">
              Interview questions
            </Link>
            {canOpenJobs && (
              <Link className="btn btn-secondary" to={`/candidates/${i.applicationId}`}>
                Open candidate
              </Link>
            )}
          </div>
        }
      />
      {showJd && (
        <Card>
          <section aria-label="Job description">
            <h2 style={{ margin: 0, fontSize: 18 }}>{i.jobTitle}</h2>
            {page.jobDescription?.trim() ? (
              <JobDescription text={page.jobDescription} />
            ) : (
              <p className="muted">This opening has no job description yet. Ask the hiring team to add one.</p>
            )}
          </section>
        </Card>
      )}
      {saved && <div className="alert alert-info">Thanks, your feedback is saved.</div>}
      {i.status === 'CANCELLED' && <div className="alert alert-info">This interview was cancelled.</div>}
      {open && new Date(i.startAt).getTime() - now > 30 * 60 * 1000 && (
        <div className="alert alert-info">
          <strong>This interview is scheduled for {formatWhen(i)}.</strong> If it already happened, fill in the form anyway. Then
          cancel or reschedule the interview from the candidate&apos;s panel, so they don&apos;t expect another call at the
          scheduled time.
        </div>
      )}
      {open && (inProgress || (new Date(i.startAt).getTime() > now && new Date(i.startAt).getTime() - now <= 30 * 60 * 1000)) && (
        <div className="alert alert-info">
          <strong>{inProgress ? 'Interview in progress.' : 'Starting soon.'}</strong> Rate things as you notice them, such as
          communication, and add notes. Your form saves itself as a private draft; submit it when the interview ends.
        </div>
      )}
      <div className="interview-screen">
        <CandidatePack interviewId={i.id} />
        <section className="stack" aria-label="Your feedback">
          <h2 style={{ margin: 0, fontSize: 18 }}>Your feedback</h2>
          <CodingRoomPanel interviewId={i.id} jobId={i.jobId} cancelled={i.status === 'CANCELLED'} />
          {page.canSubmit && open && (
            <Card>
              <FeedbackForm
                key={page.mine && !page.mine.draft ? page.mine.updatedAt : 'form'}
                page={page}
                onSaved={(p) => {
                  setPage(p)
                  setSaved(true)
                }}
              />
            </Card>
          )}
          {!page.canSubmit && page.mine && <FeedbackCard feedback={page.mine} title="Your feedback" />}
          <h3 style={{ margin: '8px 0 0' }}>{page.onPanel ? "The rest of the panel's feedback" : 'Panel feedback'}</h3>
          {page.hiddenCount > 0 && (
            <p className="muted" style={{ margin: 0 }}>
              {page.hiddenCount} other {page.hiddenCount === 1 ? 'person has' : 'people have'} given feedback. You'll see it after you
              submit yours, so everyone's view stays independent.
            </p>
          )}
          {page.hiddenCount === 0 && page.others.length === 0 && (
            <p className="muted" style={{ margin: 0 }}>
              No feedback from others yet.
            </p>
          )}
          {page.others.map((f) => (
            <FeedbackCard key={f.authorEmail} feedback={f} title={f.authorName ? `${f.authorName} (${f.authorEmail})` : f.authorEmail} />
          ))}
          {page.onPanel && i.status !== 'CANCELLED' && (
            <Card className="stack">
              <h3 style={{ margin: 0 }}>Chat with the hiring team</h3>
              <Conversation
                applicationId={i.applicationId}
                channel="TEAM"
                candidateName={i.candidateName}
                candidateEmail={null}
                jobTitle={i.jobTitle}
                me={{ email: me.email, name: me.name }}
              />
            </Card>
          )}
        </section>
      </div>
    </div>
  )
}
