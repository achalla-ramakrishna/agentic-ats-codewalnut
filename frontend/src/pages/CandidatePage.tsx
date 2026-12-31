import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import type { MessageChannel } from '../api/messages'
import { getJourney, type Journey } from '../api/openingDashboard'
import { addNote, getApplication, moveStage, type ApplicationRow, type Stage } from '../api/tracker'
import { useMe } from '../auth/AuthContext'
import { CandidateSteps } from '../components/CandidateSteps'
import { CodeWalnutResumeEditor } from '../components/CodeWalnutResumeEditor'
import { Conversation } from '../components/Conversation'
import { DocumentsSection } from '../components/DocumentsSection'
import { TEMPLATE_FOR_STAGE } from '../components/emailTemplates'
import { EvaluationSheetButton } from '../components/EvaluationSheetButton'
import { InterviewsPanel } from '../components/InterviewsPanel'
import { JourneyTimeline } from '../components/OpeningDashboard'
import { OpeningsSection } from '../components/OpeningsSection'
import { PdfAndShare } from '../components/PdfAndShare'
import { ProfileSection } from '../components/ProfileSection'
import { ResumeInsightSection } from '../components/ResumeInsightSection'
import { ShareWithClient } from '../components/ShareWithClient'
import { StageSelect } from '../components/StageSelect'
import { TestsSection } from '../components/TestsSection'
import { Button, Card, PageHeader } from '../components/ui'
import { useStages } from '../components/useStages'
import { WillTheyJoin } from '../components/WillTheyJoin'
import '../components/tracker.css'

const CHANNEL: Record<string, MessageChannel> = { candidate: 'CANDIDATE', client: 'CLIENT', team: 'TEAM' }

/**
 * PIPE-54: everything about one candidate in one opening on one page: where they are in the hiring flow, then their profile
 * and documents, tests, messages and history. ?tab=candidate|client|team opens that conversation, as older links do.
 */
