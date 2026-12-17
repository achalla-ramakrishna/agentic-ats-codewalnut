import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { getHiringBrief, type BriefOpening, type HiringBrief } from '../api/hiringBrief'
import { Button } from '../components/ui'
import './HiringBriefPage.css'

/**
 * PIPE-42: the daily hiring brief, generated from Grove: headline numbers, rates, the pipeline per open opening,
 * the next three days of interviews booked in Grove, and what needs a decision. Print or save it as a two-page PDF.
 */
export function HiringBriefPage() {
  const [brief, setBrief] = useState<HiringBrief | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    getHiringBrief()
      .then(setBrief)
      .catch((e: Error) => setError(e.message))
  }, [])

  if (error)
    return (
      <p role="alert" className="alert alert-error">
        {error}
      </p>
    )
  if (!brief) return <p className="muted">Putting the brief together…</p>

  const date = new Date(`${brief.date}T00:00`)
    .toLocaleDateString('en-GB', { day: 'numeric', month: 'long', year: 'numeric' })
    .toUpperCase()
  const top = (
    <div className="brief-top">
      <span>CodeWalnut / Talent</span>
      <span>{date} · IST</span>
    </div>
  )
  const foot = (page: number) => (
    <div className="brief-foot">
      <span>ATS Grove / Internal hiring brief</span>
      <span>{page} / 2</span>
    </div>
  )
  const colours = ['#2c6148', '#8a4b23', '#5b7fa6', '#a07a2c', '#6e5a8a']
  const colourOf = (title: string) => colours[Math.max(0, brief.openings.findIndex((o) => o.title === title)) % colours.length]
  const maxDay = Math.max(1, ...brief.days.map((d) => d.interviews.length))
  const openings = brief.openings.slice(0, 4)

  return (
    <div className="stack">
      <div className="row brief-noprint" style={{ justifyContent: 'space-between', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
        <span className="muted" style={{ fontSize: 13 }}>
          From Grove's records as of {new Date(brief.generatedAt).toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' })}.
          Emails and calendar entries outside Grove aren't counted.
        </span>
        <Button size="sm" onClick={() => window.print()}>
          🖨 Print / save as PDF
        </Button>
      </div>
      <article className="brief" aria-label="Hiring brief">
        <section className="brief-page">
          {top}
          <h1>ATS Grove</h1>
          <p className="brief-lede">Daily hiring brief. {brief.headline}</p>
          <div className="brief-kpis">
            <Kpi n={brief.totals.applications} label="Applications in open openings" />
            <Kpi n={brief.totals.coffeeChatsSent} label="Sent a 15-minute AI Coffee Chat" />
            <Kpi n={brief.totals.aiSubmissions} label="AI interview submissions" />
            <Kpi n={brief.totals.selectedForInterview} label="Selected for interview" />
          </div>
          <div className="brief-rates">
            <div>
              <div className="brief-label">Coffee Chat take-up</div>
              {openings.filter((o) => o.coffeeChatsSent > 0).length === 0 && <p className="brief-note">No Coffee Chats sent yet.</p>}
              {openings
                .filter((o) => o.coffeeChatsSent > 0)
                .map((o, i) => (
                  <Rate key={o.id} title={o.title} done={o.coffeeChatsTaken} of={o.coffeeChatsSent} alt={i % 2 === 1} />
                ))}
            </div>
            <div>
              <div className="brief-label">AI interview submission rate</div>
              {openings.filter((o) => o.aiSent > 0).length === 0 && <p className="brief-note">No AI interviews sent yet.</p>}
              {openings
                .filter((o) => o.aiSent > 0)
                .map((o, i) => (
                  <Rate key={o.id} title={o.title} done={o.aiSubmitted} of={o.aiSent} alt={i % 2 === 1} />
                ))}
            </div>
          </div>
          <div className="brief-label">Pipeline by opening</div>
          {openings.length === 0 ? (
            <p className="brief-note">No open openings.</p>
          ) : (
            <div className="brief-table-wrap">
              <table className="brief-table">
                <thead>
                  <tr>
                    <th />
                    {openings.map((o) => (
                      <th key={o.id}>{o.title}</th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  <Row label="Applications / seats" openings={openings} value={(o) => `${o.applications} / ${o.seats ?? 'n.s.'}`} />
                  <Row label="Résumés on file" openings={openings} value={(o) => o.resumes} />
                  <Row label="AI Coffee Chats sent / taken" openings={openings} value={(o) => `${o.coffeeChatsSent} / ${o.coffeeChatsTaken}`} />
                  <Row label="AI interviews sent / submitted" openings={openings} value={(o) => `${o.aiSent} / ${o.aiSubmitted}`} />
                  <Row label="Reviewed by a person" openings={openings} value={(o) => o.reviewed} />
                  <Row label="Coding assignments sent / handed in" openings={openings} value={(o) => `${o.codingSent} / ${o.codingSubmitted}`} />
                  <Row label="Selected for interview" openings={openings} value={(o) => o.selectedForInterview} className="hl-green" />
                  <Row label="Interviewed" openings={openings} value={(o) => o.interviewed} />
                  <Row label="Shortlisted" openings={openings} value={(o) => o.shortlisted} className="hl-sand" />
                  <Row label="Offer sent / joined" openings={openings} value={(o) => o.offers} />
                </tbody>
              </table>
            </div>
          )}
          <p className="brief-note">
            Counts are current and cumulative for open openings{brief.openings.length > 4 ? ` (the 4 with the most applications of ${brief.openings.length})` : ''}. n.s. =
            no seat count set on the opening. AI interview counts include the AI Tech Interview, not Coffee Chats.
          </p>
          {foot(1)}
        </section>

        <section className="brief-page">
          {top}
          <h1>The next three days</h1>
          <p className="brief-lede">Use the interviews already booked to make decisions before opening another bulk batch.</p>
          {brief.days.map((d, i) =>
            i === 0 || d.interviews.length > 0 ? (
              <div key={d.date} className="brief-box green" style={{ marginTop: i === 0 ? 0 : 14 }}>
                <h3>{d.label}</h3>
                {d.interviews.length === 0 ? (
                  <p style={{ margin: 0, fontSize: 14 }}>Nothing booked in Grove.</p>
                ) : (
                  d.interviews.map((s) => (
                    <div key={s.startAt + s.candidate} className="brief-slot">
                      <b>
                        {time(s.startAt)}–{time(s.endAt)}
                      </b>
                      <span>
                        {s.candidate}
                        {s.interviewers && ` · ${s.interviewers}`} · {s.opening}
                      </span>
                    </div>
                  ))
                )}
              </div>
            ) : null,
          )}
          <div className="brief-label">Interviews booked in Grove</div>
          <div className="brief-legend" style={{ marginBottom: 8 }}>
            {openings.map((o) => (
              <span key={o.id}>
                <i style={{ background: colourOf(o.title) }} />
                {o.title}
              </span>
            ))}
          </div>
          {brief.days.map((d) => (
            <div key={d.date} className="brief-chart-row">
              <span>{d.label.replace(/^(Today|Tomorrow) · /, '')}</span>
              <div className="brief-stack">
                {d.byOpening.map((c) => (
                  <span key={c.opening} style={{ width: `${(c.count / maxDay) * 100}%`, background: colourOf(c.opening) }}>
                    {c.count}
                  </span>
                ))}
              </div>
              <span>{d.interviews.length}</span>
            </div>
          ))}
          <div className="brief-box sand" style={{ marginTop: 22 }}>
            <h3>What needs a decision</h3>
            {brief.decisions.length === 0 ? (
              <p className="brief-decision">Nothing waiting on a decision in Grove right now.</p>
            ) : (
              brief.decisions.map((d) => (
                <p key={d.kind + d.title} className="brief-decision">
                  <b>{d.title}:</b> {d.detail}{' '}
                  <Link className="brief-noprint" to={d.link}>
                    Open
                  </Link>
                </p>
              ))
            )}
          </div>
          <p className="brief-note">All times IST. Candidate details are for the hiring team.</p>
          {foot(2)}
        </section>
      </article>
    </div>
  )
}

function time(iso: string) {
  return new Date(iso)
    .toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit', timeZone: 'Asia/Kolkata' })
    .toLowerCase()
}

function Kpi({ n, label }: { n: number; label: string }) {
  return (
    <div className="brief-kpi">
      <strong>{n}</strong>
      <span>{label}</span>
    </div>
  )
}

function Rate({ title, done, of, alt }: { title: string; done: number; of: number; alt: boolean }) {
  const pct = of ? Math.round((done / of) * 100) : 0
  return (
    <div className="brief-rate">
      <div className="brief-rate-head">
        <span>{title}</span>
        <span>
          {done}/{of} · {pct}%
        </span>
      </div>
      <div className={`brief-bar${alt ? ' alt' : ''}`}>
        <span style={{ width: `${pct}%` }} />
      </div>
    </div>
  )
}

function Row({
  label,
  openings,
  value,
  className,
}: {
  label: string
  openings: BriefOpening[]
  value: (o: BriefOpening) => string | number
  className?: string
}) {
  return (
    <tr className={className}>
      <td>{label}</td>
      {openings.map((o) => (
        <td key={o.id}>{value(o)}</td>
      ))}
    </tr>
  )
}
