import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { findCandidates, type FoundCandidate } from '../api/candidates'
import {
  addReader, addToUpdate, changeReader, getDailyUpdates, notFromAgency, removeReader, saveUpdate, sendUpdate, startUpdateAgain,
  type DailyUpdate, type DailyUpdates as Updates, type Reader, type ReaderInput, type UpdateRow, type UpdateText,
} from '../api/dailyUpdates'
import { connectGoogleUrl } from '../api/interviews'
import { Dialog } from './Dialog'
import { Button } from './ui'

const words = (e: unknown, otherwise: string) => (e instanceof Error ? e.message : otherwise)
const time = (at: string) => new Date(at).toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit', timeZone: 'Asia/Kolkata' })
const who = (email: string | null) => email?.split('@')[0] ?? ''

/**
 * PIPE-68: the updates by email, made from the progress of the day. Change one, look at the email, then send it from your own Gmail.
 * Nothing goes out before "Send". onSent: notes may have been added to the candidates' records.
 */
export function DailyUpdates({ onClose, onSent }: { onClose: () => void; onSent: (message: string) => void }) {
  const [all, setAll] = useState<Updates | null>(null)
  const [chosen, setChosen] = useState<string | null>(null)
  /** What was changed and not saved yet, by reader. */
  const [changed, setChanged] = useState<Record<string, UpdateText>>({})
  const [form, setForm] = useState<'NEW' | 'CHANGE' | null>(null)
  const [looking, setLooking] = useState(false)
  const [leaving, setLeaving] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(
    () =>
      getDailyUpdates()
        .then(setAll)
        .catch((e: unknown) => setError(words(e, 'Could not load the updates'))),
    [],
  )
  useEffect(() => {
    void load()
  }, [load])

  const update = all?.updates.find((u) => u.recipient.id === chosen) ?? all?.updates[0] ?? null
  const reader = update?.recipient ?? null
  const text: UpdateText | null = update && (changed[update.recipient.id] ?? update)
  const unsaved = Object.keys(changed).filter((id) => all?.updates.some((u) => u.recipient.id === id))

  const forget = (id: string) => setChanged((c) => Object.fromEntries(Object.entries(c).filter(([k]) => k !== id)))
  const put = (u: DailyUpdate) => setAll((a) => a && { ...a, updates: a.updates.map((x) => (x.recipient.id === u.recipient.id ? u : x)) })

  function change(part: Partial<UpdateText>) {
    if (reader && text) setChanged((c) => ({ ...c, [reader.id]: { ...text, ...part } }))
  }

  async function run(what: () => Promise<void>, otherwise: string) {
    setBusy(true)
    setError(null)
    try {
      await what()
    } catch (e) {
      setError(words(e, otherwise))
    } finally {
      setBusy(false)
    }
  }

  const save = (thenLook: boolean) =>
    run(async () => {
      put(await saveUpdate(reader!.id, text!))
      forget(reader!.id)
      setLooking(thenLook)
    }, 'Could not save this update')

  const send = () =>
    run(async () => {
      put(await sendUpdate(reader!.id, update!.revision))
      onSent(`The update went to ${reader!.name}.`)
    }, 'Could not send it. Please try again.')

  const again = () =>
    run(async () => {
      if (update!.revision > 0) await startUpdateAgain(reader!.id)
      forget(reader!.id)
      await load()
    }, 'Could not make it again')

  function choose(id: string) {
    setChosen(id)
    setLooking(false)
    setForm(null)
    setError(null)
  }

  const saveAndClose = () =>
    run(async () => {
      for (const id of unsaved) {
        setChosen(id)
        put(await saveUpdate(id, changed[id]))
        forget(id)
      }
      onClose()
    }, 'Could not save this update')

  const close = useCallback(() => (unsaved.length ? setLeaving(true) : onClose()), [unsaved.length, onClose])
  const nobody = all && all.updates.length === 0

  return (
    <Dialog title="Daily updates by email" onClose={close} wide>
      {!all && !error && <p className="muted">Loading…</p>}
      {all && (
        <>
          <p className="muted" style={{ margin: 0 }}>
            Made from the progress of the day. Nothing is sent before you press Send.
          </p>
          <div className="row" role="group" aria-label="Who gets an update">
            {all.updates.map((u) => (
              <button
                key={u.recipient.id}
                type="button"
                className={`chip${!form && u.recipient.id === reader?.id ? ' chip-on' : ''}`}
                aria-pressed={!form && u.recipient.id === reader?.id}
                onClick={() => choose(u.recipient.id)}
              >
                {u.recipient.name}
                {u.sentAt ? ` · sent ${time(u.sentAt)}` : ''}
              </button>
            ))}
            {all.mayManage && !nobody && (
              <Button size="sm" variant="ghost" onClick={() => setForm('NEW')}>
                Add someone
              </Button>
            )}
          </div>
          {nobody && !all.mayManage && <p>Nobody gets an update yet. Ask an admin to add someone.</p>}
        </>
      )}
      {leaving && (
        <div role="alert" className="alert alert-info stack" style={{ gap: 8 }}>
          <span>You changed something and didn&apos;t save it.</span>
          <div className="row">
            <Button size="sm" disabled={busy} onClick={() => void saveAndClose()}>
              Save and close
            </Button>
            <Button size="sm" variant="secondary" onClick={onClose}>
              Close without saving
            </Button>
          </div>
        </div>
      )}
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {all?.mayManage && (form || nobody) ? (
        <ReaderForm
          key={form === 'CHANGE' ? reader?.id : 'new'}
          reader={form === 'CHANGE' ? reader : null}
          onCancel={nobody ? undefined : () => setForm(null)}
          onDone={async (id) => {
            await load()
            choose(id ?? '')
          }}
        />
      ) : (
        update &&
        text &&
        reader && (
          <>
            <p style={{ margin: 0 }}>
              To {reader.name} ({reader.email}){reader.cc.length > 0 && <>, copy to {reader.cc.join(', ')}</>}.{' '}
              <span className="muted">{reader.everyone ? 'Hears about everyone.' : 'Hears only about the candidates they sent.'}</span>{' '}
              {all?.mayManage && (
                <Button size="sm" variant="ghost" onClick={() => setForm('CHANGE')} aria-label={`Change who gets it: ${reader.name}`}>
                  Change
                </Button>
              )}
            </p>
            {update.sentAt || looking ? (
              <Email update={update} mailConnected={all?.mailConnected ?? false} busy={busy} onSend={() => void send()} onBack={() => setLooking(false)} />
            ) : (
              <Editor
                key={reader.id}
                reader={reader}
                text={text}
                change={change}
                busy={busy}
                saved={update.savedAt && !changed[reader.id] ? `Saved at ${time(update.savedAt)} by ${who(update.savedBy)}.` : null}
                onLook={() => void save(true)}
                onSave={() => void save(false)}
                onAgain={update.revision > 0 || changed[reader.id] ? () => void again() : undefined}
              />
            )}
          </>
        )
      )}
    </Dialog>
  )
}

