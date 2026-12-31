import { useEffect, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { askAts, getAskStatus, getConversation, type Conversation } from '../api/ask'
import type { ProgressPerson } from '../api/tracker'
import { AnswerCard } from './AnswerCard'
import { SCOUT } from './scoutName'
import { Button, Card } from './ui'

const TRY = ['Who should I call first?', "Remind everyone who hasn't taken their AI interview", 'Who is waiting for an answer from us?']

const doneIn = (c: Conversation | null) => c?.messages.flatMap((m) => m.actions ?? []).filter((a) => a.status === 'DONE').length ?? 0

/** "You: book the interview" as Scout says it. */
function todo(p: ProgressPerson) {
  const text = (p.next[0] ?? '').replace(/^You: /, '')
  return text && `${text[0].toUpperCase()}${text.slice(1)}.`
}

function hello() {
  const hour = new Date().getHours()
  return hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening'
}

/**
 * ASK-11: Scout at the top of Home. It says who to start with, answers, and prepares what it is told to do; every step waits for a click.
 * needs: who needs the hiring team today, the closest to an offer first; null while that loads. The answer stays in the address, so it is
 * still there after connecting Google. onDone: something was done, so the rest of Home can catch up.
 */
export function ScoutBox({ name, needs, onDone }: { name: string | null; needs: ProgressPerson[] | null; onDone: () => void }) {
  const [params, setParams] = useSearchParams()
  const chatId = params.get('scout')
  const [on, setOn] = useState<boolean | null>(null)
  const [typed, setTyped] = useState('')
  const [asking, setAsking] = useState(false)
  const [chat, setChat] = useState<Conversation | null>(null)
  const [error, setError] = useState<string | null>(null)
  const first = needs?.[0]

  useEffect(() => {
    getAskStatus()
      .then((s) => setOn(s.available))
      .catch(() => setOn(false))
  }, [])

  useEffect(() => {
    if (!chatId || chat?.id === chatId) return
    getConversation(chatId)
      .then(setChat)
      .catch(() => setParams({}, { replace: true }))
  }, [chatId, chat, setParams])

  async function tell(text: string) {
    const said = text.trim()
    if (!said || asking) return
    setTyped(said)
    setAsking(true)
    setError(null)
    try {
      // With an answer open, what is said next goes on from it.
      const next = await askAts(said, chatId)
      setChat(next)
      setTyped('')
      setParams({ scout: next.id }, { replace: true })
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Scout could not answer. Please try again.')
    } finally {
      setAsking(false)
    }
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    void tell(typed)
  }

  return (
    <>
      <Card>
        <section className="stack scout" aria-label="Scout">
          <h2 className="list-title">
            <span aria-hidden="true">{SCOUT}</span> Scout
          </h2>
          {needs && (
            <p>
              {hello()}
              {name ? `, ${name.split(' ')[0]}` : ''}.{' '}
              {first ? (
                <>
                  {needs.length === 1 ? '1 person needs you.' : `${needs.length} people need you.`} Start with{' '}
                  <Link to={`/candidates/${first.applicationId}`}>{first.name}</Link>, the closest to an offer. {todo(first)}
                </>
              ) : (
                'Nobody waits for you right now.'
              )}
            </p>
          )}
          {on === false ? (
            <p className="muted">Scout can&apos;t answer yet: the AI key needs to be set up.</p>
          ) : (
            <>
              <form className="find-box" onSubmit={onSubmit}>
                <input
                  className="input"
                  aria-label="Tell Scout"
                  placeholder="Tell me what to do, or ask me anything"
                  maxLength={2000}
                  value={typed}
                  disabled={asking}
                  onChange={(e) => setTyped(e.target.value)}
                />
                <Button type="submit" disabled={!typed.trim() || asking || !on}>
                  {asking ? 'Working on it…' : 'Tell Scout'}
                </Button>
              </form>
              {!chat && !asking && (
                <div className="row" aria-label="For example" role="group">
                  {TRY.map((t) => (
                    <button key={t} type="button" className="stage-chip" disabled={!on} onClick={() => void tell(t)}>
                      {t}
                    </button>
                  ))}
                </div>
              )}
              {asking && (
                <p className="muted" role="status">
                  Looking it up. This can take up to a minute.
                </p>
              )}
            </>
          )}
          {error && (
            <div role="alert" className="alert alert-error">
              {error}
            </div>
          )}
        </section>
      </Card>
      {chat && (
        <AnswerCard
          chat={chat}
          onChange={(c) => {
            setChat(c)
            if (doneIn(c) > doneIn(chat)) onDone()
          }}
          onAnother={() => {
            setChat(null)
            setParams({}, { replace: true })
          }}
        />
      )}
    </>
  )
}
