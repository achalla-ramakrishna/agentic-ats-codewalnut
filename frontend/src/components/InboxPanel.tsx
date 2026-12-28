import { useCallback, useEffect, useState } from 'react'
import { autopilotConnectUrl, getInbox, readInboxNow, type InboxItem } from '../api/autopilot'
import { Button } from './ui'
import './InboxPanel.css'

const KIND: Record<InboxItem['kind'], string> = {
  RESUME: '📄 Résumé',
  CANDIDATE_REPLY: '📧 Candidate',
  MEETING_RECAP: '🎥 Recap',
  NEW_HIRE_REPLY: '👋 New hire',
  OTHER: '· Other',
}

/** PIPE-50: what the Autopilot read from its inbox, and a way to allow it. */
export function InboxPanel({ returnTo }: { returnTo: string }) {
  const [canRead, setCanRead] = useState<boolean | null>(null)
  const [items, setItems] = useState<InboxItem[]>([])
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [showOther, setShowOther] = useState(false)

  const load = useCallback(() => {
    getInbox()
      .then((r) => {
        setCanRead(r.canRead)
        setItems(r.items)
      })
      .catch(() => setCanRead(null))
  }, [])
  useEffect(load, [load])

  if (canRead === null) return null
  const shown = items.filter((i) => showOther || i.kind !== 'OTHER')
  return (
    <div className="stack" style={{ gap: 8 }}>
      <h3 style={{ margin: 0 }}>📥 Reads its inbox</h3>
      {canRead ? (
        <>
          <p className="muted" style={{ margin: 0 }}>
            Every hour from 9:30 am to 6:30 pm, and whenever someone on the hiring team opens the app, it reads new email: candidate replies become notes
            (asking for more time extends their link by 2 days, once, where the Autopilot is on), coding assignments sent and handed in
            by email are recorded, Fathom and Google Meet recaps are saved on the right candidate or new hire, and emailed CVs are imported into the opening their
            subject names. Wanting to withdraw or reschedule is flagged for you, never acted on.
          </p>
          <div className="row" style={{ gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
            <Button
              size="sm"
              variant="secondary"
              disabled={busy}
              onClick={() => {
                setBusy(true)
                void readInboxNow()
                  .then((r) => setMessage(r.message))
                  .catch((e: Error) => setMessage(e.message))
                  .finally(() => {
                    setBusy(false)
                    load()
                  })
              }}
            >
              Read the inbox now
            </Button>
            <label className="row" style={{ gap: 4 }}>
              <input type="checkbox" checked={showOther} onChange={(e) => setShowOther(e.target.checked)} /> Show emails it left alone
            </label>
          </div>
          {message && <div className="alert alert-info">{message}</div>}
          {shown.length === 0 ? (
            <p className="muted">Nothing read yet.</p>
          ) : (
            <ul className="inbox-list">
              {shown.map((i, n) => (
                <li key={`${i.at}-${n}`}>
                  <span className="inbox-kind">{KIND[i.kind]}</span>{' '}
                  <strong>{i.subject ?? '(no subject)'}</strong> <span className="muted">from {i.from}</span>
                  <div className="muted">{i.outcome}</div>
                </li>
              ))}
            </ul>
          )}
        </>
      ) : (
        <p className="muted" style={{ margin: 0 }}>
          Off. To let it read replies, meeting recaps and emailed CVs,{' '}
          <a href={autopilotConnectUrl(returnTo, true)}>connect the account again with inbox reading</a>. Google asks for “Read your email”;
          it only acts on emails from candidates, new hires, recaps and CVs.
        </p>
      )}
    </div>
  )
}
