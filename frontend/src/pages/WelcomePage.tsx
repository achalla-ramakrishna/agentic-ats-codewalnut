import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import {
  askQuestion,
  getPortal,
  readForTask,
  saveAnswers,
  tickItem,
  uploadForTask,
  type AskAnswer,
  type Reading,
  type Welcome,
  type YourTask,
} from '../api/newHire'
import { formatDate, groupBySteps } from '../api/onboarding'
import type { CandidateMe } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { Markdown } from '../components/Markdown'
import { Badge, Button, Card } from '../components/ui'
import { Checklist, StepTabs } from '../components/Steps'
import { HireInductionCard } from '../components/HireInduction'
import './WelcomePage.css'

/**
 * The new hire's portal (ONB-11, ONB-16; docs/ux-rules.md). No forms: each step asks for a document or a few words,
 * the assistant reads it, the new hire checks it and saves. One main action at a time, the team's progress in view,
 * and questions answered with their source, or a named person to ask.
 */
export function WelcomePage({ candidate }: { candidate: CandidateMe }) {
  const { signOut } = useAuth()
  const [welcomes, setWelcomes] = useState<Welcome[] | null>(null)
  const [movedTo, setMovedTo] = useState<string[]>([])
  const [newAddress, setNewAddress] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    getPortal()
      .then((p) => {
        setWelcomes(p.packets)
        setMovedTo(p.movedTo ?? [])
        setNewAddress(p.newAddress ?? null)
      })
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load your onboarding'))
  }, [])

  const welcome = welcomes?.[0]

  return (
    <div className="candidate welcome">
      <header className="candidate-bar">
        <div className="brand">
          <img src="/favicon.svg" alt="" />
          <span>{welcome?.companyName ?? 'Welcome'}</span>
        </div>
        <div className="row">
          <span className="muted">{candidate.email}</span>
          <Button variant="secondary" size="sm" onClick={() => void signOut()}>
            Sign out
          </Button>
        </div>
      </header>
      <main className="candidate-main stack">
        {error && (
          <p role="alert" className="alert alert-error">
            {error}
          </p>
        )}
        {welcomes === null && !error && <p className="muted">Loading your onboarding…</p>}
        {welcomes !== null && welcomes.length === 0 && newAddress && (
          <Card className="stack">
            <h1>Your onboarding has a new home</h1>
            <p>Everything you’ve done so far is there. Sign in with the same email address as before.</p>
            <div className="row">
              <a className="btn btn-primary" href={newAddress}>
                Open my onboarding
              </a>
            </div>
          </Card>
        )}
        {welcomes !== null && welcomes.length === 0 && !newAddress && movedTo.length > 0 && (
          <Card className="stack">
            <h1>Sign in with your {movedTo[0].split('@')[1]} email</h1>
            <p>
              Your company email is ready: <strong>{movedTo[0]}</strong>. From now on your onboarding opens with it, not
              with {candidate.email}. Everything you’ve done so far is still there.
            </p>
            <div className="row">
              <Button onClick={() => void signOut()}>Sign out and use {movedTo[0]}</Button>
            </div>
          </Card>
        )}
        {welcomes !== null && welcomes.length === 0 && !newAddress && movedTo.length === 0 && (
          <Card className="stack">
            <h1>No joining found for {candidate.email}</h1>
            <p className="muted">
              If you were sent an onboarding invite, sign out and sign in with the email address the invite was sent
              to. Still stuck? Reply to the invite and HR will help.
            </p>
            <Link to="/applications">See your applications</Link>
          </Card>
        )}
        {welcome && <Joining key={welcome.packetId} initial={welcome} />}
        {welcomes && welcomes.length > 0 && (
          <p className="muted welcome-foot">
            <Link to="/applications">Your applications</Link>
          </p>
        )}
      </main>
    </div>
  )
}

