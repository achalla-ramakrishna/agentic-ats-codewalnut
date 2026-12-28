import { useCallback, useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { listInterviewRequests, type InterviewRequest } from '../api/interviewRequests'
import {
  formatWhen,
  listFeedbackDue,
  listHrRoundsToBook,
  listRecentInterviews,
  listUpcomingInterviews,
  ROUND_LABEL,
  type HrRoundToBook,
  type Interview,
  type RecentInterview,
} from '../api/interviews'
import { listJobs, type Job } from '../api/tracker'
import { useMe } from '../auth/AuthContext'
import { Dialog } from '../components/Dialog'
import { HiringFlowList } from '../components/HiringFlowList'
import { HiringSyncLine, useSyncVersion } from '../components/HiringSync'
import { HrRoundToBookRow } from '../components/HrRoundsToBook'
import { AskFeedbackButton } from '../components/InterviewEmailButton'
import { InterviewRequestCard } from '../components/InterviewRequestCard'
import { StepStatusForm } from '../components/StepStatusForm'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import '../components/tracker.css'

const ABOUT: Record<string, string> = {
  'Hiring steps': 'Choose an opening, then a step, to see who is there. Nothing goes to a candidate until you send it.',
  'HR interviews': 'Candidates the interviewers accepted: book the HR round and record how it went.',
  'My interviews': 'Your interviews. Details and feedback opens the candidate’s details, the Google Meet link and the feedback form.',
}

/** The hiring step each round is. */
const STEP = { SCREENING: 'CALL', IN_PERSON: 'IN_PERSON', HR: 'HR' } as const

/**
 * The hiring team's Hiring steps (INT-56): one opening, or all open ones, step by step, then its interviews. HR and interviewers
 * have their own interviews here, in the order they need someone (INT-53): feedback they owe, who to book (INT-51), what is coming
 * up, then what is done. The API decides who sees what.
 */
export function InterviewsPage() {
  const me = useMe()
  const title = me.navigation.find((n) => n.key === 'interviews')?.label ?? 'Hiring steps'
  const team = me.capabilities.includes('VIEW_CANDIDATES')
  const canAsk = me.capabilities.includes('MANAGE_JOBS')
  /** The hiring team starts every step here, the HR round too (INT-54); HR only has its own round. */
  const startsSteps = canAsk && team
  const booksHr = !startsSteps && (canAsk || me.capabilities.includes('RUN_HR_ROUNDS'))
  const [upcoming, setUpcoming] = useState<Interview[] | null>(null)
  const [due, setDue] = useState<Interview[]>([])
  const [recent, setRecent] = useState<RecentInterview[]>([])
  const [toBook, setToBook] = useState<HrRoundToBook[]>([])
  const [requests, setRequests] = useState<InterviewRequest[]>([])
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [telling, setTelling] = useState<Interview | null>(null)
  const [params, setParams] = useSearchParams()
  const [jobs, setJobs] = useState<Job[] | null>(null)
  const asked = params.get('opening') ?? ''
  // An old link to an opening that has closed since shows them all.
  const jobId = team && (!jobs || jobs.some((j) => j.id === asked)) ? asked : ''
  useEffect(() => {
    if (!team) return
    listJobs()
      .then((all) => setJobs(all.filter((j) => j.status === 'OPEN')))
      .catch(() => undefined)
  }, [team])

  const load = useCallback(() => {
    listFeedbackDue().then(setDue).catch(() => undefined)
    listRecentInterviews().then(setRecent).catch(() => undefined)
    listInterviewRequests()
      .then((all) => setRequests(all.filter((r) => r.status === 'WAITING' || r.status === 'WINDOWS_GIVEN')))
      .catch(() => undefined)
    if (booksHr) listHrRoundsToBook().then(setToBook).catch(() => undefined)
    listUpcomingInterviews()
      .then(setUpcoming)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load interviews'))
  }, [booksHr])
  const synced = useSyncVersion()
  useEffect(load, [load, synced])

  const here = (x: { jobId: string }) => !jobId || x.jobId === jobId
  const gaveTimes = requests.filter((r) => r.status === 'WINDOWS_GIVEN' && here(r))
  const waiting = requests.filter((r) => r.status === 'WAITING' && here(r))
  const coming = upcoming?.filter(here)
  // Not once the team said how it went, or the candidate has gone further or left (INT-55).
  const missing = recent.filter((r) => r.submitted < r.panelSize && !r.settled && !(r.onPanel && !r.mineSubmitted) && here(r.interview))
  const done = recent.filter((r) => r.submitted >= r.panelSize && here(r.interview))
  const changed = (message: string) => {
    setNotice(message)
    load()
  }

  function who(i: Interview) {
    return (
      <div>
        {team ? (
          <Link className="list-name" to={`/candidates/${i.applicationId}`}>
            {i.candidateName}
          </Link>
        ) : (
          <strong>{i.candidateName}</strong>
        )}
        <div className="muted">
          {i.jobTitle}
          {i.round ? ` · ${ROUND_LABEL[i.round]}` : ''} · {formatWhen(i)}
        </div>
        {i.candidateReply === 'declined' && <Badge tone="danger">Declined the invitation</Badge>}
        {i.joined && <div className="muted">{i.joined.startsWith('Nobody') ? i.joined : `In the Google Meet: ${i.joined}`}</div>}
      </div>
    )
  }

  return (
    <div className="stack">
      <PageHeader title={title} description={ABOUT[title] ?? ABOUT['Hiring steps']} />
      <HiringSyncLine />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {notice && <div className="alert alert-info">{notice}</div>}

      {team && (
        <>
          <label className="field choose-opening">
            Opening
            <select
              className="input"
              value={jobs ? jobId : ''}
              onChange={(e) => setParams(e.target.value ? { opening: e.target.value } : {}, { replace: true })}
            >
              <option value="">All open positions</option>
              {jobs?.map((j) => (
                <option key={j.id} value={j.id}>
                  {j.title}
                </option>
              ))}
            </select>
          </label>
          <HiringFlowList jobId={jobId} canStart={canAsk} canMessage={me.capabilities.includes('MESSAGE_CANDIDATES')} onStarted={load} />
        </>
      )}

      {due.length > 0 && (
        <Section title="Waiting for your feedback">
          {due.map((i) => (
            <li key={i.id} className="list-row">
              {who(i)}
              <Link className="btn btn-sm btn-primary" to={`/interviews/${i.id}/feedback`}>
                Give feedback
              </Link>
            </li>
          ))}
        </Section>
      )}

      {toBook.length > 0 && (
        <Section title="Accepted by the interviewers: book the HR round">
          {toBook.map((r) => (
            <HrRoundToBookRow
              key={r.applicationId}
              row={r}
              onBooked={(i) => changed(`Booked the HR round with ${r.candidateName}: ${formatWhen(i)}.${i.notice ? ` ${i.notice}` : ''}`)}
            />
          ))}
        </Section>
      )}

      {gaveTimes.length > 0 && (
        <section className="stack" aria-label="The candidate gave times: pick one">
          <h2 className="list-title">The candidate gave times: pick one</h2>
          {gaveTimes.map((r) => (
            <InterviewRequestCard key={r.id} r={r} onChange={changed} />
          ))}
        </section>
      )}

      <Section title="Coming up">
        {!upcoming && !error && <li className="muted">Loading…</li>}
        {coming?.length === 0 && <li className="muted">No interviews are booked.</li>}
        {coming?.map((i) => (
          <li key={i.id} className="list-row">
            {who(i)}
            <div className="row">
              {i.meetLink && (
                <a className="btn btn-sm btn-secondary" href={i.meetLink} target="_blank" rel="noreferrer">
                  Join Google Meet
                </a>
              )}
              <Link className="btn btn-sm btn-primary" to={`/interviews/${i.id}/feedback`}>
                Details and feedback
              </Link>
            </div>
          </li>
        ))}
      </Section>

      {waiting.length > 0 && (
        <details>
          <summary>
            Waiting for {waiting.length} candidate{waiting.length === 1 ? '' : 's'} to give times
          </summary>
          <div className="stack" style={{ marginTop: 12 }}>
            {waiting.map((r) => (
              <InterviewRequestCard key={r.id} r={r} onChange={changed} />
            ))}
          </div>
        </details>
      )}

      {missing.length > 0 && (
        <Section title="Feedback missing">
          {missing.map((r) => (
            <li key={r.interview.id} className="list-row">
              {who(r.interview)}
              <div className="row">
                <Badge tone="danger">{`${r.submitted} of ${r.panelSize} in`}</Badge>
                {canAsk && r.interview.round && (
                  <Button size="sm" aria-label={`Say how it went: ${r.interview.candidateName}`} onClick={() => setTelling(r.interview)}>
                    Say how it went
                  </Button>
                )}
                {canAsk && <AskFeedbackButton interviewId={r.interview.id} candidateName={r.interview.candidateName} />}
                <Link className="btn btn-sm btn-secondary" to={`/interviews/${r.interview.id}/feedback`}>
                  Details and feedback
                </Link>
              </div>
            </li>
          ))}
        </Section>
      )}

      {done.length > 0 && (
        <details>
          <summary>Done in the last 30 days: {done.length}</summary>
          <div style={{ marginTop: 12 }}>
            <Section title="Done in the last 30 days">
              {done.map((r) => (
                <li key={r.interview.id} className="list-row">
                  {who(r.interview)}
                  <Link className="btn btn-sm btn-secondary" to={`/interviews/${r.interview.id}/feedback`}>
                    View feedback
                  </Link>
                </li>
              ))}
            </Section>
          </div>
        </details>
      )}

      {telling?.round && (
        <Dialog title={`${ROUND_LABEL[telling.round]}: ${telling.candidateName}`} onClose={() => setTelling(null)}>
          <StepStatusForm
            applicationId={telling.applicationId}
            step={{ key: STEP[telling.round], label: ROUND_LABEL[telling.round], mark: null }}
            name={telling.candidateName}
            onDone={(message) => {
              setTelling(null)
              changed(message)
            }}
            onClose={() => setTelling(null)}
          />
        </Dialog>
      )}
    </div>
  )
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <Card>
      <h2 className="list-title">{title}</h2>
      <ul className="list-rows" aria-label={title}>
        {children}
      </ul>
    </Card>
  )
}
