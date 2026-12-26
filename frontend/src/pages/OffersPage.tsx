import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { listOffers, makeOffer, offerDay, type OfferRow, type OfferToMake } from '../api/offers'
import { useMe } from '../auth/AuthContext'
import { OfferForm } from '../components/OfferForm'
import { Badge, Button, Card, PageHeader } from '../components/ui'
import '../components/tracker.css'

/** OFR-10, OFR-11: HR's offers and Finance's approvals, what needs this person first. No pay on this page. */
export function OffersPage() {
  const me = useMe()
  const title = me.navigation.find((n) => n.key === 'offers')?.label ?? 'Offers'
  const [data, setData] = useState<{ toMake: OfferToMake[]; offers: OfferRow[]; canMake: boolean } | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    listOffers()
      .then(setData)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not load the offers'))
  }, [])

  if (error)
    return (
      <div role="alert" className="alert alert-error">
        {error}
      </div>
    )
  if (!data) return <p className="muted">Loading…</p>
  const { toMake, offers, canMake } = data
  const toApprove = offers.filter((o) => o.canDecide)
  const rest = offers.filter((o) => !o.canDecide)
  const forHr = canMake ? rest.filter((o) => o.waitingOn === 'HR' || o.overdue) : []
  const waiting = rest.filter((o) => o.waitingOn && !forHr.includes(o))
  const closed = rest.filter((o) => !o.waitingOn)

  return (
    <div className="stack">
      <PageHeader
        title={title}
        description={
          canMake
            ? 'Make an offer once the HR round is accepted. Finance approves it, then you send it.'
            : 'Every offer needs your approval before HR can send it.'
        }
      />
      {canMake && toMake.length > 0 && (
        <Section title="HR round accepted: make the offer">
          {toMake.map((m) => (
            <ToMakeRow key={m.applicationId} m={m} />
          ))}
        </Section>
      )}
      {(toApprove.length > 0 || !canMake) && (
        <Section title="Waiting for your approval">
          {toApprove.length === 0 && <li className="muted">No offers are waiting for you.</li>}
          {toApprove.map((o) => (
            <Row key={o.id} o={o} action="Review the offer" primary />
          ))}
        </Section>
      )}
      {forHr.length > 0 && (
        <Section title="Waiting for HR">
          {forHr.map((o) => (
            <Row key={o.id} o={o} action="Open" primary />
          ))}
        </Section>
      )}
      {waiting.length > 0 && (
        <Section title="Waiting for someone else">
          {waiting.map((o) => (
            <Row key={o.id} o={o} action="Open" />
          ))}
        </Section>
      )}
      {closed.length > 0 && (
        <Section title="Closed">
          {closed.map((o) => (
            <Row key={o.id} o={o} action="Open" />
          ))}
        </Section>
      )}
      {canMake && toMake.length + offers.length === 0 && (
        <Card>
          <p className="muted" style={{ margin: 0 }}>
            No offers yet. A candidate appears here once their HR round is accepted.
          </p>
        </Card>
      )}
    </div>
  )
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <Card>
      <h2 className="list-title">{title}</h2>
      <ul className="list-rows" aria-label={title}>
        {children}
      </ul>
    </Card>
  )
}

function Row({ o, action, primary }: { o: OfferRow; action: string; primary?: boolean }) {
  return (
    <li className="list-row">
      <div>
        <strong>{o.candidateName}</strong>
        <div className="muted">
          {o.openingTitle} · joins {offerDay(o.joiningDate)} · reply by {offerDay(o.replyBy)}
        </div>
      </div>
      <div className="row">
        <Badge tone={o.status === 'SENT_BACK' || o.status === 'DECLINED' || o.overdue ? 'danger' : o.status === 'ACCEPTED' ? 'primary' : 'neutral'}>
          {o.statusLabel}
        </Badge>
        <Link className={`btn btn-sm btn-${primary ? 'primary' : 'secondary'}`} to={`/offers/${o.id}`}>
          {action}
        </Link>
      </div>
    </li>
  )
}

function ToMakeRow({ m }: { m: OfferToMake }) {
  const [open, setOpen] = useState(false)
  const navigate = useNavigate()
  return (
    <li className="list-row">
      <div>
        <strong>{m.candidateName}</strong>
        <div className="muted">{m.openingTitle}</div>
      </div>
      <div className="row">
        {m.hrInterviewId && (
          <Link className="btn btn-sm btn-secondary" to={`/interviews/${m.hrInterviewId}/feedback`}>
            HR round
          </Link>
        )}
        {!open && (
          <Button size="sm" onClick={() => setOpen(true)}>
            Make the offer
          </Button>
        )}
      </div>
      {open && (
        <OfferForm
          start={{ jobTitle: m.openingTitle }}
          hr={m.hr}
          saveLabel="Save the offer"
          onCancel={() => setOpen(false)}
          onSave={async (input) => {
            const made = await makeOffer(m.applicationId, input)
            navigate(`/offers/${made.offer.id}`)
          }}
        />
      )}
    </li>
  )
}
