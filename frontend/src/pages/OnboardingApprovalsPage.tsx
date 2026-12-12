import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { approveMany, formatDate, getApprovals, personLabel, taskFileUrl, type ApprovalInbox, type ApprovalItem } from '../api/onboarding'
import { ApprovalActions, ChecksList, FileChips } from '../components/OnboardingWork'
import { Button, Card, PageHeader } from '../components/ui'
import './Onboarding.css'

function ApprovalCard({ item, onChanged, onError }: { item: ApprovalItem; onChanged: () => void; onError: (m: string) => void }) {
  const { task } = item
  return (
    <div className="onb-template-task stack">
      <div>
        <div className="onb-task-title">{task.title}</div>
        <div className="onb-hire-header">
          <span>
            For <Link to={`/onboarding/packets/${item.packetId}`}>{item.newHireName}</Link>
          </span>
          {item.clientName && <span>{item.clientName}</span>}
          <span>Joining {formatDate(item.joiningDate)}</span>
          <span>{task.categoryLabel}</span>
          {task.completedBy && <span>Done by {personLabel(task.completedBy)}</span>}
          {!task.completedBy && task.newHire && <span>Done by the new hire</span>}
          {item.waitingDays > 0 && (
            <span className={item.escalated ? 'onb-escalated' : undefined}>
              Waiting {item.waitingDays} working day{item.waitingDays === 1 ? '' : 's'}
              {item.escalated ? ' · overdue for approval' : ''}
            </span>
          )}
        </div>
      </div>
      {task.note && <div className="onb-task-desc">“{task.note}”</div>}
      {task.answers && task.answers.length > 0 && (
        <div className="onb-shared">
          <dl>
            {task.answers.map((a) => (
              <div key={a.key}>
                <dt>{a.label}</dt>
                <dd>{a.value}</dd>
              </div>
            ))}
          </dl>
        </div>
      )}
      <FileChips files={task.work.files} urlFor={(f) => taskFileUrl(item.packetId, task.id, f.id)} />
      <ChecksList task={task} />
      <ApprovalActions packetId={item.packetId} task={task} onChanged={onChanged} onError={onError} />
    </div>
  )
}

/**
 * ONB-21: everything waiting for my approval, with the AI's checks, and what the AI approved in the last 24 hours
 * that I can still undo. "Approve all that passed" approves in one go only the tasks whose every check passed.
 */
export function OnboardingApprovalsPage() {
  const [inbox, setInbox] = useState<ApprovalInbox | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => {
    getApprovals()
      .then(setInbox)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load approvals'))
  }, [])

  useEffect(load, [load])

  const passed = (inbox?.waiting ?? []).filter(
    (i) => i.task.work.approval.canApprove && i.task.work.approval.checks.length > 0 && i.task.work.approval.checks.every((c) => c.passed),
  )

  async function approvePassed() {
    setBusy(true)
    try {
      setInbox(await approveMany(passed.map((i) => i.task.id)))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not approve')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="stack">
      <PageHeader
        title="Approvals"
        description="Finished onboarding tasks that need a person’s yes, with what the AI checked. Nobody approves their own work."
        actions={
          passed.length > 0 ? (
            <Button disabled={busy} onClick={() => void approvePassed()}>
              Approve all {passed.length} that passed checks
            </Button>
          ) : undefined
        }
      />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <Card>
        <h2>Waiting for approval ({inbox?.waiting.length ?? 0})</h2>
        {!inbox && !error && <p className="muted">Loading…</p>}
        {inbox && inbox.waiting.length === 0 && <p className="muted">Nothing is waiting for you.</p>}
        <div className="stack">
          {inbox?.waiting.map((item) => <ApprovalCard key={item.task.id} item={item} onChanged={load} onError={setError} />)}
        </div>
      </Card>
      {inbox && inbox.approvedByAi.length > 0 && (
        <Card>
          <h2>Approved by the AI in the last 24 hours ({inbox.approvedByAi.length})</h2>
          <p className="muted">Every check passed, so these were approved automatically. Undo one and it waits for a person.</p>
          <div className="stack">
            {inbox.approvedByAi.map((item) => (
              <ApprovalCard key={item.task.id} item={item} onChanged={load} onError={setError} />
            ))}
          </div>
        </Card>
      )}
    </div>
  )
}