function Joining({ initial }: { initial: Welcome }) {
  const [welcome, setWelcome] = useState(initial)
  const [open, setOpen] = useState<string | null>(initial.nextTaskId)

  function onTaskChanged(task: YourTask) {
    setWelcome((w) => {
      const yourTasks = w.yourTasks.map((t) => (t.id === task.id ? task : t))
      const doneNow = yourTasks.filter((t) => t.done).length + w.teamTasks.filter((t) => t.done).length
      const total = yourTasks.length + w.teamTasks.length
      const next = yourTasks.find((t) => !t.done)?.id ?? null
      return { ...w, yourTasks, nextTaskId: next, percentComplete: total ? Math.round((100 * doneNow) / total) : 0 }
    })
    // The finished step stays open, so its Undo stays in reach; the next step is one tap away above.
  }

  const left = welcome.yourTasks.filter((t) => !t.done).length
  const next = welcome.yourTasks.find((t) => t.id === welcome.nextTaskId)
  // ONB-26: the new hire's steps as tabs ("Paperwork", "Agentic engineering", ...), opening where the next task is.
  const groups = groupBySteps(welcome.yourTasks, (t) => t.step)
  const openTask = welcome.yourTasks.find((t) => t.id === open)
  const [chosenStep, setChosenStep] = useState<string | null>(null)
  const step =
    (chosenStep && groups.some((g) => g.step === chosenStep) ? chosenStep : null) ??
    openTask?.step ??
    next?.step ??
    groups[0]?.step ??
    ''
  const shown = groups.length > 1 ? (groups.find((g) => g.step === step)?.items ?? []) : welcome.yourTasks

  function start(task: YourTask) {
    setChosenStep(task.step ?? null)
    setOpen(task.id)
  }

  return (
    <>
      <Card className="welcome-hero">
        <div>
          <h1>Welcome{welcome.firstName ? `, ${welcome.firstName}` : ''}</h1>
          <p className="welcome-role">
            {[welcome.jobTitle, welcome.clientName && `with ${welcome.clientName}`].filter(Boolean).join(' ')}
          </p>
          <p className="welcome-date">{joiningLine(welcome)}</p>
        </div>
        <div className="welcome-progress" aria-label={`${welcome.percentComplete}% ready`}>
          <div className="welcome-progress-label">
            <strong>{welcome.percentComplete}% ready</strong>
            <span className="muted">
              {left === 0 ? 'Nothing left for you to do' : `${left} step${left === 1 ? '' : 's'} left for you`}
            </span>
          </div>
          <div className="welcome-bar">
            <div style={{ width: `${welcome.percentComplete}%` }} />
          </div>
        </div>
      </Card>

      {left === 0 ? (
        <Card className="welcome-done">
          <h2>You've done everything we need</h2>
          <p className="muted">
            Thank you. The team is getting the rest ready for your first day. Ask below if you have any questions.
          </p>
        </Card>
      ) : (
        next && (
          <div className="row welcome-next">
            <span>
              <span className="muted">Next:</span> <strong>{next.title}</strong>
              {next.dueDate && <span className="muted"> · by {formatDate(next.dueDate)}</span>}
            </span>
            {open !== next.id && (
              <Button size="sm" onClick={() => start(next)}>
                Start
              </Button>
            )}
          </div>
        )
      )}

      <section className="stack" aria-label="Your steps">
        {groups.length > 1 ? (
          <StepTabs
            label="Your onboarding steps"
            steps={groups.map((g) => ({ step: g.step, done: g.items.filter((t) => t.done).length, total: g.items.length }))}
            active={step}
            onChange={(s) => {
              setChosenStep(s)
              const first = groups.find((g) => g.step === s)?.items.find((t) => !t.done)
              setOpen(first?.id ?? null)
            }}
          >
            {shown.map((task) => (
              <TaskCard
                key={task.id}
                task={task}
                open={open === task.id}
                onToggle={() => setOpen((o) => (o === task.id ? null : task.id))}
                onChanged={onTaskChanged}
              />
            ))}
          </StepTabs>
        ) : (
          shown.map((task) => (
            <TaskCard
              key={task.id}
              task={task}
              open={open === task.id}
              onToggle={() => setOpen((o) => (o === task.id ? null : task.id))}
              onChanged={onTaskChanged}
            />
          ))
        )}
      </section>

      {welcome.induction && <HireInductionCard initial={welcome.induction} />}

      <Ask welcome={welcome} />

      {welcome.teamTasks.length > 0 && (
        <Card className="stack" aria-label="Your team is getting ready">
          <h2>Your team is getting ready</h2>
          <ul className="welcome-team">
            {welcome.teamTasks.map((t) => (
              <li key={t.title} className={t.done ? 'done' : ''}>
                <span className="welcome-tick" aria-hidden="true">
                  {t.done ? '✓' : ''}
                </span>
                <span>
                  {t.title}
                  <span className="muted">
                    {t.owner ? ` · ${t.owner}` : ''} · {t.done ? 'done' : t.statusLabel.toLowerCase()}
                  </span>
                </span>
              </li>
            ))}
          </ul>
        </Card>
      )}
    </>
  )
}

