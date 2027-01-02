import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link, Navigate, useSearchParams } from 'react-router-dom'
import { findCandidates, getSharedAnswer, type CandidateList, type CandidateSearch, type SharedAnswer } from '../api/candidates'
import { listJobs, type Job } from '../api/tracker'
import { useMe } from '../auth/AuthContext'
import { SharedAnswerCard } from '../components/AnswerCard'
import { HIRING_STEPS } from '../components/hiringSteps'
import { PdfAndShare } from '../components/PdfAndShare'
import { useScout } from '../components/scoutContext'
import { SCOUT } from '../components/scoutName'
import { Button, Card, PageHeader } from '../components/ui'
import '../components/tracker.css'
import './CandidatesPage.css'

const NO_FILTERS: CandidateSearch = { q: '', jobId: '', step: '', waitingOn: '', status: 'ACTIVE', minScore: '', quietDays: '' }
const KEYS = Object.keys(NO_FILTERS) as (keyof CandidateSearch)[]

/** A question isn't a name to look for: it waits for Ask Scout. */
const isQuestion = (text: string) => text.includes('?') || text.trim().split(/\s+/).length > 4

function daysAgo(iso: string | null) {
  if (!iso) return 'Not yet'
  const midnight = (d: Date) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime()
  const days = Math.round((midnight(new Date()) - midnight(new Date(iso))) / 86_400_000)
  return days <= 0 ? 'Today' : days === 1 ? 'Yesterday' : `${days} days ago`
}

/**
 * PIPE-55, PIPE-62: everyone across the openings, what is happening with each, and who has to act. One box finds a person or asks the
 * AI, Scout, whose chat opens at the bottom right (ASK-10, ASK-14). The search stays in the address, so Back returns to it.
 */