export function CandidatePage() {
  const { applicationId = '' } = useParams()
  const me = useMe()
  const [params, setParams] = useSearchParams()
  const [row, setRow] = useState<ApplicationRow | null>(null)
  const [journey, setJourney] = useState<Journey | null>(null)
  const [stepsFailed, setStepsFailed] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [version, setVersion] = useState(0)

  const load = useCallback(() => {
    getApplication(applicationId)
      .then(setRow)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not open this candidate'))
    getJourney(applicationId)
      .then((j) => {
        setJourney(j)
        setStepsFailed(false)
      })
      .catch(() => setStepsFailed(true))
  }, [applicationId])
  useEffect(load, [load])

  if (error && !row)
    return (
      <p role="alert" className="alert alert-error">
        {error}
      </p>
    )
  if (!row) return <p className="muted">Loading…</p>

  const canEdit = me.capabilities.includes('MANAGE_JOBS')
  const canMessage = me.capabilities.includes('MESSAGE_CANDIDATES')
  const canSeeIds = me.capabilities.includes('VIEW_ID_DOCUMENTS')
  const hasClient = !!row.clientName
  const channels = ['candidate', ...(hasClient ? ['client'] : []), 'team']
  const wanted = params.get('tab') ?? 'steps'
  const channel = channels.includes(wanted) ? wanted : 'candidate'
  const tabs: [string, string][] = [
    ['steps', 'Hiring steps'],
    ['profile', 'Profile and documents'],
    ['tests', 'Tests'],
    ...(canMessage ? ([['candidate', 'Messages']] as [string, string][]) : []),
    ['history', 'History'],
  ]
  const inMessages = canMessage && wanted in CHANNEL
  const tab = inMessages ? 'candidate' : tabs.some(([key]) => key === wanted) ? wanted : 'steps'
  const show = (next: string, template?: string) =>
    setParams({ ...(next === 'steps' ? {} : { tab: next }), ...(template ? { template } : {}) }, { replace: true })

  const waiting = stepsFailed ? (
    <p role="alert" className="alert alert-error">
      Could not load the hiring steps and history. Refresh the page to try again.
    </p>
  ) : (
    <p className="muted">Loading…</p>
  )

  return (
    <div className="stack">
      <div>
        <Link to={`/jobs/${row.jobId}`} state={{ restoreList: true }} className="muted">
          ← {row.jobTitle}
        </Link>
      </div>
      <PageHeader
        title={row.name}
        description={[row.jobTitle, row.clientName, row.email, row.phone].filter(Boolean).join(' · ')}
        actions={
          <>
            <PdfAndShare view={{ kind: 'CANDIDATE', applicationId: row.id }} what={row.name} />
            {canEdit && <EvaluationSheetButton applicationId={row.id} />}
          </>
        }
      />
      <StageBox row={row} canEdit={canEdit} canMessage={canMessage} journey={journey} onMoved={load} onEmail={(t) => show('candidate', t)} />
      <WillTheyJoin key={row.id} applicationId={row.id} canEdit={canEdit} />
      <div className="page-tabs" role="tablist" aria-label="Candidate sections">
        {tabs.map(([key, text]) => (
          <button key={key} type="button" role="tab" aria-selected={tab === key} onClick={() => show(key)}>
            {text}
          </button>
        ))}
      </div>

      {tab === 'steps' && (
        <>
          <Card>
            {journey ? <CandidateSteps row={row} steps={journey.steps} canEdit={canEdit} canMessage={canMessage} onChanged={() => { load(); setVersion((v) => v + 1) }} /> : waiting}
          </Card>
          <Card>
            <InterviewsPanel
              key={version}
              applicationId={row.id}
              candidateName={row.name}
              candidateEmail={row.email}
              jobTitle={row.jobTitle}
              canEdit={canEdit}
              onChanged={load}
            />
          </Card>
          {canEdit && <NoteForm applicationId={row.id} onSaved={load} />}
        </>
      )}

      {tab === 'profile' && (
        <>
          <Card className="stack">
            <ProfileSection candidateId={row.candidateId} stageLabel={row.stageLabel} canEdit={canEdit} onSaved={load} />
          </Card>
          <Card className="stack">
            <ResumeInsightSection applicationId={row.id} canEdit={canEdit} />
          </Card>
          <Card className="stack">
            <DocumentsSection
              key={version}
              candidateId={row.candidateId}
              candidateEmail={row.email}
              canEdit={canEdit}
              canSeeIds={canSeeIds}
              onChanged={load}
              onRequested={() => canMessage && show('candidate', 'documents')}
            />
          </Card>
          <Card className="stack">
            <CodeWalnutResumeEditor
              applicationId={row.id}
              canEdit={canEdit}
              onSaved={() => {
                setVersion((v) => v + 1)
                load()
              }}
            />
          </Card>
          {hasClient && (
            <Card className="stack">
              <ShareWithClient
                key={`share-${version}`}
                applicationId={row.id}
                candidateId={row.candidateId}
                clientName={row.clientName!}
                canShare={me.capabilities.includes('SHARE_WITH_CLIENTS')}
                onChanged={load}
              />
            </Card>
          )}
          <Card className="stack">
            <OpeningsSection
              applicationId={row.id}
              candidateName={row.name}
              canEdit={canEdit}
              canOpenJobs={me.navigation.some((n) => n.key === 'jobs')}
              onAdded={load}
            />
          </Card>
        </>
      )}

      {tab === 'tests' && (
        <Card className="stack">
          <TestsSection
            applicationId={row.id}
            canSend={canEdit && canMessage}
            hasEmail={!!row.email}
            hasPhone={!!row.phone}
            onSent={load}
          />
        </Card>
      )}

      {tab === 'candidate' && canMessage && (
        <Card className="stack">
          <div className="row" role="group" aria-label="Conversation with">
            {channels.map((c) => (
              <button key={c} type="button" className="stage-chip" aria-pressed={c === channel} onClick={() => show(c)}>
                {c === 'candidate' ? row.name : c === 'client' ? row.clientName : 'Team only'}
              </button>
            ))}
          </div>
          <Conversation
            key={`${channel}-${params.get('template') ?? ''}`}
            applicationId={row.id}
            channel={CHANNEL[channel]}
            asksScout={canMessage}
            candidateName={row.name}
            candidateEmail={row.email}
            candidatePhone={row.phone}
            clientName={row.clientName}
            jobTitle={row.jobTitle}
            me={{ email: me.email, name: me.name }}
            initialTemplate={channel === 'candidate' ? (params.get('template') ?? undefined) : undefined}
            onSent={load}
          />
        </Card>
      )}

      {tab === 'history' && <Card>{journey ? <JourneyTimeline events={journey.events} /> : waiting}</Card>}
    </div>
  )
}