/** The email exactly as it goes out; nothing in it can run. */
function Email({ update: u, mailConnected, busy, onSend, onBack }: { update: DailyUpdate; mailConnected: boolean; busy: boolean; onSend: () => void; onBack: () => void }) {
  return (
    <>
      {u.sentAt && (
        <p role="status" className="alert alert-info">
          Sent at {time(u.sentAt)} by {who(u.sentBy)}.
        </p>
      )}
      <p style={{ margin: 0 }}>
        Subject: <strong>{u.subject}</strong>
      </p>
      <iframe className="update-email" title={`The email to ${u.recipient.name}`} sandbox="" srcDoc={u.html ?? ''} />
      {!u.sentAt && (
        <>
          {!mailConnected && (
            <p className="alert alert-info">
              Your Gmail isn&apos;t connected, so ATS Grove can&apos;t send this yet. <a href={connectGoogleUrl('/')}>Connect Google</a>
            </p>
          )}
          <div className="row">
            <Button disabled={busy || !mailConnected || u.rows.length === 0} onClick={onSend}>
              {busy ? 'Sending…' : `Approve and send to ${u.recipient.name}`}
            </Button>
            <Button variant="secondary" disabled={busy} onClick={onBack}>
              Change it
            </Button>
          </div>
        </>
      )}
    </>
  )
}

const FIELDS = [
  { key: 'status', label: 'Status', max: 300 },
  { key: 'next', label: 'What next', max: 600 },
  { key: 'notes', label: 'Notes', max: 2000 },
] as const

