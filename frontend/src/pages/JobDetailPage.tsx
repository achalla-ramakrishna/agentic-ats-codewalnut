import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { HandsOnPanel } from '../components/HandsOnPanel'
import { RequirementsEditor } from '../components/RequirementsEditor'
import { Link, Navigate, useLocation, useNavigate, useNavigationType, useParams, useSearchParams } from 'react-router-dom'
import {
  addCandidate,
  exportContacts,
  getJob,
  listApplications,
  moveStage,
  updateJob,
  type ApplicationRow,
  type Job,
  type Stage,
} from '../api/tracker'
import { askAssistant, getAssistantStatus, type AssistantPlan } from '../api/assistant'
import { analyzeAll, getInsights, type InsightSummary, type InsightsResponse } from '../api/insights'
import { listJobTests, testStatusLabel, type InviteView } from '../api/assessments'
import { getCandidateSteps, type PlaceKey } from '../api/openingDashboard'
import { useMe } from '../auth/AuthContext'
import { AssistantPlanCard } from '../components/AssistantPlanCard'
import { TEMPLATE_FOR_STAGE } from '../components/emailTemplates'
import { NaukriImport } from '../components/NaukriImport'
import { InterviewSlots } from '../components/InterviewSlots'
import { AiInterviewPanel } from '../components/AiInterviewPanel'
import { BatchSizeInput, useBatchSize } from '../components/BatchSize'
import { BulkEmail, type BulkRecipient } from '../components/BulkEmail'
import { BulkWhatsApp, type WhatsAppRecipient } from '../components/BulkWhatsApp'
import { ImportCandidates } from '../components/ImportCandidates'
import { FitBadge, InsightsPanel } from '../components/InsightsPanel'
import { JobDetailsEditor } from '../components/JobDetailsEditor'
import { ResumeUpload } from '../components/ResumeUpload'
import { StageSelect } from '../components/StageSelect'
import { EditOpeningForm } from '../components/EditOpeningForm'
import { Dialog } from '../components/Dialog'
import { SendAiInterview } from '../components/SendAiInterview'
import { RequestInterview } from '../components/RequestInterview'
import { SendTakeHome } from '../components/SendTakeHome'
import { AutopilotPanel } from '../components/AutopilotPanel'
import { OpeningDashboard } from '../components/OpeningDashboard'
import { TakeHomeList } from '../components/TakeHomeList'
import { CodeReviewerBox } from '../components/CodeReviewerBox'
import { Fold } from '../components/Fold'
import { connectGoogleUrl, getGoogleStatus, type GoogleStatus } from '../api/interviews'
import { Button, Card, PageHeader } from '../components/ui'
import { HIRING_STEPS, stepName } from '../components/hiringSteps'
import { useStages } from '../components/useStages'
import '../components/tracker.css'

/**
 * A search made only of digits (and spaces, +, -, brackets) is a phone number: matched on
 * digits, ignoring a +91 prefix. Otherwise every word must appear in the name or email.
 */
export function matchesSearch(row: ApplicationRow, query: string): boolean {
  const q = query.trim().toLowerCase()
  if (!q) return true
  if (/^[\d\s+()-]+$/.test(q)) {
    let digits = q.replace(/\D/g, '')
    if (digits.length === 12 && digits.startsWith('91')) digits = digits.slice(2)
    return digits.length >= 3 && (row.phone ?? '').replace(/\D/g, '').includes(digits)
  }
  return q
    .split(/\s+/)
    .every(
      (word) =>
        row.name.toLowerCase().includes(word) ||
        (row.email ?? '').toLowerCase().includes(word) ||
        (row.portal?.skills ?? []).some((s) => s.toLowerCase().includes(word)) ||
        (row.portal?.currentRole ?? '').toLowerCase().includes(word),
    )
}

/** Optional columns in the candidate table; the choice is remembered in this browser. */
const OPTIONAL_COLUMNS = [
  { key: 'contact', label: 'Email & phone' },
  { key: 'resumes', label: 'Résumés' },
  { key: 'experience', label: 'Experience' },
  { key: 'role', label: 'Current role' },
  { key: 'skills', label: 'Key skills' },
  { key: 'summary', label: 'AI summary' },
  { key: 'notice', label: 'Notice' },
  { key: 'note', label: 'Latest note' },
  { key: 'updated', label: 'Updated' },
  { key: 'stage', label: 'Change stage' },
] as const
type ColumnKey = (typeof OPTIONAL_COLUMNS)[number]['key']
const DEFAULT_COLUMNS: ColumnKey[] = ['contact', 'resumes', 'experience', 'role', 'skills', 'summary', 'notice', 'note']
const COLUMNS_KEY = 'ats.jobColumns.v2'

function loadColumns(): ColumnKey[] {
  try {
    const saved = JSON.parse(window.localStorage.getItem(COLUMNS_KEY) ?? 'null') as unknown
    if (Array.isArray(saved)) return saved.filter((k): k is ColumnKey => OPTIONAL_COLUMNS.some((c) => c.key === k))
  } catch {
    // private window or blocked storage: use the defaults
  }
  return DEFAULT_COLUMNS
}

function years(months: number) {
  if (months <= 0) return 'Fresher'
  const y = Math.floor(months / 12)
  const m = months % 12
  return y === 0 ? `${m} mo` : m === 0 ? `${y} yr${y === 1 ? '' : 's'}` : `${y} yr${y === 1 ? '' : 's'} ${m} mo`
}

/** Résumé reading first (AI), else what the job portal said. */
function details(row: ApplicationRow, insight: InsightSummary | undefined) {
  const read = insight?.status === 'DONE' ? insight : undefined
  const p = row.portal
  return {
    experience: read ? years(read.experienceMonths) : p?.experienceYears != null ? years(Math.round(p.experienceYears * 12)) : null,
    role: p?.currentRole ?? null,
    skills: read && read.skills.length ? read.skills : (p?.skills ?? []),
    summary: read?.headline ?? p?.summary ?? p?.headline ?? null,
    summarySource: read?.headline ? 'From the AI reading of the résumé' : p?.summary ? `AI, from the ${p.source} profile` : p ? `The candidate’s ${p.source} headline` : '',
    notice: p?.noticePeriod ?? null,
  }
}

export type Category = 'strong' | 'good' | 'projects' | 'experience' | 'fresher'

export const CATEGORIES: { key: Category; label: string; test: (i: InsightSummary) => boolean }[] = [
  { key: 'strong', label: 'Strong match (75%+)', test: (i) => (i.fitPercent ?? -1) >= 75 },
  { key: 'good', label: 'Good match (50–74%)', test: (i) => (i.fitPercent ?? -1) >= 50 && (i.fitPercent ?? 0) < 75 },
  { key: 'projects', label: 'Has projects', test: (i) => i.projects > 0 },
  { key: 'experience', label: 'Has work / internship experience', test: (i) => i.experienceMonths > 0 },
  { key: 'fresher', label: 'No work experience yet', test: (i) => i.status === 'DONE' && i.experienceMonths === 0 },
]

