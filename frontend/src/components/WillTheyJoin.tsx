import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { getJoining, saveJoining, type Fact, type Joining, type JoiningPart } from '../api/joining'
import { Button } from './ui'

const PARTS: { key: JoiningPart; label: string; example: string; most: number; pay?: boolean; long?: boolean }[] = [
  { key: 'availableFrom', label: 'Can join from', example: 'Immediately, or a date', most: 200 },
  { key: 'noticePeriod', label: 'Notice period', example: '30 days, can be bought out', most: 200 },
  { key: 'currentPay', label: 'Current salary', example: 'Per year', most: 200, pay: true },
  { key: 'expectedPay', label: 'Expected salary', example: 'Per year', most: 200, pay: true },
  { key: 'otherOffers', label: 'Other offers', example: 'None, or from whom and until when', most: 500, long: true },
  { key: 'goodToKnow', label: 'Good to know', example: 'Why they are leaving, where they want to work', most: 1000, long: true },
]

const day = (at: string) => new Date(at).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', timeZone: 'Asia/Kolkata' })
const message = (e: unknown, otherwise: string) => (e instanceof Error ? e.message : otherwise)
const heard = (fact: Fact) => `From the ${fact.from}${fact.at ? `, ${day(fact.at)}` : ''}`

const partsOf = (joining: Joining) => PARTS.filter((p) => !p.pay || joining.seesPay)

/** Each part with where it was said; the salaries only for whoever may see them. Also on Home (PIPE-78). */
export function JoiningAnswers({ joining }: { joining: Joining }) {
  return (
    <dl>
      {partsOf(joining).map(({ key, label }) => {
        const fact = joining[key]
        return (
          <div key={key}>
            <dt>{label}</dt>
            <dd className={fact ? undefined : 'muted'}>{fact ? fact.text : 'Not known yet'}</dd>
            {fact?.from && <dd className="muted will-they-join-from">{heard(fact)}</dd>}
          </div>
        )
      })}
    </dl>
  )
}

/** CAND-13: what tells us whether this candidate will join, highlighted at the top of their page. */
export function WillTheyJoin({ applicationId, canEdit }: { applicationId: string; canEdit: boolean }) {
  const [joining, setJoining] = useState<Joining | null>(null)
  const [failed, setFailed] = useState<string | null>(null)
  const [draft, setDraft] = useState<Record<JoiningPart, string> | null>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    const latest = await getJoining(applicationId)
    setJoining(latest)
    setFailed(null)
    return latest
  }, [applicationId])
  useEffect(() => {
    load().catch((e: unknown) => setFailed(message(e, 'Could not load this')))
  }, [load])

  /** Reads it again first, so that what a colleague wrote meanwhile isn't lost. */
  async function edit() {
    setBusy(true)
    try {
      const latest = await load()
      const written = (part: JoiningPart) => (latest[part]?.from === null ? latest[part].text : '')
      setDraft(Object.fromEntries(PARTS.map((p) => [p.key, written(p.key)])) as Record<JoiningPart, string>)
    } catch (e) {
      setFailed(message(e, 'Could not load this'))
    } finally {
      setBusy(false)
    }
  }

  async function save(e: FormEvent) {
    e.preventDefault()
    if (!draft) return
    setBusy(true)
    try {
      setJoining(await saveJoining(applicationId, draft))
      setDraft(null)
      setFailed(null)
    } catch (err) {
      setFailed(message(err, 'Could not save this'))
    } finally {
      setBusy(false)
    }
  }

  const shown = joining ? partsOf(joining) : []
  return (
    <section className="will-they-join" aria-labelledby="will-they-join">
      <div className="row" style={{ justifyContent: 'space-between' }}>
        <h2 id="will-they-join">Will they join?</h2>
        {canEdit && joining && !draft && (
          <Button variant="secondary" size="sm" onClick={edit} disabled={busy}>
            {joining.savedAt ? 'Change' : 'Fill in'}
          </Button>
        )}
      </div>
      {failed && (
        <p role="alert" className="alert alert-error">
          {failed}
        </p>
      )}
      {!joining && !failed && <p className="muted">Loading…</p>}
      {joining && !draft && (
        <>
          <JoiningAnswers joining={joining} />
          {joining.savedAt && joining.savedBy && (
            <p className="muted will-they-join-from">
              Written down by {joining.savedBy.split('@')[0]}, {day(joining.savedAt)}
            </p>
          )}
        </>
      )}
      {joining && draft && (
        <form onSubmit={save} aria-label="Will they join?">
          <div className="will-they-join-fields">
            {shown.map(({ key, label, example, most, long }) => {
              const known = joining[key]
              const shared = {
                value: draft[key],
                maxLength: most,
                placeholder: known?.from ? `${known.text} (${known.from})` : example,
                onChange: (e: { target: { value: string } }) => setDraft({ ...draft, [key]: e.target.value }),
              }
              return (
                <label className="field" key={key}>
                  <span>{label}</span>
                  {long ? <textarea className="textarea" rows={2} {...shared} /> : <input className="input" {...shared} />}
                </label>
              )
            })}
          </div>
          <div className="row">
            <Button type="submit" disabled={busy}>
              {busy ? 'Saving…' : 'Save'}
            </Button>
            <Button
              variant="secondary"
              onClick={() => {
                setDraft(null)
                setFailed(null)
              }}
              disabled={busy}
            >
              Cancel
            </Button>
            <span className="muted">Only the hiring team sees the salaries.</span>
          </div>
        </form>
      )}
    </section>
  )
}