export function CandidatesPage() {
  const me = useMe()
  const seesScores = me.capabilities.includes('MANAGE_JOBS')
  const [params, setParams] = useSearchParams()
  const search = Object.fromEntries(KEYS.map((k) => [k, params.get(k) ?? NO_FILTERS[k]])) as unknown as CandidateSearch
  const page = Number(params.get('page') ?? 0) || 0
  const chatId = params.get('chat')
  const sharedId = params.get('answer')
  const [typed, setTyped] = useState(search.q)
  const [jobs, setJobs] = useState<Job[]>([])
  const [list, setList] = useState<CandidateList | null>(null)
  const [error, setError] = useState<string | null>(null)
  const { available: canAsk, ask: askScout, show: showChat } = useScout()
  const [shared, setShared] = useState<SharedAnswer | null>(null)
  const [askError, setAskError] = useState<string | null>(null)
  const box = useRef<HTMLInputElement>(null)

  function change(next: Partial<CandidateSearch> & { page?: number; answer?: string | null }) {
    setParams(
      (now) => {
        const all = new URLSearchParams(now)
        all.delete('page')
        for (const [key, value] of Object.entries(next)) {
          if (!value || value === NO_FILTERS[key as keyof CandidateSearch]) all.delete(key)
          else all.set(key, String(value))
        }
        return all
      },
      { replace: true },
    )
  }

  // Search a moment after typing stops.
  useEffect(() => {
    const q = isQuestion(typed) ? '' : typed.trim()
    if (q === search.q) return
    const timer = setTimeout(() => change({ q }), 250)
    return () => clearTimeout(timer)
  })

  useEffect(() => {
    listJobs()
      .then(setJobs)
      .catch(() => setJobs([]))
  }, [])

  const address = JSON.stringify(search)
  useEffect(() => {
    let current = true
    setError(null)
    findCandidates(JSON.parse(address) as CandidateSearch, page)
      .then((l) => current && setList(l))
      .catch((e: unknown) => current && setError(e instanceof Error ? e.message : 'Could not load the candidates'))
    return () => {
      current = false
    }
  }, [address, page])

  // A link to an answer from before Scout had its own chat.
  useEffect(() => {
    if (chatId) showChat(chatId)
  }, [chatId, showChat])
  // An answer from the link a colleague sent.
  useEffect(() => {
    if (!sharedId) return
    getSharedAnswer(sharedId)
      .then(setShared)
      .catch((e: unknown) => setAskError(e instanceof Error ? e.message : 'Could not open that answer'))
  }, [sharedId])

  function ask() {
    askScout(typed)
    setTyped('')
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    if (isQuestion(typed) && canAsk) ask()
  }

  function closeAnswer() {
    change({ answer: null })
    setAskError(null)
    box.current?.focus()
  }

  const old = params.get('candidate') // links from before the candidate page
  if (old) return <Navigate to={`/candidates/${old}`} replace />

  const filtered = KEYS.some((k) => search[k] !== NO_FILTERS[k])
  const select = (key: keyof CandidateSearch, label: string, options: [string, string][]) => (
    <label>
      {label}
      <select className="select" value={search[key]} onChange={(e) => change({ [key]: e.target.value })}>
        {options.map(([value, text]) => (
          <option key={value} value={value}>
            {text}
          </option>
        ))}
      </select>
    </label>
  )

  return (
    <div className="stack">
      <PageHeader title="Candidates" description="Find anyone and see what is happening with them, or ask a question." />
      <form className="find-box" onSubmit={onSubmit}>
        <input
          ref={box}
          className="input"
          aria-label="Search or ask"
          placeholder="Type a name, email or phone, or ask a question"
          maxLength={2000}
          value={typed}
          onChange={(e) => setTyped(e.target.value)}
        />
        <Button type="button" disabled={!typed.trim() || !canAsk} onClick={ask}>
          {SCOUT} Ask Scout
        </Button>
      </form>
      {!canAsk && isQuestion(typed) && <p className="muted">Scout isn&apos;t switched on yet. You can still search by name, email or phone.</p>}
      {askError && (
        <div role="alert" className="alert alert-error">
          {askError}
        </div>
      )}
      {sharedId && shared?.id === sharedId && <SharedAnswerCard answer={shared} onClose={closeAnswer} />}
      <div className="find-filters" role="group" aria-label="Filters">
        {select('jobId', 'Opening', [
          ['', 'All openings'],
          ...[...jobs]
            .sort((a, b) => Number(a.status === 'CLOSED') - Number(b.status === 'CLOSED'))
            .map((j): [string, string] => [j.id, j.title + (j.status === 'CLOSED' ? ' (closed)' : '')]),
        ])}
        {select('step', 'Step', [['', 'Any step'], ...HIRING_STEPS.map((s): [string, string] => [s.key, s.name])])}
        {select('waitingOn', 'Waiting on', [
          ['', 'Anyone'],
          ['US', 'Us'],
          ['CANDIDATE', 'Candidate'],
        ])}
        {select('status', 'Status', [
          ['ACTIVE', 'In the process'],
          ['ON_HOLD', 'Talent pool'],
          ['REJECTED', 'Rejected'],
          ['ANY', 'Everyone'],
        ])}
        {seesScores &&
          select('minScore', 'Coding score', [
            ['', 'Any'],
            ['70', '70 or more'],
            ['80', '80 or more'],
            ['90', '90 or more'],
          ])}
        {select('quietDays', 'Last contact', [
          ['', 'Any time'],
          ['3', 'Quiet for 3 days or more'],
          ['7', 'Quiet for 7 days or more'],
        ])}
      </div>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <Card>
        {!list && !error && <p className="muted">Loading…</p>}
        {list && (
          <div className="row" style={{ marginBottom: 10 }}>
            <strong>
              {list.total} {list.total === 1 ? 'candidate' : 'candidates'}
            </strong>
            {filtered && (
              <Button
                size="sm"
                variant="ghost"
                onClick={() => {
                  setTyped('')
                  change(NO_FILTERS)
                }}
              >
                Clear filters
              </Button>
            )}
            {list.total > 0 && (
              <span className="row" style={{ marginLeft: 'auto' }}>
                <PdfAndShare view={{ kind: 'LIST', search }} what="this list" />
              </span>
            )}
          </div>
        )}
        {list && list.others > 0 && (
          <p className="muted" style={{ margin: '0 0 10px' }}>
            {list.others} more {list.others === 1 ? 'matches' : 'match'} “{search.q}” outside these filters.{' '}
            <button type="button" className="row-link" onClick={() => change({ ...NO_FILTERS, q: search.q, status: 'ANY' })}>
              Show {list.others === 1 ? 'it' : 'them'}
            </button>
          </p>
        )}
        {list?.rows.length === 0 && list.others === 0 && (
          <p className="muted" style={{ margin: 0 }}>
            No candidates found.
          </p>
        )}
        {list && list.rows.length > 0 && (
          <div className="table-wrap">
            <table className="table find-list">
              <thead>
                <tr>
                  <th>Name</th>
                  <th>What is happening</th>
                  <th>Waiting on</th>
                  {seesScores && <th>Coding score</th>}
                  <th>Last contact</th>
                </tr>
              </thead>
              <tbody>
                {list.rows.map((r) => (
                  <tr key={r.applicationId}>
                    <td>
                      <Link to={`/candidates/${r.applicationId}`}>{r.name}</Link>
                      <div className="muted" style={{ fontSize: 13 }}>
                        {r.jobTitle}
                      </div>
                    </td>
                    <td className="happening">{r.happening}</td>
                    <td>{r.waitingOn}</td>
                    {seesScores && <td className="short">{r.score === null ? '' : r.scoreOf === 100 ? r.score : `${r.score} of ${r.scoreOf}`}</td>}
                    <td className="short">{daysAgo(r.lastContact)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        {list && list.pages > 1 && (
          <nav className="row" aria-label="Pages" style={{ justifyContent: 'space-between', marginTop: 10 }}>
            <span className="muted">
              Page {list.page + 1} of {list.pages}
            </span>
            <span className="row">
              <Button size="sm" variant="secondary" disabled={list.page === 0} onClick={() => change({ page: list.page - 1 })}>
                ‹ Previous
              </Button>
              <Button size="sm" variant="secondary" disabled={list.page >= list.pages - 1} onClick={() => change({ page: list.page + 1 })}>
                Next ›
              </Button>
            </span>
          </nav>
        )}
      </Card>
    </div>
  )
}