/** Résumé-based filters: every chosen category, the skill and the graduation year must match. */
export function matchesInsight(
  insight: InsightSummary | undefined,
  categories: Category[],
  skill: string,
  year: string,
): boolean {
  if (!categories.length && !skill && !year) return true
  if (!insight || insight.status !== 'DONE') return false
  if (!categories.every((c) => CATEGORIES.find((x) => x.key === c)!.test(insight))) return false
  if (skill && !insight.skills.some((s) => s.toLowerCase() === skill.toLowerCase())) return false
  if (year && String(insight.graduationYear ?? '') !== year) return false
  return true
}

type Sort = 'name' | 'match' | 'recent'

/** Links from when each of these had its own tab (PIPE-57): the tab they are on now, and the section to open. */
type OpeningTab = 'candidates' | 'progress' | 'settings'
const OLD_TABS: Record<string, [OpeningTab, string] | undefined> = {
  dashboard: ['progress', ''],
  interview: ['progress', 'ai-interviews'],
  'hands-on': ['progress', 'hands-on'],
  autopilot: ['settings', 'autopilot'],
  slots: ['settings', 'slots'],
  details: ['settings', 'details'],
}

/** What the candidate list was showing, kept for this browser tab. */
interface LeftList {
  /** A hiring step, or the stage of someone who joined or is out. */
  filter: string | null
  query: string
  sortChoice: Sort | null
  page: number
  categories: Category[]
  skill: string
  year: string
  passedOnly: boolean
  resumeOnly: boolean
  hideEmailed: boolean
}

const listKey = (jobId: string) => `ats.job.${jobId}.list`

function leftList(jobId: string): Partial<LeftList> {
  try {
    return (JSON.parse(window.sessionStorage.getItem(listKey(jobId)) ?? 'null') as LeftList | null) ?? {}
  } catch {
    return {}
  }
}

function AddCandidateForm({ jobId, onAdded, onCancel }: { jobId: string; onAdded: () => void; onCancel: () => void }) {
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [phone, setPhone] = useState('')
  const [stage, setStage] = useState<Stage>('SOURCED')
  const [error, setError] = useState<string | null>(null)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    try {
      await addCandidate(jobId, { name, email: email || undefined, phone: phone || undefined, stage })
      onAdded()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not add the candidate')
    }
  }

  return (
    <Card>
      <form className="stack" onSubmit={onSubmit} aria-label="Add candidate">
        <h2>Add a candidate</h2>
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
        <div className="row" style={{ alignItems: 'flex-end' }}>
          <label className="field">
            Name
            <input className="input" required value={name} onChange={(e) => setName(e.target.value)} />
          </label>
          <label className="field">
            Email
            <input className="input" type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
          </label>
          <label className="field">
            Phone
            <input className="input" value={phone} onChange={(e) => setPhone(e.target.value)} />
          </label>
          <label className="field">
            Stage
            <StageSelect label="Stage" value={stage} onChange={setStage} />
          </label>
        </div>
        <div className="row">
          <Button type="submit" disabled={!name.trim()}>
            Add
          </Button>
          <Button variant="ghost" onClick={onCancel}>
            Cancel
          </Button>
        </div>
      </form>
    </Card>
  )
}

