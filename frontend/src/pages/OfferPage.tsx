import { useEffect, useState, type ReactNode } from 'react'
import { Link, useParams } from 'react-router-dom'
import { ApiError } from '../api/client'
import { connectGoogleUrl } from '../api/interviews'
import {
  answerOffer,
  approveOffer,
  changeOffer,
  getOffer,
  offerDay,
  rupees,
  sendBackOffer,
  sendOffer,
  submitOffer,
  withdrawOffer,
  type OfferView,
} from '../api/offers'
import { useMe } from '../auth/AuthContext'
import { HrRoundFacts, OfferForm } from '../components/OfferForm'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import { useOnboardingUrl } from '../components/useOnboardingUrl'
import '../components/tracker.css'

const at = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' }) : ''

type Asking = 'send-back' | 'withdraw' | 'accepted' | 'declined' | null

const QUESTIONS: Record<Exclude<Asking, null>, { label: string; button: string; required: boolean }> = {
  'send-back': { label: 'What should HR change? (required)', button: 'Send back to HR', required: true },
  withdraw: { label: 'Why is the offer withdrawn? (required)', button: 'Withdraw the offer', required: true },
  accepted: { label: 'What did they say? (optional)', button: 'Save: they accepted', required: false },
  declined: { label: 'Why did they decline? (optional)', button: 'Save: they declined', required: false },
}