function Editor({
  reader, text, change, busy, saved, onLook, onSave, onAgain,
}: {
  reader: Reader
  text: UpdateText
  change: (part: Partial<UpdateText>) => void
  busy: boolean
  saved: string | null
  onLook: () => void
  onSave: () => void
  onAgain?: () => void
}) {
  const [error, setError] = useState<string | null>(null)
  const without = (id: string) => change({ rows: text.rows.filter((r) => r.applicationId !== id) })

  async function notTheirs(row: UpdateRow) {
    setError(null)
    try {
      await notFromAgency(reader.id, row.applicationId)
      without(row.applicationId)
    } catch (e) {
      setError(words(e, 'Could not save this'))
    }
  }

  return (
    <form
      className="stack"
      onSubmit={(e) => {
        e.preventDefault()
        onLook()
      }}
    >
      <label className="field">
        Subject
        <input className="input" required maxLength={200} value={text.subject} onChange={(e) => change({ subject: e.target.value })} />
      </label>
      <label className="field">
        Opening
        <textarea className="textarea form-text update-text" rows={2} maxLength={2000} value={text.intro} onChange={(e) => change({ intro: e.target.value })} />
      </label>
      {text.rows.length === 0 ? (
        <p className="muted" style={{ margin: 0 }}>
          {reader.everyone ? 'Nothing happened today yet.' : `No candidate is marked as sent by ${reader.name}. Find each one below and add them; it is remembered.`}
        </p>
      ) : (
        <ol className="update-rows" aria-label="Candidates in this update">
          {text.rows.map((r, i) => (
            <li key={r.applicationId} className="update-row">
              <div className="update-who">
                <strong>
                  {i + 1}. {r.name}
                </strong>
                {r.phone && <div className="muted">{r.phone}</div>}
                <div className="row" style={{ gap: 0 }}>
                  <Button size="sm" type="button" variant="ghost" onClick={() => without(r.applicationId)} aria-label={`Leave out: ${r.name}`}>
                    Leave out
                  </Button>
                  {!reader.everyone && (
                    <Button size="sm" type="button" variant="ghost" onClick={() => void notTheirs(r)} aria-label={`Not theirs: ${r.name}`}>
                      Not theirs
                    </Button>
                  )}
                </div>
              </div>
              {FIELDS.map((f) => (
                <label key={f.key} className="field">
                  {f.label}
                  <textarea
                    className="textarea form-text update-text"
                    rows={2}
                    maxLength={f.max}
                    aria-label={`${f.label}: ${r.name}`}
                    value={r[f.key]}
                    onChange={(e) => change({ rows: text.rows.map((x) => (x === r ? { ...x, [f.key]: e.target.value } : x)) })}
                  />
                </label>
              ))}
            </li>
          ))}
        </ol>
      )}
      <AddCandidate reader={reader} there={text.rows} onAdd={(row) => change({ rows: [...text.rows, row] })} />
      <label className="field">
        Closing
        <textarea className="textarea form-text update-text" rows={2} maxLength={2000} value={text.closing} onChange={(e) => change({ closing: e.target.value })} />
      </label>
      {reader.everyone && <p className="muted" style={{ margin: 0 }}>What you add to a candidate&apos;s notes here is also saved on their record when you send it.</p>}
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div className="row">
        <Button type="submit" disabled={busy || text.rows.length === 0}>
          See the email
        </Button>
        <Button type="button" variant="secondary" disabled={busy} onClick={onSave}>
          Save for later
        </Button>
        {onAgain && (
          <Button type="button" variant="ghost" disabled={busy} onClick={onAgain}>
            Make it again from the tracker
          </Button>
        )}
        {saved && <span className="muted">{saved}</span>}
      </div>
    </form>
  )
}

