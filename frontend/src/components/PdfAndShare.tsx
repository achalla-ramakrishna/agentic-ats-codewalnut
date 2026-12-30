import { useEffect, useState } from 'react'
import { downloadPdf, getColleagues, shareView, type CandidateView, type Colleagues } from '../api/candidates'
import { connectGoogleUrl } from '../api/interviews'
import { Dialog } from './Dialog'
import { Button } from './ui'

const words = (e: unknown, otherwise: string) => (e instanceof Error ? e.message : otherwise)

/** PIPE-63, PIPE-64: what you are looking at as a PDF, or by email to colleagues who can see candidates themselves. */
export function PdfAndShare({ view, what }: { view: CandidateView; what: string }) {
  const [busy, setBusy] = useState(false)
  const [sharing, setSharing] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function save() {
    setBusy(true)
    setError(null)
    try {
      await downloadPdf(view)
    } catch (e) {
      setError(words(e, 'Could not make the PDF. Please try again.'))
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <Button size="sm" variant="secondary" disabled={busy} onClick={() => void save()}>
        {busy ? 'Making the PDF…' : 'Download PDF'}
      </Button>
      <Button size="sm" variant="secondary" onClick={() => setSharing(true)}>
        Share
      </Button>
      {error && (
        <span role="alert" className="alert alert-error">
          {error}
        </span>
      )}
      {sharing && <ShareDialog view={view} what={what} onClose={() => setSharing(false)} />}
    </>
  )
}

function ShareDialog({ view, what, onClose }: { view: CandidateView; what: string; onClose: () => void }) {
  const [colleagues, setColleagues] = useState<Colleagues | null>(null)
  const [chosen, setChosen] = useState<string[]>([])
  const [busy, setBusy] = useState(false)
  const [done, setDone] = useState<{ sent: string[]; notSent: string[] } | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    getColleagues()
      .then(setColleagues)
      .catch((e: unknown) => setError(words(e, 'Could not load your colleagues')))
  }, [])

  const nameOf = (email: string) => colleagues?.people.find((p) => p.email === email)?.name ?? email

  async function send() {
    setBusy(true)
    setError(null)
    try {
      setDone(await shareView(view, chosen))
    } catch (e) {
      setError(words(e, 'Could not send it. Please try again.'))
    } finally {
      setBusy(false)
    }
  }

  return (
    <Dialog title={`Share ${what}`} onClose={onClose}>
      {done ? (
        <>
          <p className="alert alert-info" role="status">
            Sent to {done.sent.map(nameOf).join(', ')}.
          </p>
          {done.notSent.length > 0 && (
            <p role="alert" className="alert alert-error">
              Not sent to {done.notSent.map(nameOf).join(', ')}. Please try again for them.
            </p>
          )}
        </>
      ) : (
        <>
          <p className="muted" style={{ margin: 0 }}>
            They get the PDF by email from you, with a link that opens the same in ATS Grove. Only colleagues who can see candidates are here.
          </p>
          {!colleagues && !error && <p className="muted">Loading…</p>}
          {colleagues?.people.length === 0 && <p className="muted">Nobody else can see candidates yet.</p>}
          {colleagues && !colleagues.mailConnected && (
            <p className="alert alert-info">
              Your Gmail isn&apos;t connected, so ATS Grove can&apos;t send this yet.{' '}
              <a href={connectGoogleUrl(window.location.pathname + window.location.search)}>Connect Google</a>
            </p>
          )}
          {colleagues && colleagues.people.length > 0 && (
            <fieldset className="share-people">
              <legend>Send to</legend>
              {colleagues.people.map((p) => (
                <label key={p.email}>
                  <input
                    type="checkbox"
                    checked={chosen.includes(p.email)}
                    onChange={(e) => setChosen((c) => (e.target.checked ? [...c, p.email] : c.filter((x) => x !== p.email)))}
                  />{' '}
                  {p.name}
                </label>
              ))}
            </fieldset>
          )}
          <div className="row">
            <Button disabled={busy || chosen.length === 0 || !colleagues?.mailConnected} onClick={() => void send()}>
              {busy ? 'Sending…' : 'Send'}
            </Button>
          </div>
        </>
      )}
      {error && (
        <p role="alert" className="alert alert-error">
          {error}
        </p>
      )}
    </Dialog>
  )
}
