import { useRef, useState } from 'react'
import {
  approvalLine,
  approveTask,
  isFinished,
  sendBackTask,
  undoApproval,
  uploadFile,
  type Task,
  type TaskFile,
} from '../api/onboarding'
import { Badge, Button } from './ui'

/** Pieces shared by the packet, My tasks and Approvals screens (ONB-19..ONB-21). */

const sizeLabel = (bytes: number) => (bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`)

export function FileChips({
  files,
  urlFor,
  onRemove,
  canRemove = () => true,
}: {
  files: TaskFile[]
  urlFor?: (file: TaskFile) => string | null
  onRemove?: (file: TaskFile) => void
  canRemove?: (file: TaskFile) => boolean
}) {
  if (files.length === 0) return null
  return (
    <ul className="onb-files" aria-label="Files">
      {files.map((f) => {
        const url = urlFor?.(f)
        return (
          <li key={f.id} className="onb-file">
            <span aria-hidden="true">{f.kind === 'EVIDENCE' ? '✓' : '📄'}</span>
            {url ? (
              <a href={url} target="_blank" rel="noreferrer">
                {f.name}
              </a>
            ) : (
              <span>{f.name}</span>
            )}
            <span className="muted">
              {sizeLabel(f.size)}
              {f.kind === 'EVIDENCE' && f.addedBy ? ` · proof from ${f.addedBy}` : ''}
            </span>
            {onRemove && canRemove(f) && (
              <button type="button" className="onb-file-remove" aria-label={`Remove ${f.name}`} onClick={() => onRemove(f)}>
                ×
              </button>
            )}
          </li>
        )
      })}
    </ul>
  )
}

/** Uploads the chosen files one by one; the caller attaches them. */
export function UploadButton({
  label,
  onUploaded,
  onError,
  disabled,
}: {
  label: string
  onUploaded: (files: TaskFile[]) => void | Promise<void>
  onError: (message: string) => void
  disabled?: boolean
}) {
  const input = useRef<HTMLInputElement>(null)
  const [busy, setBusy] = useState(false)

  async function onChange(list: FileList | null) {
    if (!list || list.length === 0) return
    setBusy(true)
    try {
      const uploaded: TaskFile[] = []
      for (const file of Array.from(list)) uploaded.push(await uploadFile(file))
      await onUploaded(uploaded)
    } catch (e) {
      onError(e instanceof Error ? e.message : 'Could not upload the file')
    } finally {
      setBusy(false)
      if (input.current) input.current.value = ''
    }
  }

  return (
    <>
      <input
        ref={input}
        type="file"
        multiple
        hidden
        aria-label={label}
        accept=".pdf,.png,.jpg,.jpeg,.webp,.docx,.xlsx,.txt,.csv"
        onChange={(e) => void onChange(e.target.files)}
      />
      <Button size="sm" variant="secondary" disabled={disabled || busy} onClick={() => input.current?.click()}>
        {busy ? 'Uploading…' : label}
      </Button>
    </>
  )
}

/** The AI's verdict and each check, ✓ or ✗ with the reason. */
export function ChecksList({ task }: { task: Task }) {
  const a = task.work?.approval
  if (!a || (a.checks.length === 0 && !a.verdict)) return null
  return (
    <div className="onb-checks" aria-label={`Checks on ${task.title}`}>
      {a.verdict && (
        <div className="muted">
          {a.checkedByAi ? 'AI check: ' : 'Check: '}
          {a.verdict}
        </div>
      )}
      {a.checks.length > 0 && (
        <ul>
          {a.checks.map((c, i) => (
            <li key={i} className={c.passed ? 'onb-check-pass' : 'onb-check-fail'}>
              <span aria-hidden="true">{c.passed ? '✓' : '✗'}</span> {c.check}
              {c.reason && <span className="muted"> · {c.reason}</span>}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

/** One line on where the approval stands, as a badge. */
export function ApprovalBadge({ task }: { task: Task }) {
  const line = approvalLine(task)
  if (!line) return null
  const a = task.work.approval
  const tone = task.status === 'WAITING_APPROVAL' ? 'primary' : a.sentBackReason && !isFinished(task.status) ? 'danger' : 'neutral'
  return <Badge tone={tone}>{line}</Badge>
}

/** Approve, send back with a reason, or undo the AI's approval: whichever this person may do now. */
export function ApprovalActions({
  packetId,
  task,
  onChanged,
  onError,
}: {
  packetId: string
  task: Task
  onChanged: (task: Task) => void
  onError: (message: string) => void
}) {
  const a = task.work?.approval
  const [reason, setReason] = useState('')
  const [sending, setSending] = useState(false)
  const [busy, setBusy] = useState(false)
  if (!a || (!a.canApprove && !a.canUndo)) return null

  async function run(action: () => Promise<Task>) {
    setBusy(true)
    try {
      onChanged(await action())
      setSending(false)
      setReason('')
    } catch (e) {
      onError(e instanceof Error ? e.message : 'Could not save')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="stack onb-approval-actions">
      <div className="row">
        {a.canApprove && (
          <Button size="sm" disabled={busy} onClick={() => void run(() => approveTask(packetId, task.id))}>
            Approve
          </Button>
        )}
        {a.canUndo && (
          <Button size="sm" variant="secondary" disabled={busy} onClick={() => void run(() => undoApproval(packetId, task.id))}>
            Undo AI approval
          </Button>
        )}
        <Button size="sm" variant="ghost" disabled={busy} onClick={() => setSending(!sending)}>
          Send back…
        </Button>
      </div>
      {sending && (
        <div className="row">
          <input
            className="input"
            aria-label={`Why send back ${task.title}`}
            placeholder="What needs fixing?"
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
          <Button size="sm" variant="secondary" disabled={busy || !reason.trim()} onClick={() => void run(() => sendBackTask(packetId, task.id, reason))}>
            Send back
          </Button>
        </div>
      )}
    </div>
  )
}