export function JobDetailPage() {
  const { id = '' } = useParams()
  const me = useMe()
  const canEdit = me.capabilities.includes('MANAGE_JOBS')
  const stages = useStages()
  const [job, setJob] = useState<Job | null>(null)
  const [rows, setRows] = useState<ApplicationRow[] | null>(null)
  const navigate = useNavigate()
  const location = useLocation()
  const came = useNavigationType()
  // Coming back from a candidate (Back, or the link on their page): the list as it was left.
  const [left] = useState(() => (came === 'POP' || (location.state as { restoreList?: boolean } | null)?.restoreList ? leftList(id) : {}))
  const [filter, setFilter] = useState<string | null>(left.filter ?? null)
  /** INT-56: the step each candidate still in the process is at; null until known. */
  const [steps, setSteps] = useState<Record<string, PlaceKey> | null>(null)
  const [query, setQuery] = useState(left.query ?? '')
  const searchRef = useRef<HTMLInputElement>(null)
  const [assistantOn, setAssistantOn] = useState(false)
  const [plan, setPlan] = useState<AssistantPlan | null>(null)
  const [asking, setAsking] = useState(false)
  const [askError, setAskError] = useState<string | null>(null)
  // Add/import forms open at the top of the Candidates tab.
  const [panel, setPanel] = useState<'none' | 'add' | 'import' | 'naukri' | 'resumes'>('none')
  const [searchParams, setSearchParams] = useSearchParams()
  const asked = searchParams.get('tab') ?? ''
  const tab: OpeningTab = OLD_TABS[asked]?.[0] ?? (asked === 'progress' || asked === 'settings' ? asked : 'candidates')
  const openSection = OLD_TABS[asked]?.[1] ?? searchParams.get('open') ?? ''
  const showTab = (t: OpeningTab, section?: string) =>
    setSearchParams(
      (p) => {
        const next = new URLSearchParams(p)
        if (t === 'candidates') next.delete('tab')
        else next.set('tab', t)
        if (section) next.set('open', section)
        else next.delete('open')
        return next
      },
      { replace: true },
    )
  const [editingOpening, setEditingOpening] = useState(false)
  const [sendingInterview, setSendingInterview] = useState(false)
  const [google, setGoogle] = useState<GoogleStatus | null>(null)
  const [columns, setColumns] = useState<ColumnKey[]>(loadColumns)
  const [picked, setPicked] = useState<Set<string>>(new Set())
  /** Something went out from the window that is open. */
  const wentOut = useRef(false)
  /** PIPE-77: once it closes nobody is ticked any more, so the next message goes only to whoever is ticked for it. */
  const doneSending = () => {
    if (wentOut.current) setPicked(new Set())
    wentOut.current = false
  }
  const [hideEmailed, setHideEmailed] = useState(left.hideEmailed ?? false)
  const [emailing, setEmailing] = useState<BulkRecipient[] | null>(null)
  const [requesting, setRequesting] = useState(false)
  const [sendingCode, setSendingCode] = useState(false)
  const [requestNotice, setRequestNotice] = useState<{ text: string; to: string; label: string } | null>(null)
  const [batch, setBatch] = useBatchSize()
  const toggleColumn = (k: ColumnKey) =>
    setColumns((c) => {
      const next = c.includes(k) ? c.filter((x) => x !== k) : [...c, k]
      try {
        window.localStorage.setItem(COLUMNS_KEY, JSON.stringify(next))
      } catch {
        // not remembered; still applies now
      }
      return next
    })
  const [insights, setInsights] = useState<InsightsResponse | null>(null)
  // Until someone picks a sort, an opening with match scores is ranked best match first.
  const [sortChoice, setSort] = useState<Sort | null>(left.sortChoice ?? null)
  const [page, setPage] = useState(left.page ?? 0)
  const [categories, setCategories] = useState<Category[]>(left.categories ?? [])
  const [skill, setSkill] = useState(left.skill ?? '')
  const [year, setYear] = useState(left.year ?? '')
  const [tests, setTests] = useState<InviteView[]>([])
  const [passedOnly, setPassedOnly] = useState(left.passedOnly ?? false)
  const [resumeOnly, setResumeOnly] = useState(left.resumeOnly ?? false)
  // Folded away, unless the list was left with one of these on.
  const [moreAtFirst] = useState(() => !!(left.categories?.length || left.skill || left.year || left.passedOnly || left.resumeOnly || left.hideEmailed))
  const [whatsApping, setWhatsApping] = useState<WhatsAppRecipient[] | null>(null)
  const [emailPrompt, setEmailPrompt] = useState<{ row: ApplicationRow; stageLabel: string; template: string } | null>(null)
  const canMessage = me.capabilities.includes('MESSAGE_CANDIDATES')
  useEffect(() => {
    if (!canMessage) return
    getGoogleStatus()
      .then(setGoogle)
      .catch(() => setGoogle(null))
  }, [canMessage])
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    getJob(id).then(setJob).catch((e: unknown) => setError(e instanceof Error ? e.message : 'Not found'))
    listApplications(id).then(setRows).catch(() => setRows([]))
    getCandidateSteps(id).then(setSteps).catch(() => undefined)
    getInsights(id).then(setInsights).catch(() => setInsights(null))
    listJobTests(id).then(setTests).catch(() => setTests([]))
  }, [id])
  useEffect(load, [load])
  const openCandidate = (row: ApplicationRow, tab?: 'tests' | 'candidate', template?: string) =>
    navigate(`/candidates/${row.id}${tab ? `?tab=${tab}` : ''}${template ? `&template=${template}` : ''}`)

  // Back from connecting Gmail: bring back the selection and the dialog that was open.
  const resumeKey = `ats.job.${id}.beforeGoogle`
  useEffect(() => {
    if (!rows) return
    let saved: { picked: string[]; action: 'email' | 'interview' | null } | null = null
    try {
      saved = JSON.parse(window.sessionStorage.getItem(resumeKey) ?? 'null')
      window.sessionStorage.removeItem(resumeKey)
    } catch {
      saved = null
    }
    if (!saved) return
    const keep = new Set(saved.picked.filter((x) => rows.some((r) => r.id === x)))
    setPicked(keep)
    const chosen = rows.filter((r) => keep.has(r.id))
    if (saved.action === 'email') setEmailing(chosen.map((r) => ({ applicationId: r.id, name: r.name, hasEmail: !!r.email })))
    if (saved.action === 'interview') setSendingInterview(true)
  }, [rows, resumeKey])

  // While résumés are being read, refresh the scores every few seconds.
  const reading = insights?.pending ?? 0
  useEffect(() => {
    if (!reading) return
    const timer = window.setInterval(() => {
      getInsights(id).then(setInsights).catch(() => undefined)
    }, 4000)
    return () => window.clearInterval(timer)
  }, [id, reading])

  async function onStage(row: ApplicationRow, stage: Stage) {
    const option = stages.find((s) => s.key === stage)
    let note: string | undefined
    if (stage === 'REJECTED' || stage === 'WITHDRAWN') {
      const reason = window.prompt(`Why is ${row.name} ${option?.label.toLowerCase()}?`)
      if (!reason || !reason.trim()) return
      note = reason.trim()
    }
    setError(null)
    try {
      await moveStage(row.id, stage, note)
      load()
      const template = TEMPLATE_FOR_STAGE[stage]
      setEmailPrompt(template && canMessage ? { row, stageLabel: option?.label ?? stage, template } : null)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not change the stage')
    }
  }

  useEffect(() => {
    if (!canEdit) return
    getAssistantStatus()
      .then((s) => setAssistantOn(s.available))
      .catch(() => setAssistantOn(false))
  }, [canEdit])

  async function onAsk() {
    const instruction = query.trim()
    if (!instruction) return
    setAsking(true)
    setAskError(null)
    try {
      setPlan(await askAssistant(id, instruction))
      setQuery('')
    } catch (e) {
      setAskError(e instanceof Error ? e.message : 'The assistant could not help with that')
    } finally {
      setAsking(false)
    }
  }

  // Press "/" anywhere on the page to jump to the search box.
  useEffect(() => {
    function onKey(e: KeyboardEvent) {
      const target = e.target as HTMLElement | null
      const typing = target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.tagName === 'SELECT' || target.isContentEditable)
      if (e.key === '/' && !typing) {
        e.preventDefault()
        searchRef.current?.focus()
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [])

  useEffect(() => {
    try {
      const now: LeftList = { filter, query, sortChoice, page, categories, skill, year, passedOnly, resumeOnly, hideEmailed }
      window.sessionStorage.setItem(listKey(id), JSON.stringify(now))
    } catch {
      // not remembered
    }
  }, [id, filter, query, sortChoice, page, categories, skill, year, passedOnly, resumeOnly, hideEmailed])

  // Back to the first page whenever what's listed changes (not when the page opens).
  const listed = JSON.stringify([filter, query, categories, skill, year, passedOnly, resumeOnly, sortChoice, batch, hideEmailed])
  const lastListed = useRef(listed)
  useEffect(() => {
    if (lastListed.current !== listed) setPage(0)
    lastListed.current = listed
  }, [listed])

  /** Connect Gmail and come back to the same selection (and dialog), instead of losing it. */
  function connectGoogle(action: 'email' | 'interview' | null) {
    try {
      window.sessionStorage.setItem(resumeKey, JSON.stringify({ picked: [...picked], action }))
    } catch {
      // the selection just won't come back
    }
    window.location.assign(connectGoogleUrl(`/jobs/${id}`))
  }

  const wanted = searchParams.get('candidate') // links from before the candidate page
  if (wanted) return <Navigate to={`/candidates/${wanted}${searchParams.get('tab') ? `?tab=${searchParams.get('tab')}` : ''}`} replace />
  if (error && !job) return <p role="alert" className="alert alert-error">{error}</p>
  if (!job) return <p className="muted">Loading…</p>

  const byApplication = new Map((insights?.insights ?? []).map((i) => [i.applicationId, i]))
  const aiMatch = !!insights && (insights.available || insights.insights.length > 0)
  const showMatch = aiMatch || (rows ?? []).some((r) => r.portal?.matchPercent != null)
  const sort = sortChoice ?? (showMatch ? 'match' : 'name')
  const show = (k: ColumnKey) => columns.includes(k)
  const placeOf = (r: ApplicationRow): string => steps?.[r.id] ?? r.stage
  const placeName = (key: string) => stepName(key) ?? stages.find((s) => s.key === key)?.label ?? key
  const at = (rows ?? []).reduce((m, r) => m.set(placeOf(r), (m.get(placeOf(r)) ?? 0) + 1), new Map<string, number>())
  const matchOf = (r: ApplicationRow) => byApplication.get(r.id)?.fitPercent ?? r.portal?.matchPercent ?? -1
  const togglePick = (id: string, on: boolean) =>
    setPicked((p) => {
      const next = new Set(p)
      if (on) next.add(id)
      else next.delete(id)
      return next
    })
  // Newest first from the server: keep each candidate's latest test.
  const latestTest = new Map<string, InviteView>()
  for (const t of tests) if (t.status !== 'CANCELLED' && !latestTest.has(t.applicationId)) latestTest.set(t.applicationId, t)
  const passed = new Set(tests.filter((t) => t.passed).map((t) => t.applicationId))
  const visible = (rows ?? [])
    .filter(
      (r) =>
        (!filter || placeOf(r) === filter) &&
        matchesSearch(r, query) &&
        matchesInsight(byApplication.get(r.id), categories, skill, year) &&
        (!passedOnly || passed.has(r.id)) &&
        (!resumeOnly || r.documents.includes('ORIGINAL_RESUME')) &&
        (!hideEmailed || !r.lastEmailedAt),
    )
    .sort((a, b) => {
      if (sort === 'match') {
        const fa = byApplication.get(a.id)?.fitPercent ?? a.portal?.matchPercent ?? -1
        const fb = byApplication.get(b.id)?.fitPercent ?? b.portal?.matchPercent ?? -1
        return fb - fa || a.name.localeCompare(b.name)
      }
      if (sort === 'recent') return b.updatedAt.localeCompare(a.updatedAt)
      return 0
    })
  const filtering = query.trim() !== '' || filter !== null || categories.length > 0 || skill !== '' || year !== '' || passedOnly || resumeOnly
  const read = (insights?.insights ?? []).filter((i) => i.status === 'DONE')
  /** Filters that are on inside the fold, so nobody wonders where the others went. */
  const extra = categories.length + (skill ? 1 : 0) + (year ? 1 : 0) + (passedOnly ? 1 : 0) + (resumeOnly ? 1 : 0) + (hideEmailed ? 1 : 0)
  const withResume = (rows ?? []).filter((r) => r.documents.includes('ORIGINAL_RESUME')).length
  const skillOptions = Array.from(
    read.flatMap((i) => i.skills).reduce((m, s) => m.set(s.toLowerCase(), m.get(s.toLowerCase()) ?? s), new Map<string, string>()).values(),
  ).sort((a, b) => a.localeCompare(b))
  const yearOptions = Array.from(new Set(read.map((i) => i.graduationYear).filter((y): y is number => y != null))).sort()
  // Pages of one batch (default 30): select a page, email it, move on.
  const pageCount = Math.max(1, Math.ceil(visible.length / batch))
  const current = Math.min(page, pageCount - 1)
  const pageRows = visible.slice(current * batch, (current + 1) * batch)
  const canEmail = (r: ApplicationRow) => !!r.email && r.stage !== 'REJECTED'
  const pageEmailable = pageRows.filter(canEmail)
  const pageAllPicked = pageEmailable.length > 0 && pageEmailable.every((r) => picked.has(r.id))
  const pickPage = (on: boolean) =>
    setPicked((p) => {
      const next = new Set(p)
      pageEmailable.forEach((r) => (on ? next.add(r.id) : next.delete(r.id)))
      return next
    })
  /** Ticked, but on another page or hidden by the search or a filter. */
  const unseen = [...picked].filter((x) => !pageRows.some((r) => r.id === x)).length
  // Best match first, so if Gmail stops part-way the strongest people already have their email.
  const pickedRows = (rows ?? []).filter((r) => picked.has(r.id)).sort((a, b) => matchOf(b) - matchOf(a))
  // Export: the ticked people, else the ones matching the filters, else everyone.
  const exportRows = picked.size > 0 ? (rows ?? []).filter((r) => picked.has(r.id)) : filtering ? visible : (rows ?? [])
  const openById = (applicationId: string) => {
    const row = rows?.find((r) => r.id === applicationId)
    if (row) openCandidate(row)
  }
  const clearAll = () => {
    setQuery('')
    setFilter(null)
    setCategories([])
    setSkill('')
    setYear('')
    setPassedOnly(false)
  }


  return (
    <div className="stack">
      <div>
        <Link to="/jobs" className="muted">
          ← Openings
        </Link>
      </div>
      <PageHeader
        title={job.title}
        description={`${job.client ? `${job.client.name} · ` : ''}${job.hiringTypeLabel}${job.openings ? ` · ${job.openings} needed` : ''}`}
        actions={
          <>
            {me.navigation.some((n) => n.key === 'workflow') && (
              <Link className="btn btn-secondary" to={`/workflow?job=${job.id}`}>
                Emails and follow-ups
              </Link>
            )}
            {me.navigation.some((n) => n.key === 'interviews') && (
              <Link className="btn btn-secondary" to={`/interview-kits/${job.id}`}>
                Interview kit
              </Link>
            )}
            {canMessage && (rows?.length ?? 0) > 0 && (
              <details className="add-menu">
                <summary className="btn btn-secondary">⬇ Export contacts ▾</summary>
                <div className="add-menu-items" role="menu" aria-label="Export contacts">
                  <span className="muted" style={{ padding: '4px 10px', fontSize: 12 }}>
                    {exportRows.length} {exportRows.length === 1 ? 'person' : 'people'}
                    {picked.size > 0 ? ' (ticked)' : filtering ? ' (matching your filters)' : ' (everyone)'}
                  </span>
                  {(
                    [
                      { format: 'VCF' as const, label: '📱 For iPhone / Android contacts (.vcf)' },
                      { format: 'CSV' as const, label: '📄 Spreadsheet (.csv)' },
                    ]
                  ).map((x) => (
                    <button
                      type="button"
                      role="menuitem"
                      key={x.format}
                      onClick={(e) => {
                        e.currentTarget.closest('details')?.removeAttribute('open')
                        exportContacts(job.id, x.format, exportRows.map((r) => r.id)).catch((err: Error) => setError(err.message))
                      }}
                    >
                      {x.label}
                    </button>
                  ))}
                </div>
              </details>
            )}
            {canEdit && (
              <>
                <details className="add-menu">
                  <summary className="btn btn-primary">+ Add candidates ▾</summary>
                  <div className="add-menu-items" role="menu" aria-label="Add candidates">
                    {[
                      { key: 'add' as const, label: 'Add one candidate' },
                      { key: 'import' as const, label: 'Import from spreadsheet' },
                      { key: 'naukri' as const, label: 'Import from Naukri' },
                      ...(insights?.available ? [{ key: 'resumes' as const, label: 'Upload résumés' }] : []),
                    ].map((a) => (
                      <button
                        type="button"
                        role="menuitem"
                        key={a.key}
                        onClick={(e) => {
                          e.currentTarget.closest('details')?.removeAttribute('open')
                          setPanel(a.key)
                          showTab('candidates')
                        }}
                      >
                        {a.label}
                      </button>
                    ))}
                  </div>
                </details>
                <select
                  className="select"
                  aria-label="Opening status"
                  value={job.status}
                  onChange={async (e) => {
                    await updateJob(job.id, { status: e.target.value as Job['status'] })
                    load()
                  }}
                >
                  <option value="OPEN">Open</option>
                  <option value="ON_HOLD">On hold</option>
                  <option value="CLOSED">Closed</option>
                </select>
              </>
            )}
          </>
        }
      />
      <div className="page-tabs" role="tablist" aria-label="Opening sections">
        {(
          [
            ['candidates', `Candidates (${job.total})`],
            ['progress', 'Progress'],
            ['settings', canEdit ? 'Settings' : 'Job description'],
          ] as const
        ).map(([key, label]) => (
          <button key={key} type="button" role="tab" aria-selected={tab === key} onClick={() => showTab(key)}>
            {label}
          </button>
        ))}
      </div>
      {message && <div className="alert alert-info">{message}</div>}
      {emailPrompt && (
        <div className="alert alert-info row" style={{ justifyContent: 'space-between' }}>
          <span>
            {emailPrompt.row.name} moved to <strong>{emailPrompt.stageLabel}</strong>. Let them know?
          </span>
          <span className="row" style={{ gap: 8 }}>
            <Button
              size="sm"
              onClick={() => {
                openCandidate(emailPrompt.row, 'candidate', emailPrompt.template)
              }}
            >
              Email {emailPrompt.row.name.split(' ')[0]}
            </Button>
            <Button size="sm" variant="ghost" onClick={() => setEmailPrompt(null)}>
              Not now
            </Button>
          </span>
        </div>
      )}
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {tab === 'progress' && (
        <>
          <OpeningDashboard jobId={job.id} />
          <Fold title="AI interview results" open={openSection === 'ai-interviews'}>
            <AiInterviewPanel
              part="results"
              jobId={job.id}
              canEdit={canEdit}
              canReview={me.capabilities.includes('REVIEW_AI_INTERVIEWS')}
              jobTitle={job.title}
              onOpen={(applicationId) => {
                const row = rows?.find((r) => r.id === applicationId)
                if (row) openCandidate(row, 'tests')
              }}
              onChanged={load}
            />
          </Fold>
          <Fold title="Coding assignments" open={openSection === 'coding'}>
            <TakeHomeList jobId={job.id} />
          </Fold>
          <Fold title="Hands-on coding on a call" open={openSection === 'hands-on'}>
            <HandsOnPanel jobId={job.id} />
          </Fold>
        </>
      )}
      {tab === 'settings' && !canEdit && (
        <Card>{job.description ? <p style={{ whiteSpace: 'pre-wrap', margin: 0 }}>{job.description}</p> : <p className="muted">No description yet.</p>}</Card>
      )}
      {tab === 'settings' && canEdit && (
        // The section a link asks for opens even when the tab is already showing.
        <div className="stack" key={openSection}>
          <Fold title="Job details and share link" open={openSection === '' || openSection === 'details'}>
            {editingOpening ? (
              <EditOpeningForm
                job={job}
                onCancel={() => setEditingOpening(false)}
                onSaved={(saved) => {
                  setJob(saved)
                  setEditingOpening(false)
                  setMessage('Opening saved.')
                  load()
                }}
              />
            ) : (
              <div>
                <Button variant="secondary" onClick={() => setEditingOpening(true)}>
                  Edit title, client and openings
                </Button>
              </div>
            )}
            <JobDetailsEditor key={`${job.title}|${job.client?.id ?? ''}`} job={job} onSaved={load} />
          </Fold>
          <Fold title="Must-haves and nice-to-haves" hint="What the reviewer and the interviewer rate" open={openSection === 'must-haves'}>
            <RequirementsEditor jobId={job.id} description={job.description ?? null} />
          </Fold>
          <Fold title="Code reviewer" hint="Who checks the coding assignments" open={openSection === 'code-reviewer'}>
            <CodeReviewerBox job={job} onSaved={setJob} />
          </Fold>
          <Fold title="AI interview and AI Coffee Chat" hint="Make the questions" open={openSection === 'ai-interview'}>
            <AiInterviewPanel part="setup" jobId={job.id} canEdit jobTitle={job.title} onOpen={openById} onChanged={load} />
          </Fold>
          <Fold title="Scout" hint="Runs the hiring process for you" open={openSection === 'autopilot'}>
            <AutopilotPanel jobId={job.id} />
          </Fold>
          <Fold title="Interview slots" hint="Times candidates can book" open={openSection === 'slots'}>
            <InterviewSlots jobId={job.id} me={me.email} onChanged={load} />
          </Fold>
        </div>
      )}
      {tab === 'candidates' && (
        <>
      {canMessage && google && google.available && !google.mailConnected && (
        <div className="alert alert-info gmail-banner" role="status">
          <span>Emails to candidates go from your own Gmail. Connect it once per sign-in, before selecting people.</span>
          <Button size="sm" onClick={() => connectGoogle(null)}>
            Connect Gmail
          </Button>
        </div>
      )}
      {panel === 'add' && (
        <AddCandidateForm
          jobId={job.id}
          onCancel={() => setPanel('none')}
          onAdded={() => {
            setPanel('none')
            load()
          }}
        />
      )}
      {panel === 'resumes' && (
        <ResumeUpload jobId={job.id} onProgress={load} onClose={() => setPanel('none')} />
      )}
      {insights && aiMatch && (rows?.length ?? 0) > 0 && (
        // Folded away, so the list is the first thing you see (INT-56).
        <details className="insights-fold">
          <summary>✨ AI suggestions</summary>
          <InsightsPanel jobId={job.id} data={insights} canEdit={canEdit} onOpen={openById} onChanged={load} />
        </details>
      )}
      {panel === 'naukri' && (
        <NaukriImport jobId={job.id} jobTitle={job.title} senderName={me.name} onAdded={load} onClose={() => setPanel('none')} />
      )}
      {panel === 'import' && (
        <ImportCandidates
          jobId={job.id}
          onCancel={() => setPanel('none')}
          onDone={(added) => {
            setPanel('none')
            setMessage(`Imported ${added} candidate${added === 1 ? '' : 's'}.`)
            load()
          }}
        />
      )}
      <div className="row" style={{ gap: 12, flexWrap: 'wrap' }}>
        <input
          ref={searchRef}
          className="input"
          type="search"
          aria-label="Search candidates in this opening"
          placeholder={
            assistantOn
              ? 'Search, or ask the AI: “who has worked on Spring Boot projects?” · “sagar, amogh are shortlisted”  ( / )'
              : 'Search by name, email or phone  ( / )'
          }
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Escape') setQuery('')
            if (e.key === 'Enter' && (e.ctrlKey || e.metaKey) && assistantOn) {
              e.preventDefault()
              void onAsk()
            } else if (e.key === 'Enter' && visible.length === 1) openCandidate(visible[0])
          }}
          style={{ flex: '1 1 320px', maxWidth: 520 }}
        />
        {assistantOn && (
          <Button variant="secondary" disabled={asking || !query.trim()} onClick={() => void onAsk()} title="Ctrl+Enter">
            {asking ? 'Thinking…' : '🧭 Ask Scout'}
          </Button>
        )}
        {rows && filtering && (
          <span className="muted" role="status" style={{ fontSize: 14 }}>
            Showing {visible.length} of {rows.length}
            {visible.length === 1 && query.trim() ? ' · press Enter to open' : ''}
          </span>
        )}
      </div>
      {askError && (
        <div role="alert" className="alert alert-error">
          {askError}
        </div>
      )}
      {plan && (
        <AssistantPlanCard
          key={plan.instruction}
          plan={plan}
          onApplied={load}
          onClose={() => setPlan(null)}
          onOpen={openById}
        />
      )}
      {/* The same steps, names and counts as on Hiring steps (INT-56); whoever joined or is out comes after them. */}
      <div className="stage-chips" role="group" aria-label="Filter by step">
        <button type="button" className="stage-chip" aria-pressed={filter === null} onClick={() => setFilter(null)}>
          All <strong>{job.total}</strong>
        </button>
        {steps &&
          HIRING_STEPS.map((s) => (
            <button type="button" key={s.key} className="stage-chip" aria-pressed={filter === s.key} onClick={() => setFilter(filter === s.key ? null : s.key)}>
              {s.name} <strong>{at.get(s.key) ?? 0}</strong>
            </button>
          ))}
        {steps &&
          stages
            .filter((s) => at.has(s.key))
            .map((s) => (
              <button
                type="button"
                key={s.key}
                className="stage-chip exit"
                aria-pressed={filter === s.key}
                onClick={() => setFilter(filter === s.key ? null : s.key)}
              >
                {s.label} <strong>{at.get(s.key)}</strong>
              </button>
            ))}
      </div>
      {insights?.available && read.length > 0 && (() => {
        const stale = read.filter((i) => i.stale).length
        const scored = read.filter((i) => i.total > 0)
        const best = scored.reduce((m, i) => Math.max(m, i.fitPercent ?? 0), 0)
        const pendingReads = insights.pending > 0
        if (insights.hasDescription && stale === 0 && !(scored.length > 0 && best < 50)) return null
        return (
          <div className="alert alert-info row" role="note" aria-label="Match scores" style={{ gap: 10, flexWrap: 'wrap', alignItems: 'center' }}>
            {!insights.hasDescription ? (
              <span>
                <strong>No job description yet</strong>, so résumés are scored against the usual requirements for “{job.title}”. Add the
                description and everyone is scored again against it automatically.
              </span>
            ) : stale > 0 ? (
              <span>
                <strong>{stale}</strong> résumé{stale === 1 ? ' was' : 's were'} scored before the description changed{pendingReads ? ' — scoring again now…' : '.'}
              </span>
            ) : scored.length > 0 && best < 50 ? (
              <span>Best match so far is {best}% — nobody meets half the description’s must-haves yet. Sort by best match to see the closest.</span>
            ) : null}
            {canEdit && !insights.hasDescription && (
              <Button size="sm" variant="secondary" onClick={() => showTab('settings', 'details')}>
                Add the job description
              </Button>
            )}
            {canEdit && insights.hasDescription && stale > 0 && !pendingReads && (
              <Button size="sm" variant="secondary" onClick={() => void analyzeAll(job.id).then(() => getInsights(job.id).then(setInsights))}>
                Score them now
              </Button>
            )}
          </div>
        )
      })()}
      {(rows?.length ?? 0) > 0 && (
        <div className="row" style={{ gap: 12, flexWrap: 'wrap', alignItems: 'flex-start', justifyContent: 'space-between' }}>
          <details className="more-filters" open={moreAtFirst}>
            <summary>
              More filters and columns{extra > 0 ? ` (${extra} on)` : ''}
            </summary>
            <div className="stack" style={{ gap: 12, marginTop: 10 }}>
              {(read.length > 0 || passed.size > 0 || withResume > 0) && (
                <div className="row" role="group" aria-label="Filter by résumé" style={{ gap: 8, flexWrap: 'wrap' }}>
                  {withResume > 0 && (
                    <button type="button" className="stage-chip" aria-pressed={resumeOnly} onClick={() => setResumeOnly(!resumeOnly)}>
                      Résumé uploaded <strong>{withResume}</strong>
                    </button>
                  )}
                  {passed.size > 0 && (
                    <button type="button" className="stage-chip" aria-pressed={passedOnly} onClick={() => setPassedOnly(!passedOnly)}>
                      Passed a test <strong>{passed.size}</strong>
                    </button>
                  )}
                  {CATEGORIES.map((c) => {
                    const n = read.filter(c.test).length
                    const on = categories.includes(c.key)
                    return (
                      <button
                        type="button"
                        key={c.key}
                        className="stage-chip"
                        aria-pressed={on}
                        onClick={() => setCategories(on ? categories.filter((x) => x !== c.key) : [...categories, c.key])}
                      >
                        {c.label} <strong>{n}</strong>
                      </button>
                    )
                  })}
                  {skillOptions.length > 0 && (
                    <select className="select" aria-label="Filter by skill" value={skill} onChange={(e) => setSkill(e.target.value)}>
                      <option value="">Any skill</option>
                      {skillOptions.map((s) => (
                        <option key={s} value={s}>
                          {s}
                        </option>
                      ))}
                    </select>
                  )}
                  {yearOptions.length > 0 && (
                    <select className="select" aria-label="Filter by graduation year" value={year} onChange={(e) => setYear(e.target.value)}>
                      <option value="">Any graduation year</option>
                      {yearOptions.map((y) => (
                        <option key={y} value={String(y)}>
                          {y}
                        </option>
                      ))}
                    </select>
                  )}
                </div>
              )}
              {canEdit && (
                <label className="row" style={{ gap: 4, fontSize: 13 }}>
                  <input type="checkbox" checked={hideEmailed} onChange={(e) => setHideEmailed(e.target.checked)} /> Hide people already emailed
                </label>
              )}
              <div className="row" role="group" aria-label="Columns to show" style={{ gap: 12, flexWrap: 'wrap' }}>
                <span className="muted">Columns</span>
                {OPTIONAL_COLUMNS.filter((c) => canEdit || c.key !== 'stage').map((c) => (
                  <label key={c.key} className="row" style={{ gap: 4, fontSize: 13 }}>
                    <input type="checkbox" checked={show(c.key)} onChange={() => toggleColumn(c.key)} /> {c.label}
                  </label>
                ))}
              </div>
            </div>
          </details>
          <select className="select" aria-label="Sort candidates" value={sort} onChange={(e) => setSort(e.target.value as typeof sort)}>
            <option value="name">Sort: name</option>
            <option value="match">Sort: best match (AI)</option>
            <option value="recent">Sort: recently updated</option>
          </select>
        </div>
      )}
      <Card>
        {!rows && <p className="muted">Loading…</p>}
        {rows && rows.length === 0 && (
          <p className="muted" style={{ margin: 0 }}>
            No candidates yet. Use <strong>Import from spreadsheet</strong> to paste your list.
          </p>
        )}
        {rows && rows.length > 0 && visible.length === 0 && (
          <div className="row" style={{ gap: 12 }}>
            <span className="muted">
              No candidates match{query.trim() ? ` “${query.trim()}”` : ''}
              {filter ? ` in ${placeName(filter)}` : ''}.
            </span>
            <Button size="sm" variant="ghost" onClick={clearAll}>
              Clear search
            </Button>
          </div>
        )}
        {canEdit && visible.length > 0 && (
          <div className="row" role="group" aria-label="Email candidates" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'center', marginBottom: 8 }}>
            <BatchSizeInput label="Per page" value={batch} onChange={setBatch} />
            <Button size="sm" variant="secondary" disabled={pageEmailable.length === 0 || pageAllPicked} onClick={() => pickPage(true)}>
              Select this page ({pageEmailable.length})
            </Button>
            {picked.size === 0 && (
              <Button size="sm" variant="ghost" onClick={() => setSendingInterview(true)}>
                🎥 Send AI interview by email address
              </Button>
            )}
          </div>
        )}
        {visible.length > 0 && (
          <div className="table-wrap">
            <table className="table cand-table">
              <thead>
                <tr>
                  {canEdit && (
                    <th>
                      <input
                        type="checkbox"
                        aria-label="Select everyone on this page"
                        disabled={pageEmailable.length === 0}
                        checked={pageAllPicked}
                        onChange={(e) => pickPage(e.target.checked)}
                      />
                    </th>
                  )}
                  <th>Name</th>
                  {showMatch && <th title="Share of the opening’s requirements the résumé shows, or the job-portal ranking (AI, advisory)">Match</th>}
                  <th>Step</th>
                  {canEdit && show('stage') && <th>Stage</th>}
                  {show('experience') && <th>Exp.</th>}
                  {show('role') && <th>Current role</th>}
                  {show('skills') && <th title="From the AI reading of the résumé, or from the Naukri profile">Key skills</th>}
                  {show('summary') && <th title="The AI’s summary of the résumé, or the candidate’s own Naukri headline until a résumé is read">AI summary</th>}
                  {show('notice') && <th>Notice</th>}
                  {tests.length > 0 && <th>Test</th>}
                  {show('resumes') && <th>Résumés</th>}
                  {show('note') && <th>Latest note</th>}
                  {show('updated') && <th>Updated</th>}
                </tr>
              </thead>
              <tbody>
                {pageRows.map((r) => {
                  const insight = byApplication.get(r.id)
                  const d = details(r, insight)
                  return (
                    <tr key={r.id}>
                      {canEdit && (
                        <td>
                          <input type="checkbox" aria-label={`Select ${r.name}`} checked={picked.has(r.id)} onChange={(e) => togglePick(r.id, e.target.checked)} />
                        </td>
                      )}
                      <td className="cell-name">
                        <Link className="row-link" to={`/candidates/${r.id}`}>
                          {r.name}
                        </Link>
                        {show('contact') && (r.email || r.phone) && (
                          <div className="cell-contact">
                            {r.email && <div title={r.email}>{r.email}</div>}
                            {r.phone && <div>{r.phone}</div>}
                            {r.lastEmailedAt && (
                              <div className="cell-emailed" title={new Date(r.lastEmailedAt).toLocaleString()}>
                                Emailed {new Date(r.lastEmailedAt).toLocaleDateString(undefined, { day: 'numeric', month: 'short' })}
                              </div>
                            )}
                          </div>
                        )}
                      </td>
                      {showMatch && (
                        <td>
                          {insight || r.portal?.matchPercent == null ? (
                            <FitBadge insight={insight} />
                          ) : (
                            <span
                              className={`fit ${r.portal.matchPercent >= 75 ? 'fit-high' : r.portal.matchPercent >= 50 ? 'fit-mid' : 'fit-low'}`}
                              title={`${r.portal.source} profile ranked against this opening at import`}
                            >
                              {r.portal.matchPercent}%
                            </span>
                          )}
                        </td>
                      )}
                      <td className="cand-step">{placeName(placeOf(r))}</td>
                      {canEdit && show('stage') && (
                        <td>
                          <StageSelect label={`Stage for ${r.name}`} value={r.stage} onChange={(s) => void onStage(r, s)} />
                        </td>
                      )}
                      {show('experience') && <td style={{ whiteSpace: 'nowrap' }}>{d.experience ?? <span className="muted">—</span>}</td>}
                      {show('role') && (
                        <td className="cell-wide">
                          <span className="cell-clamp" title={d.role ?? ''}>
                            {d.role ?? <span className="muted">—</span>}
                          </span>
                        </td>
                      )}
                      {show('skills') && (
                        <td className="cell-wide">
                          {d.skills.length ? (
                            <span className="cell-clamp" title={d.skills.join(', ')}>
                              {d.skills.slice(0, 8).join(', ')}
                            </span>
                          ) : (
                            <span className="muted">—</span>
                          )}
                        </td>
                      )}
                      {show('summary') && (
                        <td className="cell-wide">
                          {d.summary ? (
                            <span className="cell-clamp" title={`${d.summary}\n\n${d.summarySource}`}>
                              {d.summary}
                            </span>
                          ) : (
                            <span className="muted">—</span>
                          )}
                        </td>
                      )}
                      {show('notice') && (
                        <td className="muted cell-notice">{d.notice ?? '—'}</td>
                      )}
                      {tests.length > 0 && (
                        <td className={latestTest.get(r.id)?.needsNudge ? 'test-nudge' : 'muted'} title={latestTest.get(r.id)?.title}>
                          {latestTest.has(r.id) ? testStatusLabel(latestTest.get(r.id)!) : '—'}
                        </td>
                      )}
                      {show('resumes') && (
                        <td>
                          <span className="doc-dots">
                            <span className={`doc-dot${r.documents.includes('ORIGINAL_RESUME') ? ' has' : ''}`} title="Original résumé">
                              Orig
                            </span>
                            <span className={`doc-dot${r.documents.includes('CODEWALNUT_RESUME') ? ' has' : ''}`} title="CodeWalnut résumé">
                              CW
                            </span>
                          </span>
                        </td>
                      )}
                      {show('note') && (
                        <td className="muted cell-wide">
                          {/* Long notes (e.g. imported details) stay two lines here; hover or open the candidate for all of it. */}
                          <span className="cell-clamp" title={r.lastNote ?? ''}>
                            {r.lastNote ?? ''}
                          </span>
                        </td>
                      )}
                      {show('updated') && <td className="muted">{new Date(r.updatedAt).toLocaleDateString()}</td>}
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        )}
        {visible.length > batch && (
          <nav className="row pager" aria-label="Pages" style={{ gap: 8, alignItems: 'center', justifyContent: 'space-between', marginTop: 10, flexWrap: 'wrap' }}>
            <span className="muted" style={{ fontSize: 13 }}>
              Showing {current * batch + 1}–{Math.min(visible.length, (current + 1) * batch)} of {visible.length}
              {sort === 'match' ? ', best match first' : ''}
            </span>
            <span className="row" style={{ gap: 6, alignItems: 'center' }}>
              <Button size="sm" variant="secondary" disabled={current === 0} onClick={() => setPage(current - 1)}>
                ‹ Previous
              </Button>
              <span style={{ fontSize: 13 }}>
                Page {current + 1} of {pageCount}
              </span>
              <Button size="sm" variant="secondary" disabled={current >= pageCount - 1} onClick={() => setPage(current + 1)}>
                Next ›
              </Button>
            </span>
          </nav>
        )}
      </Card>
      {canEdit && picked.size > 0 && (
        <div className="selection-bar" role="region" aria-label="Selected candidates">
          <strong>{picked.size} selected</strong>
          {unseen > 0 && (
            <>
              <span>{unseen === picked.size ? 'none' : `${unseen} of them not`} on this page</span>
              <Button size="sm" variant="secondary" onClick={() => setPicked(new Set(pageRows.filter((r) => picked.has(r.id)).map((r) => r.id)))}>
                Untick {unseen === 1 ? 'that one' : `those ${unseen}`}
              </Button>
            </>
          )}
          <Button size="sm" onClick={() => setSendingInterview(true)}>
            🎥 Send AI interview ({picked.size})
          </Button>
          <Button size="sm" onClick={() => setRequesting(true)}>
            🤝 Request personal interview ({picked.size})
          </Button>
          <Button size="sm" variant="secondary" onClick={() => setSendingCode(true)}>
            💻 Send coding assignment ({picked.size})
          </Button>
          <Button size="sm" variant="secondary" onClick={() => setEmailing(pickedRows.map((r) => ({ applicationId: r.id, name: r.name, hasEmail: !!r.email })))}>
            Email selected ({picked.size})
          </Button>
          <Button
            size="sm"
            variant="secondary"
            onClick={() => setWhatsApping(pickedRows.map((r) => ({ applicationId: r.id, name: r.name, phone: r.phone })))}
          >
            WhatsApp selected ({picked.size})
          </Button>
          <Button size="sm" variant="ghost" onClick={() => setPicked(new Set())}>
            Clear
          </Button>
        </div>
      )}
        </>
      )}
      {sendingInterview && (
        <Dialog
          title={picked.size ? `Send the AI interview to ${picked.size} candidate${picked.size === 1 ? '' : 's'}` : 'Send the AI interview'}
          onClose={() => {
            setSendingInterview(false)
            doneSending()
          }}
        >
          <SendAiInterview
            jobId={job.id}
            recipients={pickedRows}
            allRows={rows ?? []}
            onConnectGoogle={() => connectGoogle('interview')}
            onSent={() => {
              wentOut.current = true
              load()
            }}
            onCreate={() => {
              setSendingInterview(false)
              showTab('settings', 'ai-interview')
            }}
          />
        </Dialog>
      )}
      {requesting && (
        <Dialog title={`Personal interview for ${picked.size} candidate${picked.size === 1 ? '' : 's'}`} onClose={() => setRequesting(false)} wide>
          <RequestInterview
            applicationIds={[...picked]}
            jobId={job.id}
            jobTitle={job.title}
            onDone={(m) => {
              setRequesting(false)
              setRequestNotice({ text: m, to: '/interviews', label: 'Open interviews' })
              setPicked(new Set())
              load()
            }}
          />
        </Dialog>
      )}
      {sendingCode && (
        <Dialog title={`Coding assignment for ${picked.size} candidate${picked.size === 1 ? '' : 's'}`} onClose={() => setSendingCode(false)} wide>
          <SendTakeHome
            applicationIds={[...picked]}
            onDone={(m) => {
              setSendingCode(false)
              setRequestNotice({ text: m, to: '/coding-assignments', label: 'Open coding assignments' })
              setPicked(new Set())
            }}
          />
        </Dialog>
      )}
      {requestNotice && (
        <div className="alert alert-info" role="status" style={{ position: 'fixed', bottom: 16, left: 16, right: 16, maxWidth: 640, margin: '0 auto', zIndex: 30 }}>
          {requestNotice.text} <Link to={requestNotice.to}>{requestNotice.label}</Link>{' '}
          <Button size="sm" variant="ghost" onClick={() => setRequestNotice(null)}>
            Close
          </Button>
        </div>
      )}
      {emailing && (
        <Dialog title="Email the selected candidates" onClose={() => setEmailing(null)} wide>
          <BulkEmail
            recipients={emailing}
            jobTitle={job.title}
            senderName={me.name}
            onConnectGoogle={() => connectGoogle('email')}
            onSent={() => {
              setPicked(new Set())
              load()
            }}
            onClose={() => setEmailing(null)}
          />
        </Dialog>
      )}
      {whatsApping && (
        <Dialog
          title="WhatsApp the selected candidates"
          onClose={() => {
            setWhatsApping(null)
            doneSending()
          }}
          wide
        >
          <BulkWhatsApp
            recipients={whatsApping}
            jobTitle={job.title}
            senderName={me.name}
            onSent={() => {
              wentOut.current = true
            }}
            onClose={() => {
              setWhatsApping(null)
              doneSending()
              load()
            }}
          />
        </Dialog>
      )}
    </div>
  )
}