/** Where they are, who has to act, and the stage. Rejecting needs a reason; telling the candidate stays the recruiter's decision. */
function StageBox({
  row,
  canEdit,
  canMessage,
  journey,
  onMoved,
  onEmail,
}: {
  row: ApplicationRow
  canEdit: boolean
  canMessage: boolean
  journey: Journey | null
  onMoved: () => void
  onEmail: (template: string) => void
}) {
  const stages = useStages()
  const [rejecting, setRejecting] = useState(false)
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [moved, setMoved] = useState<{ label: string; template: string } | null>(null)

  async function move(stage: Stage, note?: string) {
    setError(null)
    try {
      await moveStage(row.id, stage, note)
      const template = TEMPLATE_FOR_STAGE[stage]
      setMoved(template && canMessage ? { label: stages.find((s) => s.key === stage)?.label ?? stage, template } : null)
      setRejecting(false)
      setReason('')
      onMoved()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not change the stage')
    }
  }

  return (
    <Card className="stack" style={{ gap: 10 }}>
      <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
        <div>
          <strong>Now:</strong> {journey?.step ?? row.stageLabel}
          {journey && journey.waitingOn !== '—' && <span className="muted"> · waiting on {journey.waitingOn}</span>}
        </div>
        {canEdit ? (
          <label className="row" style={{ gap: 8 }}>
            Stage
            <StageSelect
              label="Stage"
              value={rejecting ? 'REJECTED' : row.stage}
              onChange={(s) => (s === 'REJECTED' ? setRejecting(true) : void move(s))}
            />
          </label>
        ) : (
          <span>{row.stageLabel}</span>
        )}
      </div>
      {rejecting && (
        <form
          className="stack"
          style={{ gap: 8 }}
          onSubmit={(e) => {
            e.preventDefault()
            void move('REJECTED', reason.trim())
          }}
        >
          <label className="field">
            Why are they rejected? (required, the candidate doesn&apos;t see it)
            <textarea className="textarea form-text" maxLength={2000} value={reason} onChange={(e) => setReason(e.target.value)} />
          </label>
          <div className="row">
            <Button type="submit" size="sm" disabled={!reason.trim()}>
              Reject
            </Button>
            <Button size="sm" variant="ghost" onClick={() => setRejecting(false)}>
              Cancel
            </Button>
          </div>
        </form>
      )}
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {moved && (
        <div className="alert alert-info row" style={{ justifyContent: 'space-between' }}>
          <span>
            Moved to <strong>{moved.label}</strong>. Let them know?
          </span>
          <span className="row" style={{ gap: 8 }}>
            <Button size="sm" onClick={() => onEmail(moved.template)}>
              Email {row.name.split(' ')[0]}
            </Button>
            <Button size="sm" variant="ghost" onClick={() => setMoved(null)}>
              Not now
            </Button>
          </span>
        </div>
      )}
    </Card>
  )
}

function NoteForm({ applicationId, onSaved }: { applicationId: string; onSaved: () => void }) {
  const [note, setNote] = useState('')
  const [message, setMessage] = useState<{ text: string; failed: boolean } | null>(null)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    try {
      await addNote(applicationId, note.trim())
      setNote('')
      setMessage({ text: 'Note saved. It is under the step they are at, and in the history.', failed: false })
      onSaved()
    } catch (e) {
      setMessage({ text: e instanceof Error ? e.message : 'Could not save the note', failed: true })
    }
  }

  return (
    <Card>
      <form className="stack" onSubmit={onSubmit} style={{ gap: 8 }}>
        <label className="field">
          Add a note
          <textarea
            className="textarea form-text"
            value={note}
            onChange={(e) => setNote(e.target.value)}
            placeholder="e.g. Strong in React, available from 1 Nov"
          />
        </label>
        {message && (
          <div role={message.failed ? 'alert' : 'status'} className={`alert alert-${message.failed ? 'error' : 'info'}`}>
            {message.text}
          </div>
        )}
        <div>
          <Button type="submit" size="sm" disabled={!note.trim()}>
            Save note
          </Button>
        </div>
      </form>
    </Card>
  )
}