function joiningLine(w: Welcome): string {
  if (!w.joiningDate) return 'Your joining date will be confirmed soon.'
  const date = formatDate(w.joiningDate)
  if (w.daysToJoin === null) return `Joining ${date}`
  if (w.daysToJoin > 1) return `Joining ${date} · in ${w.daysToJoin} days`
  if (w.daysToJoin === 1) return `Joining tomorrow, ${date}`
  if (w.daysToJoin === 0) return `Joining today, ${date}. Welcome aboard!`
  return `Joined ${date}`
}

// ---------------------------------------------------------------------------- one step

function TaskCard({
  task,
  open,
  onToggle,
  onChanged,
}: {
  task: YourTask
  open: boolean
  onToggle: () => void
  onChanged: (task: YourTask) => void
}) {
  const answered = new Map(task.answers.map((a) => [a.key, a]))
  const missing = task.asks.filter((a) => a.required && !answered.has(a.key))
  const items = task.subtasks ?? []
  const ticked = items.filter((i) => i.done).length
  const todo =
    items.length > 0 && missing.length === 0
      ? `${ticked} of ${items.length} done`
      : task.asks.length === 0
        ? 'To do'
        : `${missing.length} thing${missing.length === 1 ? '' : 's'} to share`
  return (
    <Card className={`welcome-task${task.done ? ' done' : ''}`}>
      <button type="button" className="welcome-task-head" aria-expanded={open} onClick={onToggle}>
        <span className="welcome-tick" aria-hidden="true">
          {task.done ? '✓' : ''}
        </span>
        <span className="welcome-task-title">
          <strong>{task.title}</strong>
          <span className="muted">
            {task.done
              ? task.beingChecked
                ? 'Done · being checked'
                : 'Done'
              : task.sentBackReason
                ? `Please fix: ${task.sentBackReason}`
                : `${todo}${task.dueDate ? ` · by ${formatDate(task.dueDate)}` : ''}`}
          </span>
        </span>
        {task.overdue && <Badge tone="danger">Overdue</Badge>}
      </button>
      {open && <TaskBody task={task} onChanged={onChanged} />}
    </Card>
  )
}

