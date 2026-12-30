import { useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import {
  getPack,
  packResumeUrl,
  ROUND_LABEL,
  saveRecording,
  type InterviewPack,
  type PackInterview,
} from '../api/interviews'
import { scoreSheetUrl, workLabel } from '../api/takeHome'
import { CodeReviewSummary, ScoreSheetLinks } from './CodeReviewPanel'
import { Badge, Button, Card } from './ui'
import './tracker.css'

const day = (at: string) => new Date(at).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })
/** Only web links are opened; anything else is shown as text. */
const isLink = (url: string | null): url is string => !!url && /^https?:\/\//i.test(url)
const good = (decision: string | null) => /^(select|hire|accepted|strongly accepted)/i.test(decision ?? '')

function Section({ title, badge, children }: { title: string; badge?: ReactNode; children: ReactNode }) {
  return (
    <Card>
      <section aria-label={title} className="stack" style={{ gap: 8 }}>
        <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap', gap: 8 }}>
          <h3 style={{ margin: 0 }}>{title}</h3>
          {badge}
        </div>
        {children}
      </section>
    </Card>
  )
}

function Line({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div style={{ whiteSpace: 'pre-wrap' }}>
      <strong>{label}:</strong> {children}
    </div>
  )
}

function Bullets({ label, items }: { label: string; items: string[] }) {
  if (items.length === 0) return null
  return (
    <div>
      <strong>{label}</strong>
      <ul style={{ margin: '4px 0 0', paddingLeft: 18 }}>
        {items.map((x) => (
          <li key={x}>{x}</li>
        ))}
      </ul>
    </div>
  )
}

function Recording({ url, transcript }: { url: string | null; transcript: string | null }) {
  return (
    <>
      {isLink(url) && (
        <a href={url} target="_blank" rel="noreferrer">
          Watch the recording
        </a>
      )}
      {transcript && (
        <details>
          <summary>Transcript</summary>
          <div style={{ whiteSpace: 'pre-wrap', maxHeight: 360, overflowY: 'auto', fontSize: 14, marginTop: 6 }}>{transcript}</div>
        </details>
      )}
    </>
  )
}

function Earlier({ i }: { i: PackInterview }) {
  return (
    <div className="stack" style={{ gap: 6 }}>
      <strong>
        {i.round ? ROUND_LABEL[i.round] : i.title} · {day(i.startAt)}
      </strong>
      {i.hidden > 0 && <span className="muted">Give your own feedback on that interview to see what others said.</span>}
      {i.feedback.map((f) => (
        <div key={f.author} className="stack" style={{ gap: 4 }}>
          <div>
            {f.author} {f.decision && <Badge tone={good(f.decision) ? 'primary' : 'danger'}>{f.decision}</Badge>}
          </div>
          {f.reason && <Line label="Reason">{f.reason}</Line>}
          {f.strengths && <Line label="Strengths">{f.strengths}</Line>}
          {f.concerns && <Line label="Concerns">{f.concerns}</Line>}
          {f.questionsAsked && <Line label="Already asked">{f.questionsAsked}</Line>}
          {f.forHr && <Line label="For the HR round to check">{f.forHr}</Line>}
          {f.notes && <Line label="Notes">{f.notes}</Line>}
        </div>
      ))}
      <Recording url={i.recordingUrl} transcript={i.transcript} />
    </div>
  )
}

/** INT-48: this interview's own recording, for whoever interviews next. */
function RecordingForm({ pack, onSaved }: { pack: InterviewPack; onSaved: (p: InterviewPack) => void }) {
  const [url, setUrl] = useState(pack.recordingUrl ?? '')
  const [transcript, setTranscript] = useState(pack.transcript ?? '')
  const [busy, setBusy] = useState(false)
  const [saved, setSaved] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError(null)
    setSaved(false)
    try {
      onSaved(await saveRecording(pack.interviewId, { recordingUrl: url.trim(), transcript: transcript.trim() }))
      setSaved(true)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save the recording')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="stack" aria-label="Recording" onSubmit={onSubmit} style={{ gap: 10 }}>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <label className="field">
        Recording link (Fathom or other)
        <input className="input" type="url" maxLength={1000} value={url} onChange={(e) => setUrl(e.target.value)} placeholder="https://fathom.video/share/…" />
      </label>
      <label className="field">
        Transcript (optional, paste it)
        <textarea
          className="textarea"
          style={{ fontFamily: 'inherit', fontSize: 14, minHeight: 90 }}
          maxLength={300000}
          value={transcript}
          onChange={(e) => setTranscript(e.target.value)}
        />
      </label>
      <div className="row" style={{ alignItems: 'center' }}>
        <Button type="submit" size="sm" disabled={busy}>
          {busy ? 'Saving…' : 'Save recording'}
        </Button>
        {saved && (
          <span className="muted" role="status">
            Saved. The next interviewers will see it.
          </span>
        )}
      </div>
    </form>
  )
}

/**
 * INT-46: the candidate pack: everything the earlier rounds produced, next to the feedback form on the interview's page.
 * Only the people on this interview and the hiring team can open it, and it never shows phone, email or salary.
 */
