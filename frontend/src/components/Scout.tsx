import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent, type KeyboardEvent, type ReactNode } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { askAts, getAskStatus, getConversation, type AskStatus, type Conversation } from '../api/ask'
import { getDayProgress, type ProgressPerson } from '../api/tracker'
import { useMe } from '../auth/AuthContext'
import { whoNeedsUs } from './dayOrder'
import { useSyncVersion } from './HiringSync'
import { PdfAndShare } from './PdfAndShare'
import { ScoutContext } from './scoutContext'
import { ScoutMessages } from './ScoutMessages'
import { SCOUT } from './scoutName'
import { Button } from './ui'
import './Scout.css'

const TRY = ['Who should I call first?', "Remind everyone who hasn't taken their AI interview", 'Who is waiting for an answer from us?']

/** Whether it is open and in which chat, in this tab: after a reload, or after connecting Google, it is as it was. */
const KEPT = 'ats.scout'
function kept(): { open: boolean; chatId: string | null } {
  try {
    return { open: false, chatId: null, ...(JSON.parse(sessionStorage.getItem(KEPT) ?? '{}') as object) }
  } catch {
    return { open: false, chatId: null }
  }
}

const doneIn = (c: Conversation | null) => c?.messages.flatMap((m) => m.actions ?? []).filter((a) => a.status === 'DONE').length ?? 0

/** "You: book the interview" as Scout says it. */
function todo(p: ProgressPerson) {
  const text = (p.next[0] ?? '').replace(/^You: /, '')
  return text && `${text[0].toUpperCase()}${text.slice(1)}.`
}

function hello(name: string | null) {
  const hour = new Date().getHours()
  return `${hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening'}${name ? `, ${name.split(' ')[0]}` : ''}.`
}

/**
 * ASK-14: Scout as a small chat at the bottom right of every page, the one place to talk to it. It opens and gets small again, and goes
 * on working while it is small or another page opens. It says who to start with, answers, and prepares what it is told to do; every step
 * waits for a click (ASK-06). The page with all chats doesn't have it: it is the same chat.
 */
export function ScoutProvider({ children }: { children: ReactNode }) {
  const me = useMe()
  const asks = me.capabilities.includes('VIEW_DASHBOARD')
  const { pathname } = useLocation()
  const [open, setOpen] = useState(() => kept().open)
  const [chatId, setChatId] = useState(() => kept().chatId)
  const [status, setStatus] = useState<AskStatus | null>(null)
  const [chat, setChat] = useState<Conversation | null>(null)
  const [asking, setAsking] = useState<string | null>(null)
  const [typed, setTyped] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [answered, setAnswered] = useState(false)
  const [version, setVersion] = useState(0)
  const isOpen = useRef(open)
  const busy = useRef(false)

  useEffect(() => {
    isOpen.current = open
    if (open) setAnswered(false)
    try {
      sessionStorage.setItem(KEPT, JSON.stringify({ open, chatId }))
    } catch {
      // Storage blocked: it starts small after a reload.
    }
  }, [open, chatId])

  useEffect(() => {
    if (!asks) return
    getAskStatus()
      .then(setStatus)
      .catch(() => setStatus({ available: false, suggestions: [] }))
  }, [asks])

  useEffect(() => {
    if (!asks || !open || !chatId || chat?.id === chatId) return
    let current = true
    getConversation(chatId)
      .then((c) => current && setChat(c))
      // Deleted, or somebody else signed in: a new chat.
      .catch(() => current && setChatId(null))
    return () => {
      current = false
    }
  }, [asks, open, chatId, chat])

  const ask = useCallback(
    async (text: string) => {
      const question = text.trim()
      setOpen(true)
      if (!question || busy.current) return
      busy.current = true
      setTyped('')
      setAsking(question)
      setError(null)
      try {
        const next = await askAts(question, chatId)
        setChat(next)
        setChatId(next.id)
        setAnswered(!isOpen.current)
      } catch (e) {
        setTyped(question)
        setError(e instanceof Error ? e.message : 'Scout could not answer. Please try again.')
        setAnswered(!isOpen.current)
      } finally {
        busy.current = false
        setAsking(null)
      }
    },
    [chatId],
  )

  const show = useCallback((id: string) => {
    setChatId(id)
    setOpen(true)
  }, [])

  const available = asks && status?.available === true
  const handle = useMemo(() => ({ available, version, ask: (q: string) => void ask(q), show }), [available, version, ask, show])
  const here = asks && pathname !== '/ask'

  return (
    <ScoutContext.Provider value={handle}>
      {children}
      {here && !open && (
        <button type="button" className="scout-open" aria-expanded={false} onClick={() => setOpen(true)}>
          <span aria-hidden="true">{SCOUT}</span> {asking ? 'Scout is working…' : answered ? 'Scout has answered' : 'Scout'}
        </button>
      )}
      {here && open && (
        <Panel
          name={me.name}
          hires={me.capabilities.includes('MANAGE_JOBS')}
          shares={me.capabilities.includes('VIEW_CANDIDATES')}
          off={status?.available === false}
          ready={available}
          chat={chat?.id === chatId ? chat : null}
          version={version}
          asking={asking}
          error={error}
          typed={typed}
          onType={setTyped}
          onAsk={(text) => void ask(text)}
          onChange={(c) => {
            if (doneIn(c) > doneIn(chat)) setVersion((v) => v + 1)
            setChat(c)
          }}
          onNew={() => {
            setChat(null)
            setChatId(null)
            setError(null)
          }}
          onSmall={() => setOpen(false)}
        />
      )}
    </ScoutContext.Provider>
  )
}