/** OFR-10…OFR-15: one offer: its figures, where it stands, and the next step for whoever opens it. */
export function OfferPage() {
  const { id = '' } = useParams()
  const me = useMe()
  const [v, setV] = useState<OfferView | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [needsGoogle, setNeedsGoogle] = useState(false)
  const [busy, setBusy] = useState(false)
  const [editing, setEditing] = useState(false)
  const [asking, setAsking] = useState<Asking>(null)
  const [text, setText] = useState('')

  useEffect(() => {
    getOffer(id)
      .then(setV)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not open the offer'))
  }, [id])

  async function run(step: () => Promise<OfferView>) {
    setBusy(true)
    setError(null)
    setNeedsGoogle(false)
    try {
      setV(await step())
      setAsking(null)
      setText('')
    } catch (e) {
      setNeedsGoogle(e instanceof ApiError && e.status === 428)
      setError(e instanceof Error ? e.message : 'That did not work')
    } finally {
      setBusy(false)
    }
  }

  const problem = error && (
    <div role="alert" className="alert alert-error">
      {error} {needsGoogle && <a href={connectGoogleUrl(`/offers/${id}`)}>Connect Google</a>}
    </div>
  )
  if (!v) return problem || <p className="muted">Loading…</p>
  const { offer } = v
  const canOpenList = me.navigation.some((n) => n.key === 'offers')

  function answer(kind: Exclude<Asking, null>) {
    const reason = text.trim()
    if (QUESTIONS[kind].required && !reason) {
      setError('Write a reason first.')
      return
    }
    void run(() =>
      kind === 'send-back' ? sendBackOffer(id, reason) : kind === 'withdraw' ? withdrawOffer(id, reason) : answerOffer(id, kind === 'accepted', reason),
    )
  }
  const ask = (kind: Exclude<Asking, null>, label: string) => (
    <Button variant="secondary" disabled={busy} onClick={() => setAsking(kind)}>
      {label}
    </Button>
  )

  return (
    <div className="stack">
      <PageHeader
        title={`Offer: ${offer.candidateName}`}
        description={`${offer.openingTitle}${v.clientName ? ` · ${v.clientName}` : ''}`}
        actions={
          canOpenList ? (
            <Link className="btn btn-secondary" to="/offers">
              All offers
            </Link>
          ) : undefined
        }
      />
      {problem}
      {v.notice && <div className="alert alert-info">{v.notice}</div>}
      {offer.status === 'SENT_BACK' && v.decisionNote && (
        <div className="alert alert-info">
          <strong>{v.decidedBy} sent it back:</strong> {v.decisionNote}
        </div>
      )}
      <Card>
        <div className="stack" style={{ gap: 14 }}>
          <div className="row" style={{ justifyContent: 'space-between', flexWrap: 'wrap' }}>
            <h2 style={{ margin: 0, fontSize: 18 }}>{v.jobTitle}</h2>
            <Badge tone={offer.overdue || offer.status === 'SENT_BACK' || offer.status === 'DECLINED' ? 'danger' : 'primary'}>{offer.statusLabel}</Badge>
          </div>
          {editing ? (
            <OfferForm
              start={{ ...v, joiningDate: offer.joiningDate, replyBy: offer.replyBy, noteForFinance: v.noteForFinance ?? '' }}
              hr={v.hr}
              saveLabel="Save changes"
              onCancel={() => setEditing(false)}
              onSave={async (input) => {
                setV(await changeOffer(id, input))
                setEditing(false)
              }}
            />
          ) : (
            <>
              <dl className="facts">
                <Fact label="Fixed pay a year">{rupees(v.fixedPay)}</Fact>
                {v.variablePay > 0 && <Fact label="Variable pay a year">{rupees(v.variablePay)}</Fact>}
                {v.variablePay > 0 && <Fact label="Total a year">{rupees(v.fixedPay + v.variablePay)}</Fact>}
                {v.joiningBonus > 0 && <Fact label="Joining bonus, once">{rupees(v.joiningBonus)}</Fact>}
                <Fact label="Joining date">{offerDay(offer.joiningDate)}</Fact>
                <Fact label="Reply by">{offerDay(offer.replyBy)}</Fact>
              </dl>
              <HrRoundFacts hr={v.hr} />
              {v.noteForFinance && (
                <div>
                  <strong>Note for Finance:</strong> {v.noteForFinance}
                </div>
              )}
            </>
          )}
        </div>
      </Card>

      {!editing && v.canSend && (
        <Card>
          <div className="stack" style={{ gap: 10 }}>
            <h2 style={{ margin: 0, fontSize: 18 }}>Send it to {offer.candidateName}</h2>
            <strong>{v.emailSubject}</strong>
            <div className="offer-email">{v.emailBody}</div>
            <div className="row" style={{ flexWrap: 'wrap' }}>
              <Button disabled={busy} onClick={() => void run(() => sendOffer(id, true))}>
                Email the offer
              </Button>
              <Button variant="secondary" disabled={busy} onClick={() => void run(() => sendOffer(id, false))}>
                I sent it another way
              </Button>
            </div>
            <span className="muted" style={{ fontSize: 13 }}>
              The email goes from your Gmail. Either way the candidate moves to Offer sent.
            </span>
          </div>
        </Card>
      )}

      {!editing && (
        <div className="stack" style={{ gap: 10 }}>
          {asking ? (
            <Card>
              <label className="field">
                {QUESTIONS[asking].label}
                <textarea className="textarea form-text" maxLength={2000} value={text} onChange={(e) => setText(e.target.value)} />
              </label>
              <div className="row" style={{ marginTop: 10 }}>
                <Button disabled={busy} onClick={() => answer(asking)}>
                  {QUESTIONS[asking].button}
                </Button>
                <Button variant="ghost" onClick={() => setAsking(null)}>
                  Cancel
                </Button>
              </div>
            </Card>
          ) : (
            <div className="row" style={{ flexWrap: 'wrap' }}>
              {(offer.status === 'DRAFT' || offer.status === 'SENT_BACK') && v.canEdit && (
                <Button disabled={busy} onClick={() => void run(() => submitOffer(id))}>
                  Send to Finance
                </Button>
              )}
              {offer.canDecide && v.submittedAt && (
                <Button disabled={busy} onClick={() => void run(() => approveOffer(id, v.submittedAt!))}>
                  Approve
                </Button>
              )}
              {offer.canDecide && ask('send-back', 'Send back')}
              {v.canAnswer && ask('accepted', 'They accepted')}
              {v.canAnswer && ask('declined', 'They declined')}
              {v.canEdit && (
                <Button variant="secondary" disabled={busy} onClick={() => setEditing(true)}>
                  Change the offer
                </Button>
              )}
              {v.canWithdraw && ask('withdraw', 'Withdraw')}
            </div>
          )}
          {v.ownOffer && <p className="muted" style={{ margin: 0 }}>You made this offer, so someone else has to approve it.</p>}
          {offer.status === 'APPROVED' && v.canEdit && (
            <p className="muted" style={{ margin: 0 }}>Changing the offer sends it to Finance again.</p>
          )}
        </div>
      )}

      <Card>
        <h2 className="list-title">What happened</h2>
        <ul className="timeline">
          <li>Made by {v.madeBy}</li>
          {v.submittedAt && <li>Sent to Finance {at(v.submittedAt)}</li>}
          {v.decidedAt && (
            <li>
              {offer.status === 'SENT_BACK' ? 'Sent back' : 'Approved'} by {v.decidedBy} {at(v.decidedAt)}
            </li>
          )}
          {v.sentAt && (
            <li>
              Sent to the candidate by {v.sentBy} {at(v.sentAt)}
            </li>
          )}
          {v.answeredAt && (
            <li>
              {offer.statusLabel} {at(v.answeredAt)}
              {v.answerNote && <div>{v.answerNote}</div>}
            </li>
          )}
        </ul>
        {offer.status === 'ACCEPTED' && (
          <p style={{ marginBottom: 0 }}>
            Next: onboarding. {me.capabilities.includes('MANAGE_OFFERS') && <StartOnboarding />}
          </p>
        )}
      </Card>
    </div>
  )
}

/** HR starts the onboarding in its own app (ADR-0059). */
function StartOnboarding() {
  const url = useOnboardingUrl()
  return url ? <a href={`${url}/onboarding`}>Start it in Onboarding Grove</a> : null
}

function Fact({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{children}</dd>
    </div>
  )
}