function TaskBody({ task, onChanged }: { task: YourTask; onChanged: (task: YourTask) => void }) {
  const [text, setText] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [reading, setReading] = useState<Reading | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [undo, setUndo] = useState<{ values: Record<string, string>; label: string } | null>(null)
  const [dragging, setDragging] = useState(false)
  const fileInput = useRef<HTMLInputElement>(null)

  const answered = new Map(task.answers.map((a) => [a.key, a]))
  const documents = task.asks.filter((a) => a.type === 'DOCUMENT')
  const fields = task.asks.filter((a) => a.type !== 'DOCUMENT')

  async function read(event?: FormEvent) {
    event?.preventDefault()
    if (!file && !text.trim()) return
    setBusy(true)
    setError(null)
    setUndo(null)
    try {
      setReading(await readForTask(task.id, { file: file ?? undefined, text: text.trim() || undefined }))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not read that')
    } finally {
      setBusy(false)
    }
  }

  function pick(f: File | null) {
    setFile(f)
    setReading(null)
  }

  function editDirectly() {
    setReading({
      values: fields.map((f) => ({ key: f.key, label: f.label, value: answered.get(f.key)?.value ?? '' })),
      documentKey: null,
      note: null,
      ai: false,
    })
  }

  async function confirm(values: Record<string, string>, documentKey: string | null, markDone = false) {
    setBusy(true)
    setError(null)
    try {
      let latest: YourTask | null = markDone ? await saveAnswers(task.id, {}) : null
      if (file && documentKey) latest = await uploadForTask(task.id, documentKey, file)
      const changed = Object.fromEntries(Object.entries(values).filter(([k, v]) => (answered.get(k)?.value ?? '') !== v))
      if (Object.keys(changed).length > 0) {
        const before = Object.fromEntries(Object.keys(changed).map((k) => [k, answered.get(k)?.value ?? '']))
        latest = await saveAnswers(task.id, changed)
        setUndo({ values: before, label: `Saved ${Object.keys(changed).length} detail${Object.keys(changed).length === 1 ? '' : 's'}.` })
      } else if (latest) {
        setUndo(null)
      }
      if (latest) onChanged(latest)
      setReading(null)
      setText('')
      setFile(null)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save')
    } finally {
      setBusy(false)
    }
  }

  async function tick(id: string, done: boolean) {
    setBusy(true)
    setError(null)
    try {
      onChanged(await tickItem(task.id, id, done))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save that')
    } finally {
      setBusy(false)
    }
  }

  async function undoLast() {
    if (!undo) return
    setBusy(true)
    try {
      onChanged(await saveAnswers(task.id, undo.values))
      setUndo(null)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not undo')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="welcome-task-body stack">
      {task.description && <p className="muted">{task.description}</p>}

      {(task.subtasks ?? []).length > 0 && (
        <Checklist
          items={task.subtasks ?? []}
          label={`Checklist for ${task.title}`}
          disabled={busy || (task.done && !task.beingChecked)}
          onToggle={(item, done) => void tick(item.id, done)}
        />
      )}

      {task.asks.length > 0 && (
        <ul className="welcome-asks" aria-label="What we need">
          {task.asks.map((a) => {
            const answer = answered.get(a.key)
            return (
              <li key={a.key} className={answer ? 'answered' : ''}>
                <span className="welcome-tick" aria-hidden="true">
                  {answer ? '✓' : ''}
                </span>
                <span>
                  {a.label}
                  {!a.required && <span className="muted"> (if you have it)</span>}
                  {answer ? (
                    <span className="welcome-answer">{answer.type === 'DOCUMENT' ? `Uploaded ${answer.value}` : answer.value}</span>
                  ) : (
                    a.hint && <span className="muted welcome-hint">{a.hint}</span>
                  )}
                </span>
              </li>
            )
          })}
        </ul>
      )}

      {undo && (
        <p className="alert alert-info welcome-undo" role="status">
          {undo.label}{' '}
          <button type="button" className="link-button" onClick={() => void undoLast()} disabled={busy}>
            Undo
          </button>
        </p>
      )}
      {error && (
        <p role="alert" className="alert alert-error">
          {error}
        </p>
      )}

      {task.asks.length === 0 ? (
        !task.done &&
        (task.subtasks ?? []).length === 0 && (
          <div className="row">
            <Button onClick={() => void confirm({}, null, true)} disabled={busy}>
              {busy ? 'Saving…' : 'Mark as done'}
            </Button>
          </div>
        )
      ) : reading ? (
        <Confirm
          reading={reading}
          file={file}
          documents={documents.map((d) => ({ key: d.key, label: d.label }))}
          busy={busy}
          onConfirm={(values, key) => void confirm(values, key)}
          onDiscard={() => setReading(null)}
        />
      ) : (
        <form
          className={`welcome-drop${dragging ? ' dragging' : ''}`}
          onSubmit={(e) => void read(e)}
          onDragOver={(e) => {
            e.preventDefault()
            setDragging(true)
          }}
          onDragLeave={() => setDragging(false)}
          onDrop={(e) => {
            e.preventDefault()
            setDragging(false)
            pick(e.dataTransfer.files?.[0] ?? null)
          }}
        >
          <label className="field">
            <span>
              {documents.length > 0
                ? 'Upload a document or photo, or tell us in your own words'
                : 'Tell us in your own words'}
            </span>
            <textarea
              className="input"
              rows={3}
              value={text}
              placeholder={placeholder(fields.map((f) => f.label))}
              onChange={(e) => setText(e.target.value)}
            />
          </label>
          <div className="row welcome-drop-actions">
            {documents.length > 0 && (
              <>
                <input
                  ref={fileInput}
                  type="file"
                  hidden
                  accept=".pdf,.docx,.jpg,.jpeg,.png"
                  aria-label="Choose a document"
                  onChange={(e) => pick(e.target.files?.[0] ?? null)}
                />
                <Button variant="secondary" onClick={() => fileInput.current?.click()}>
                  {file ? 'Change file' : 'Upload a document or photo'}
                </Button>
                {file && <span className="muted">{file.name}</span>}
              </>
            )}
            <span className="spacer" />
            <Button type="submit" disabled={busy || (!file && !text.trim())}>
              {busy ? 'Reading…' : 'Read it'}
            </Button>
          </div>
          <p className="muted welcome-privacy">
            🔒 {task.whoSees} We never keep Aadhaar, PAN or bank account numbers as text.
            {fields.length > 0 && (
              <>
                {' '}
                <button type="button" className="link-button" onClick={editDirectly}>
                  Type the details instead
                </button>
              </>
            )}
          </p>
        </form>
      )}
    </div>
  )
}

function placeholder(labels: string[]): string {
  if (labels.length === 0) return 'Anything you want to add'
  return `For example: ${labels.slice(0, 3).join(', ')}…`
}

/** The confirmation card: what was read, editable, saved only when the new hire says it's right. */
function Confirm({
  reading,
  file,
  documents,
  busy,
  onConfirm,
  onDiscard,
}: {
  reading: Reading
  file: File | null
  documents: { key: string; label: string }[]
  busy: boolean
  onConfirm: (values: Record<string, string>, documentKey: string | null) => void
  onDiscard: () => void
}) {
  const [values, setValues] = useState<Record<string, string>>(() =>
    Object.fromEntries(reading.values.map((v) => [v.key, v.value])),
  )
  const [documentKey, setDocumentKey] = useState<string | null>(
    reading.documentKey ?? (file && documents.length === 1 ? documents[0].key : null),
  )
  const nothing = reading.values.length === 0 && !file
  return (
    <div className="welcome-confirm stack" aria-label="Check what we read">
      <div className="row">
        <strong>{nothing ? 'Nothing to save yet' : 'Is this right?'}</strong>
        {reading.ai && <Badge tone="primary">Read by AI · please check</Badge>}
      </div>
      {reading.note && <p className="muted">{reading.note}</p>}
      {file && (
        <label className="field">
          <span>{file.name} is your</span>
          <select className="input" value={documentKey ?? ''} onChange={(e) => setDocumentKey(e.target.value || null)}>
            <option value="">Choose which document…</option>
            {documents.map((d) => (
              <option key={d.key} value={d.key}>
                {d.label}
              </option>
            ))}
          </select>
        </label>
      )}
      {reading.values.map((v) => (
        <label className="field" key={v.key}>
          <span>{v.label}</span>
          <input
            className="input"
            value={values[v.key] ?? ''}
            onChange={(e) => setValues((s) => ({ ...s, [v.key]: e.target.value }))}
          />
        </label>
      ))}
      <div className="row">
        <Button onClick={() => onConfirm(values, file ? documentKey : null)} disabled={busy || nothing || (!!file && !documentKey)}>
          {busy ? 'Saving…' : 'Looks right, save'}
        </Button>
        <Button variant="ghost" onClick={onDiscard} disabled={busy}>
          Discard
        </Button>
      </div>
    </div>
  )
}

// ---------------------------------------------------------------------------- questions

interface Exchange {
  question: string
  answer: AskAnswer | null
  error?: string
}

function Ask({ welcome }: { welcome: Welcome }) {
  const [question, setQuestion] = useState('')
  const [exchanges, setExchanges] = useState<Exchange[]>([])
  const [busy, setBusy] = useState(false)

  async function ask(q: string) {
    const text = q.trim()
    if (!text || busy) return
    const history = exchanges.flatMap((e) =>
      e.answer ? [{ fromNewHire: true, text: e.question }, { fromNewHire: false, text: e.answer.answer }] : [],
    )
    setQuestion('')
    setBusy(true)
    setExchanges((list) => [...list, { question: text, answer: null }])
    try {
      const answer = await askQuestion(welcome.packetId, text, history)
      setExchanges((list) => list.map((e, i) => (i === list.length - 1 ? { ...e, answer } : e)))
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Could not answer that'
      setExchanges((list) => list.map((e, i) => (i === list.length - 1 ? { ...e, error: message } : e)))
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card className="stack welcome-ask" aria-label="Ask anything about joining">
      <h2>Ask anything about joining</h2>
      {exchanges.length === 0 && (
        <div className="welcome-suggestions">
          {welcome.suggestedQuestions.map((q) => (
            <button key={q} type="button" className="chip" onClick={() => void ask(q)} disabled={busy}>
              {q}
            </button>
          ))}
        </div>
      )}
      {exchanges.map((e, i) => (
        <div key={i} className="welcome-exchange">
          <p className="welcome-question">{e.question}</p>
          {!e.answer && !e.error && <p className="muted">Looking that up…</p>}
          {e.error && (
            <p role="alert" className="alert alert-error">
              {e.error}
            </p>
          )}
          {e.answer && (
            <div className="welcome-answer-block">
              <Markdown text={e.answer.answer} />
              {e.answer.sources.length > 0 && (
                <p className="muted welcome-sources">
                  Source: {e.answer.sources.map((s) => s.title).join(', ')}
                  {e.answer.ai && ' · AI answer'}
                </p>
              )}
              {!e.answer.confident && e.answer.handOff && (
                <p className="welcome-handoff">
                  {e.answer.handOff.name ?? 'Your contact'} can help:{' '}
                  <a href={`mailto:${e.answer.handOff.email}?subject=${encodeURIComponent(e.question)}`}>
                    {e.answer.handOff.email}
                  </a>
                </p>
              )}
            </div>
          )}
        </div>
      ))}
      <form
        className="row welcome-ask-form"
        onSubmit={(ev) => {
          ev.preventDefault()
          void ask(question)
        }}
      >
        <input
          className="input"
          value={question}
          maxLength={1000}
          placeholder="e.g. What should I bring on my first day?"
          aria-label="Your question"
          onChange={(ev) => setQuestion(ev.target.value)}
        />
        <Button type="submit" disabled={busy || !question.trim()}>
          Ask
        </Button>
      </form>
      {welcome.contact && (
        <p className="muted">
          Prefer a person? Your contact is {welcome.contact.name ?? welcome.contact.email} (
          <a href={`mailto:${welcome.contact.email}`}>{welcome.contact.email}</a>).
        </p>
      )}
    </Card>
  )
}