function Panel({
  name,
  hires,
  shares,
  off,
  ready,
  chat,
  version,
  asking,
  error,
  typed,
  onType,
  onAsk,
  onChange,
  onNew,
  onSmall,
}: {
  name: string | null
  hires: boolean
  shares: boolean
  off: boolean
  ready: boolean
  chat: Conversation | null
  version: number
  asking: string | null
  error: string | null
  typed: string
  onType: (text: string) => void
  onAsk: (text: string) => void
  onChange: (c: Conversation) => void
  onNew: () => void
  onSmall: () => void
}) {
  const [needs, setNeeds] = useState<ProgressPerson[] | null>(null)
  const box = useRef<HTMLTextAreaElement>(null)
  const thread = useRef<HTMLDivElement>(null)
  const synced = useSyncVersion()
  const said = chat?.messages.length ?? 0
  const first = needs?.[0]

  useEffect(() => {
    if (!hires || said > 0) return
    getDayProgress()
      .then((d) => setNeeds(whoNeedsUs(d)))
      .catch(() => setNeeds(null))
  }, [hires, said, version, synced])

  // The newest is at the bottom, as in any chat.
  useEffect(() => {
    if (thread.current) thread.current.scrollTop = thread.current.scrollHeight
  }, [said, asking])
  useEffect(() => {
    if (ready && !asking) box.current?.focus()
  }, [ready, asking])

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    onAsk(typed)
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault()
      onAsk(typed)
    }
  }

  return (
    <section className="scout-panel" aria-label="Scout" onKeyDown={(e) => e.key === 'Escape' && onSmall()}>
      <div className="scout-head">
        <h2>
          <span aria-hidden="true">{SCOUT}</span> Scout
        </h2>
        {said > 0 && (
          <Button size="sm" variant="ghost" disabled={!!asking} onClick={onNew}>
            New chat
          </Button>
        )}
        <Link className="btn btn-ghost btn-sm" to={chat ? `/ask?c=${chat.id}` : '/ask'}>
          All chats
        </Link>
        <Button size="sm" variant="ghost" aria-label="Make Scout small" title="Make small" onClick={onSmall}>
          –
        </Button>
      </div>
      <div className="scout-thread" ref={thread} aria-live="polite">
        {said === 0 && (
          <p>
            {hello(name)}{' '}
            {needs &&
              (first ? (
                <>
                  {needs.length === 1 ? '1 person needs you.' : `${needs.length} people need you.`} Start with{' '}
                  <Link to={`/candidates/${first.applicationId}`}>{first.name}</Link>, the closest to an offer. {todo(first)}
                </>
              ) : (
                'Nobody waits for you right now.'
              ))}
          </p>
        )}
        {off && <p className="muted">I can&apos;t answer yet: the AI key needs to be set up.</p>}
        {said === 0 && !asking && ready && hires && (
          <div className="scout-try" aria-label="For example" role="group">
            {TRY.map((t) => (
              <button key={t} type="button" className="stage-chip" onClick={() => onAsk(t)}>
                {t}
              </button>
            ))}
          </div>
        )}
        {chat && <ScoutMessages chatId={chat.id} messages={chat.messages} onChange={onChange} />}
        {chat && shares && !asking && (
          <div className="row">
            <PdfAndShare view={{ kind: 'ANSWER', conversationId: chat.id }} what="this answer" />
          </div>
        )}
        {asking && (
          <>
            <div className="ask-msg ask-msg-user">{asking}</div>
            <p className="muted" role="status">
              Looking it up. This can take up to a minute.
            </p>
          </>
        )}
        {error && (
          <div role="alert" className="alert alert-error">
            {error}
          </div>
        )}
      </div>
      {!off && (
        <>
          <form className="scout-form" onSubmit={onSubmit}>
            <textarea
              ref={box}
              className="input"
              aria-label="Tell Scout"
              placeholder="Tell me what to do, or ask me anything"
              rows={2}
              maxLength={2000}
              value={typed}
              onChange={(e) => onType(e.target.value)}
              onKeyDown={onKeyDown}
            />
            <Button type="submit" disabled={!typed.trim() || !!asking || !ready}>
              Send
            </Button>
          </form>
          <p className="muted scout-note">Scout is an AI: check anything important. Nothing is sent before you press “Do it”.</p>
        </>
      )}
    </section>
  )
}