/** Not a form of its own, as it is inside one: Enter searches. */
function AddCandidate({ reader, there, onAdd }: { reader: Reader; there: UpdateRow[]; onAdd: (row: UpdateRow) => void }) {
  const [q, setQ] = useState('')
  const [found, setFound] = useState<FoundCandidate[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  async function find() {
    if (q.trim().length < 2) return
    setError(null)
    try {
      const list = await findCandidates({ q: q.trim(), jobId: '', step: '', waitingOn: '', status: 'ANY', minScore: '', quietDays: '' }, 0)
      setFound(list.rows.filter((r) => !there.some((t) => t.applicationId === r.applicationId)).slice(0, 8))
    } catch (e) {
      setError(words(e, 'Could not search'))
    }
  }

  async function add(id: string) {
    setError(null)
    try {
      onAdd(await addToUpdate(reader.id, id))
      setQ('')
      setFound(null)
    } catch (e) {
      setError(words(e, 'Could not add them'))
    }
  }

  return (
    <div className="stack" style={{ gap: 8 }}>
      <div className="row">
        <input
          className="input"
          style={{ maxWidth: 280 }}
          aria-label="Find a candidate to add"
          placeholder="Add a candidate: name"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter') {
              e.preventDefault()
              void find()
            }
          }}
        />
        <Button size="sm" type="button" variant="secondary" onClick={() => void find()}>
          Find
        </Button>
      </div>
      {found?.length === 0 && <p className="muted" style={{ margin: 0 }}>Nobody else found with this name.</p>}
      {found && found.length > 0 && (
        <ul className="list-rows" aria-label="Found candidates">
          {found.map((f) => (
            <li key={f.applicationId} className="list-row">
              <span>
                <strong>{f.name}</strong> <span className="muted">· {f.jobTitle}</span>
              </span>
              <Button size="sm" type="button" variant="secondary" onClick={() => void add(f.applicationId)} aria-label={`Add ${f.name}, ${f.jobTitle}`}>
                Add
              </Button>
            </li>
          ))}
        </ul>
      )}
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
    </div>
  )
}

/** Admins only: who gets an update, who is copied, and which candidates they hear about. */
function ReaderForm({ reader, onCancel, onDone }: { reader: Reader | null; onCancel?: () => void; onDone: (id: string | null) => Promise<void> }) {
  const [name, setName] = useState(reader?.name ?? '')
  const [email, setEmail] = useState(reader?.email ?? '')
  const [cc, setCc] = useState(reader?.cc.join(', ') ?? '')
  const [everyone, setEveryone] = useState(reader?.everyone ?? false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function run(what: () => Promise<string | null>) {
    setBusy(true)
    setError(null)
    try {
      await onDone(await what())
    } catch (e) {
      setError(words(e, 'Could not save this'))
    } finally {
      setBusy(false)
    }
  }

  function save(e: FormEvent) {
    e.preventDefault()
    const input: ReaderInput = { name: name.trim(), email: email.trim(), cc: cc.split(/[,;\s]+/).filter(Boolean), everyone }
    void run(async () => (reader ? await changeReader(reader.id, input) : await addReader(input)).id)
  }

  return (
    <form className="stack" aria-label={reader ? `Change ${reader.name}` : 'Add someone who gets an update'} onSubmit={save}>
      <label className="field">
        Name
        <input className="input" required maxLength={100} value={name} onChange={(e) => setName(e.target.value)} />
      </label>
      <label className="field">
        Email
        <input className="input" type="email" required maxLength={254} value={email} onChange={(e) => setEmail(e.target.value)} />
      </label>
      <label className="field">
        Copy to (optional, with a comma between them)
        <input className="input" maxLength={2000} value={cc} onChange={(e) => setCc(e.target.value)} />
      </label>
      {!reader && (
        <fieldset className="plain-fieldset stack" style={{ gap: 6 }}>
          <legend>Which candidates do they hear about?</legend>
          <label>
            <input type="radio" name="hears" checked={!everyone} onChange={() => setEveryone(false)} /> Only the candidates they sent us (an agency)
          </label>
          <label>
            <input type="radio" name="hears" checked={everyone} onChange={() => setEveryone(true)} /> Everyone (a colleague who can see candidates)
          </label>
        </fieldset>
      )}
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <div className="row">
        <Button type="submit" disabled={busy}>
          Save
        </Button>
        {onCancel && (
          <Button type="button" variant="secondary" onClick={onCancel}>
            Cancel
          </Button>
        )}
        {reader && (
          <Button type="button" variant="ghost" disabled={busy} onClick={() => void run(async () => (await removeReader(reader.id), null))}>
            Stop sending to {reader.name}
          </Button>
        )}
      </div>
    </form>
  )
}
