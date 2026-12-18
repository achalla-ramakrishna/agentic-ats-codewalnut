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
  type TaskLink,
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

/** ONB-40: links and videos on a task — open in a new tab; add or remove when allowed. */
export function TaskLinks({
  links,
  editable,
  title,
  onSave,
}: {
  links: TaskLink[]
  editable: boolean
  title: string
  onSave: (links: { label: string; url: string }[]) => Promise<unknown>
}) {
  const [adding, setAdding] = useState(false)
  const [label, setLabel] = useState('')
  const [url, setUrl] = useState('')
  const [error, setError] = useState<string | null>(null)
  const plain = links.map((l) => ({ label: l.label, url: l.url }))

  async function add() {
    const u = url.trim()
    if (!/^https?:\/\/\S+$/i.test(u)) {
      setError('Paste a full link starting with https://')
      return
    }
    setError(null)
    try {
      await onSave([...plain, { label: label.trim(), url: u }])
      setLabel('')
      setUrl('')
      setAdding(false)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not add the link')
    }
  }

  if (links.length === 0 && !editable) return null
  return (
    <div className="onb-links">
      {links.length > 0 && (
        <ul className="onb-link-list">
          {links.map((l) => (
            <li key={l.url}>
              <a href={l.url} target="_blank" rel="noreferrer noopener">
                {l.video ? '🎬' : '🔗'} {l.label}
              </a>
              {editable && (
                <button
                  type="button"
                  className="onb-link-remove"
                  aria-label={`Remove ${l.label} from ${title}`}
                  onClick={() => void onSave(plain.filter((x) => x.url !== l.url))}
                >
                  ✕
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
      {editable && !adding && (
        <div>
          <Button size="sm" variant="ghost" onClick={() => setAdding(true)}>
            + Add a link or video
          </Button>
        </div>
      )}
      {editable && adding && (
        <div className="onb-link-form">
          <input
            className="input"
            aria-label={`Link for ${title}`}
            placeholder="https://… (Google Doc, Loom, YouTube, Fathom, page)"
            value={url}
            onChange={(e) => setUrl(e.target.value)}
          />
          <input
            className="input"
            aria-label={`Link name for ${title}`}
            placeholder="Name (optional), e.g. Laptop setup video"
            value={label}
            onChange={(e) => setLabel(e.target.value)}
          />
          <Button size="sm" onClick={() => void add()}>
            Add
          </Button>
          <Button size="sm" variant="ghost" onClick={() => setAdding(false)}>
            Cancel
          </Button>
          {error && <span className="onb-link-error" role="alert">{error}</span>}
        </div>
      )}
    </div>
  )
}
