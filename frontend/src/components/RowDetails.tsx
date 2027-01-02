import { useEffect, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { getReview } from '../api/aiReviews'
import { getInsight } from '../api/insights'
import { getJoining } from '../api/joining'
import { getJourney, type JourneyStep, type StartKey } from '../api/openingDashboard'
import { getScorecard, scoreSheetUrl } from '../api/takeHome'
import { JoiningAnswers } from './WillTheyJoin'

/** How many lines of each kind; the rest is on the candidate's page. */
const MOST = 3
const NOTE = 160

const day = (at: string) => new Date(at).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', timeZone: 'Asia/Kolkata' })
const short = (text: string) => (text.length > NOTE ? `${text.slice(0, NOTE).trim()}…` : text)

/** Asks when it is shown, and again when somebody points at the line again, so it is never an old answer. */
function Asked<T>({ ask, children }: { ask: () => Promise<T>; children: (found: T) => ReactNode }) {
  const [found, setFound] = useState<T | null>(null)
  const [error, setError] = useState<string | null>(null)
  // Only once for each time it opens: the caller's function is a new one on every draw.
  const [first] = useState(() => ask)
  useEffect(() => {
    let here = true
    first()
      .then((f) => here && setFound(f))
      .catch((e: unknown) => here && setError(e instanceof Error ? e.message : 'Could not load this'))
    return () => {
      here = false
    }
  }, [first])
  if (error) return <div role="alert">{error}</div>
  return found === null ? <div className="muted">Loading…</div> : <>{children(found)}</>
}

function Lines({ title, lines }: { title: string; lines: (string | null | undefined)[] }) {
  const some = lines.filter((l): l is string => !!l).slice(0, MOST)
  if (some.length === 0) return null
  return (
    <div>
      <b>{title}</b>
      <ul>
        {some.map((l) => (
          <li key={l}>{short(l)}</li>
        ))}
      </ul>
    </div>
  )
}

function Scores({ rows }: { rows: [string, string][] }) {
  return rows.length === 0 ? null : (
    <dl className="peek-scores">
      {rows.map(([label, points]) => (
        <div key={label}>
          <dt>{label}</dt>
          <dd>{points}</dd>
        </div>
      ))}
    </dl>
  )
}

/** PIPE-78: one hiring step: who and when, the score by area with what was good and what was missing, what was said, and its links. */
export function StepDetails({ applicationId, step, to }: { applicationId: string; step: StartKey; to: string | null }) {
  const interview = to?.startsWith('/ai-reviews/') ? to.slice('/ai-reviews/'.length) : null
  return (
    <Asked ask={() => getJourney(applicationId)}>
      {({ steps }) => {
        const s = steps.find((x) => x.key === step)
        return s ? (
          <>
            {(s.result || s.who || s.at) && <div className="muted">{[s.result, s.who?.split('@')[0], s.at && day(s.at)].filter(Boolean).join(' · ')}</div>}
            {s.scorecard && <Code takeHomeId={s.scorecard} />}
            {interview && <Answers inviteId={interview} />}
            <Said step={s} />
            {s.links.length > 0 && (
              <div className="row">
                {s.links.map((l) =>
                  l.external ? (
                    <a key={l.href} href={l.href} target="_blank" rel="noreferrer">
                      {l.label}
                    </a>
                  ) : (
                    <Link key={l.href} to={l.href}>
                      {l.label}
                    </Link>
                  ),
                )}
              </div>
            )}
          </>
        ) : null
      }}
    </Asked>
  )
}

/** What they wrote and what the team noted; not the invitations and reminders we sent. */
function Said({ step }: { step: JourneyStep }) {
  return <Lines title="Latest" lines={step.notes.filter((n) => n.text && (n.in || !/email|whatsapp|message/i.test(n.how))).map((n) => `${day(n.at)}, ${n.in ? 'they wrote' : n.how}: ${n.text}`)} />
}

function Code({ takeHomeId }: { takeHomeId: string }) {
  return (
    <Asked ask={() => getScorecard(takeHomeId)}>
      {({ problem, versions: [v] }) => (
        <>
          {problem && <div>{problem}</div>}
          {v && (
            <>
              {v.summary && <div>{v.summary}</div>}
              <Scores rows={v.scores.map((s) => [s.label, s.most === 0 ? 'Not asked' : `${s.points}/${s.most}`])} />
              <Lines title="Good" lines={v.strengths.map((l) => l.title)} />
              <Lines title="Missing" lines={v.gaps.map((l) => l.title)} />
              <div>
                <a href={scoreSheetUrl(takeHomeId)} target="_blank" rel="noreferrer">
                  Scoring sheet (PDF)
                </a>
              </div>
            </>
          )}
        </>
      )}
    </Asked>
  )
}

function Answers({ inviteId }: { inviteId: string }) {
  return (
    <Asked ask={() => getReview(inviteId)}>
      {({ detail: { review: r }, verdicts }) => (
        <>
          {r?.summary && <div>{r.summary}</div>}
          {r && <Scores rows={r.areas.map((a) => [a.label, a.rating === 0 ? 'Not asked' : `${a.rating}/5`])} />}
          <Lines title="Good" lines={r?.strengths ?? []} />
          <Lines title="To check" lines={r?.toCheck ?? []} />
          <Lines title="Our reviewers" lines={verdicts.map((v) => `${v.reviewerName}: ${v.decisionLabel}${v.feedback ? `. ${v.feedback}` : ''}`)} />
        </>
      )}
    </Asked>
  )
}

/** PIPE-78: what the résumé shows for the opening, before anybody opens the file. */
export function ResumeDetails({ applicationId }: { applicationId: string }) {
  return (
    <Asked ask={() => getInsight(applicationId)}>
      {({ fitPercent, headline, profile }) =>
        profile ? (
          <>
            {fitPercent !== null && <div>{fitPercent}% match with the opening</div>}
            {headline && <div>{headline}</div>}
            <Lines title="Strengths" lines={profile.strengths ?? []} />
            <Lines title="Not on the résumé" lines={profile.gaps ?? []} />
            {(profile.skills ?? []).length > 0 && <div className="muted">{profile.skills!.slice(0, 12).join(', ')}</div>}
          </>
        ) : (
          <div className="muted">It hasn’t been read yet. Press the line to open the file.</div>
        )
      }
    </Asked>
  )
}

/** PIPE-78: notice, salaries and other offers, as on the candidate's page (CAND-13): salaries only for whoever may see them, and logged. */
export function JoiningDetails({ applicationId }: { applicationId: string }) {
  return <Asked ask={() => getJoining(applicationId)}>{(joining) => <JoiningAnswers joining={joining} />}</Asked>
}
