import { useState } from 'react'
import { movePacket, reopenPacket, type MoveCode, type Packet } from '../api/onboarding'
import { useCan } from '../auth/AuthContext'
import { Dialog } from './Dialog'
import { Button } from './ui'

const day = (iso: string) => new Date(iso).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' })
const time = (iso: string) => new Date(iso).toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' })

/**
 * ONB-48, admins only: opens Onboarding Grove with the packet ready to bring in. Without its address, a one-time code to
 * enter there.
 */
export function MovePacketButton({ packet, onClosed }: { packet: Packet; onClosed: () => void }) {
  const allowed = useCan('SIGN_OFF_ONBOARDING')
  const [move, setMove] = useState<MoveCode | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [copied, setCopied] = useState(false)
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  if (!allowed) return null

  async function start() {
    setBusy(true)
    setMove(null)
    setError(null)
    setCopied(false)
    try {
      const next = await movePacket(packet.summary.id)
      if (next.link) {
        window.open(next.link, '_self')
      } else {
        setMove(next)
        setOpen(true)
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not get a code')
      setOpen(true)
    } finally {
      setBusy(false)
    }
  }

  function close() {
    setOpen(false)
    onClosed() // shows the packet as moved when it arrived there meanwhile
  }

  return (
    <>
      <Button variant="secondary" disabled={busy} onClick={() => void start()}>
        Move to Onboarding Grove
      </Button>
      {open && (
        <Dialog title={`Move ${packet.summary.newHireName}’s packet`} onClose={close}>
          {error && (
            <div role="alert" className="alert alert-error">
              {error}
            </div>
          )}
          {move && (
            <>
              <ol style={{ margin: 0, paddingLeft: 20 }}>
                <li>Copy this code. It works once, until {time(move.expiresAt)}.</li>
                <li>In Onboarding Grove, open Packets and click Bring in from the ATS.</li>
                <li>Paste the code, check the preview and bring the packet in.</li>
              </ol>
              <div className="row" style={{ flexWrap: 'wrap' }}>
                <code aria-label="Move code" style={{ overflowWrap: 'anywhere' }}>
                  {move.code}
                </code>
                <Button
                  size="sm"
                  onClick={() => void navigator.clipboard.writeText(move.code).then(() => setCopied(true), () => setCopied(false))}
                >
                  {copied ? 'Copied' : 'Copy code'}
                </Button>
              </div>
              <p className="muted">
                Only give the code to another admin: it opens the whole packet. Once the packet has arrived, the copy here
                is locked and links to the new one. Nobody is emailed.
              </p>
            </>
          )}
        </Dialog>
      )}
    </>
  )
}

/** The packet is worked on in Onboarding Grove now; the copy here is only to look things up. */
export function MovedNotice({ packet, onReopened, onError }: { packet: Packet; onReopened: () => void; onError: (m: string) => void }) {
  const allowed = useCan('SIGN_OFF_ONBOARDING')
  if (!packet.moved) return null

  async function reopen() {
    if (!window.confirm('Work on this copy again? The packet in Onboarding Grove stays too, so changes there won’t show here.')) return
    try {
      await reopenPacket(packet.summary.id)
      onReopened()
    } catch (e) {
      onError(e instanceof Error ? e.message : 'Could not reopen this copy')
    }
  }

  return (
    <div role="status" className="alert alert-info row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
      <span>
        This packet moved to Onboarding Grove on {day(packet.moved.at)}. The copy here is locked and
        sends nothing.
      </span>
      <span className="row">
        <a className="btn btn-primary btn-sm" href={packet.moved.link}>
          Open it there
        </a>
        {allowed && (
          <Button size="sm" variant="ghost" onClick={() => void reopen()}>
            Use this copy again
          </Button>
        )}
      </span>
    </div>
  )
}