export function CandidatePack({ interviewId: id }: { interviewId: string }) {
  const [pack, setPack] = useState<InterviewPack | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    getPack(id)
      .then(setPack)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : "Could not load the candidate's details"))
  }, [id])

  if (error) {
    return (
      <div role="alert" className="alert alert-error">
        {error}
      </div>
    )
  }
  if (!pack) return <p className="muted">Loading the candidate’s details…</p>
  const { resume, coding } = pack

  return (
    <section className="stack" aria-label="Candidate details">
      <h2 style={{ margin: 0, fontSize: 18 }}>Candidate details</h2>
      {pack.missing.length > 0 && (
        <div className="alert alert-info">
          <strong>Not here yet:</strong> {pack.missing.join(', ')}.
        </div>
      )}

      <Section title="Résumé" badge={resume?.fitPercent != null && <Badge tone="primary">{resume.fitPercent}% fit to the JD</Badge>}>
        {!resume && <span className="muted">No résumé on file.</span>}
        {resume?.headline && <div>{resume.headline}</div>}
        {resume?.currentRole && <Line label="Now">{resume.currentRole}</Line>}
        {resume?.education && <Line label="Education">{resume.education}</Line>}
        {resume && resume.skills.length > 0 && <Line label="Skills">{resume.skills.join(', ')}</Line>}
        {resume?.fileName && (
          <a href={packResumeUrl(pack.interviewId)} target="_blank" rel="noreferrer">
            Open the résumé
          </a>
        )}
      </Section>

      {pack.aiInterviews.length === 0 && (
        <Section title="AI interview">
          <span className="muted">Not taken yet.</span>
        </Section>
      )}
      {pack.aiInterviews.map((a) => (
        <Section
          key={a.inviteId}
          title={pack.aiInterviews.length === 1 ? 'AI interview' : a.title}
          badge={a.score != null && <Badge tone="primary">{a.score}/100</Badge>}
        >
          {a.summary && <div>{a.summary}</div>}
          <Bullets label="Strengths" items={a.strengths} />
          <Bullets label="To check with the candidate" items={a.toCheck} />
          {a.verdicts.map((v) => (
            <div key={v.reviewer}>
              {v.reviewer} <Badge tone={good(v.decision) ? 'primary' : 'neutral'}>{v.decision}</Badge>
              {v.feedback && <div style={{ whiteSpace: 'pre-wrap' }}>{v.feedback}</div>}
            </div>
          ))}
          {a.verdicts.length === 0 && <span className="muted">No reviewer has decided yet.</span>}
          {a.canOpen && <Link to={`/ai-reviews/${a.inviteId}`} target="_blank">Open AI review</Link>}
        </Section>
      ))}

      <Section title="Coding assignment" badge={coding?.verdict && <Badge tone={good(coding.verdict) ? 'primary' : 'neutral'}>{coding.verdict}</Badge>}>
        {!coding && <span className="muted">Not sent.</span>}
        {coding && (
          <>
            <div>
              {coding.title} · {coding.status}
            </div>
            {isLink(coding.prUrl) && (
              <a href={coding.prUrl} target="_blank" rel="noreferrer">
                Open the {workLabel(coding.prUrl).toLowerCase()}
              </a>
            )}
            {coding.codeReview && coding.codeReview.score !== null && (
              <>
                <CodeReviewSummary review={coding.codeReview} />
                <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
                  <ScoreSheetLinks url={scoreSheetUrl(pack.interviewId, 'interviews')} name="the candidate" />
                </div>
              </>
            )}
            {coding.reason && <Line label={`Reason${coding.reviewer ? ` (${coding.reviewer})` : ''}`}>{coding.reason}</Line>}
            {coding.scores.length > 0 && (
              <ul style={{ margin: 0, paddingLeft: 18 }}>
                {coding.scores.map((s) => (
                  <li key={s.area}>
                    {s.area.split(':')[0]}: <strong>{s.score}</strong>/5
                    {s.comment && <span className="muted"> · {s.comment}</span>}
                  </li>
                ))}
              </ul>
            )}
            {coding.good && <Line label="What was good">{coding.good}</Line>}
            {coding.improve && <Line label="What needs improving">{coding.improve}</Line>}
            {coding.ask && <Line label="Ask about in the interview">{coding.ask}</Line>}
            {coding.reviewNotes && <Line label={`Review${coding.reviewer ? ` by ${coding.reviewer}` : ''}`}>{coding.reviewNotes}</Line>}
            {coding.candidateNotes && <Line label="The candidate's notes">{coding.candidateNotes}</Line>}
          </>
        )}
      </Section>

      {pack.earlier.length > 0 && (
        <Section title="Earlier interviews">
          {pack.earlier.map((i) => (
            <Earlier key={i.interviewId} i={i} />
          ))}
        </Section>
      )}

      {(pack.canEditRecording || pack.recordingUrl || pack.transcript) && (
        <Section title="This interview's recording">
          <Recording url={pack.recordingUrl} transcript={pack.transcript} />
          {pack.canEditRecording && <RecordingForm pack={pack} onSaved={setPack} />}
        </Section>
      )}
      <span className="muted" style={{ fontSize: 12 }}>
        For this interview&apos;s interviewers and the hiring team only. Please don&apos;t forward it. The candidate gets just the Google
        Meet invite.
      </span>
    </section>
  )
}
