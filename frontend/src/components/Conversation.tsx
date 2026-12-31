import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { ApiError } from '../api/client'
import { getGoogleStatus, type GoogleStatus } from '../api/interviews'
import {
  askScout,
  getTeamChat,
  getWhatsAppStatus,
  listMessages,
  postMessage,
  whatsappLabel,
  type ChatPerson,
  type Message,
  type MessageChannel,
} from '../api/messages'
import { ConnectGoogle } from './ConnectGoogle'
import { getBookingLinks } from '../api/booking'
import { getAskStatus, getConversation, type Conversation as AskChat } from '../api/ask'
import { ActionCards } from './ActionCards'
import { Markdown } from './Markdown'
import { SCOUT } from './scoutName'
import { EMAIL_TEMPLATES, fillTemplate, templateKeyFor } from './emailTemplates'
import { Button } from './ui'
import './chat.css'

const REFRESH_MS = 20_000

/**
 * One conversation for an application. CANDIDATE: staff and the candidate, optionally emailed
 * from the sender's Gmail. TEAM: internal only; the chosen colleagues get it by email with a link
 * to this chat (MSG-29). With asksScout, Scout answers there too, for the hiring team only (ASK-13). (docs/features/communication.md)
 */
export function Conversation({
  applicationId,
  channel,
  candidateName,
  candidateEmail,
  candidatePhone = null,
  clientName,
  jobTitle,
  me,
  initialTemplate,
  asksScout = false,
  onSent,
}: {
  applicationId: string
  channel: MessageChannel
  candidateName: string
  candidateEmail: string | null
  candidatePhone?: string | null
  clientName?: string | null
  jobTitle: string
  me: { email: string; name: string | null }
  initialTemplate?: string
  asksScout?: boolean
  onSent?: () => void
}) {
  const isCandidate = channel === 'CANDIDATE'
  const isTeam = channel === 'TEAM'
  const fill = useCallback(
    (text: string) => fillTemplate(text, { candidateName, jobTitle, senderName: me.name ?? 'CodeWalnut Talent Team' }),
    [candidateName, jobTitle, me.name],
  )
  const start = EMAIL_TEMPLATES.find((t) => t.key === initialTemplate)
  const defaultSubject = fill(EMAIL_TEMPLATES[0].subject)
  const [messages, setMessages] = useState<Message[] | null>(null)
  const [template, setTemplate] = useState(start?.key ?? '')
  const [subject, setSubject] = useState(start ? fill(start.subject) : defaultSubject)
  const [body, setBody] = useState(start ? fill(start.body) : '')
  const [sendEmail, setSendEmail] = useState(isCandidate && !!candidateEmail)
  const [sendWhatsApp, setSendWhatsApp] = useState(isCandidate && !!candidatePhone)
  const [whatsAppApi, setWhatsAppApi] = useState<{ apiEnabled: boolean; repliesEnabled: boolean } | null>(null)
  const [google, setGoogle] = useState<GoogleStatus | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [people, setPeople] = useState<ChatPerson[]>([])
  // Whoever is in the chat already gets the next message too, until somebody is taken off.
  const [chosen, setChosen] = useState<string[] | null>(null)
  const [scoutOn, setScoutOn] = useState(false)
  const [answering, setAnswering] = useState(false)
  const readers = isTeam ? (chosen ?? people.filter((p) => p.inChat).map((p) => p.email)) : []
  const listRef = useRef<HTMLUListElement>(null)

  const load = useCallback(() => {
    listMessages(applicationId, channel)
      .then(setMessages)
      .catch(() => setMessages((m) => m ?? []))
  }, [applicationId, channel])

  useEffect(() => {
    load()
    const timer = window.setInterval(load, REFRESH_MS)
    return () => window.clearInterval(timer)
  }, [load])

  const loadPeople = useCallback(() => {
    if (isTeam)
      getTeamChat(applicationId)
        .then((c) => setPeople(c.people ?? []))
        .catch(() => setPeople([]))
  }, [applicationId, isTeam])
  useEffect(loadPeople, [loadPeople])

  useEffect(() => {
    if (!isTeam || !asksScout) return
    getAskStatus()
      .then((s) => setScoutOn(s.available))
      .catch(() => setScoutOn(false))
  }, [isTeam, asksScout])

  useEffect(() => {
    if (!isCandidate) return
    getGoogleStatus().then(setGoogle).catch(() => setGoogle(null))
    getWhatsAppStatus().then(setWhatsAppApi).catch(() => setWhatsAppApi(null))
  }, [isCandidate])

  useEffect(() => {
    const list = listRef.current
    if (list) list.scrollTop = list.scrollHeight
  }, [messages])

  function applyTemplate(key: string) {
    setTemplate(key)
    const t = EMAIL_TEMPLATES.find((x) => x.key === key)
    if (!t) return
    setSubject(fill(t.subject))
    setBody(fill(t.body))
  }

  const needsGoogle = sendEmail && google !== null && (!google.available || !google.mailConnected)

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    void send(false)
  }

  /** A message to Scout, by the button or by its name, isn't emailed to a colleague. */
  async function send(byButton: boolean) {
    if (!body.trim() || busy) return
    const named = /^\W*scout\b/i.test(body)
    const toScout = byButton || (scoutOn && named)
    setError(null)
    setNotice(null)
    setBusy(true)
    const whatsApp = isCandidate && sendWhatsApp
    // Without the Business API, WhatsApp opens in a new tab. Open it now, while the click still
    // counts as the user's action (browsers block pop-ups opened after a network call).
    const waWindow = whatsApp && !whatsAppApi?.apiEnabled ? window.open('about:blank', '_blank') : null
    try {
      // PIPE-24: the candidate's own "pick a time" link.
      let text = toScout && !named ? `@Scout ${body}` : body
      let title = subject
      if ((body + subject).includes('{bookingLink}')) {
        const { links, problems } = await getBookingLinks([applicationId])
        const link = links[applicationId]
        if (!link) throw new Error(problems[applicationId] ?? 'No booking link: add interview slots to the opening first')
        text = body.replaceAll('{bookingLink}', link)
        title = subject.replaceAll('{bookingLink}', link)
      }
      const sent = await postMessage(applicationId, {
        channel,
        body: text,
        subject: sendEmail ? title : undefined,
        sendEmail: isCandidate && sendEmail,
        sendWhatsApp: whatsApp,
        templateKey: templateKeyFor(template),
        colleagues: !isTeam ? undefined : toScout ? [] : readers,
      })
      if (sent.whatsappLink) {
        if (waWindow) waWindow.location.href = sent.whatsappLink
        else window.open(sent.whatsappLink, '_blank')
      } else {
        waWindow?.close()
      }
      setBody('')
      setSubject(defaultSubject)
      setTemplate('')
      const parts = [
        !sent.emailed ? null : isTeam ? `Emailed to ${nameOf(sent.sentTo ?? [])}, with a link to this chat.` : `Emailed to ${candidateEmail} from your Gmail.`,
        sent.whatsapp === 'OPENED' ? 'WhatsApp opened in a new tab with your message ready: press Send there.' : null,
        sent.whatsapp === 'SENT' ? "Sent on WhatsApp from CodeWalnut's number." : null,
        ...(sent.warnings ?? []),
      ].filter(Boolean)
      setNotice(parts.length ? parts.join(' ') : null)
      setChosen(null)
      load()
      loadPeople()
      onSent?.()
      if (toScout) {
        setAnswering(true)
        await askScout(applicationId, sent.id)
        load()
      }
    } catch (e) {
      waWindow?.close()
      if (e instanceof ApiError && e.status === 428) {
        setGoogle((g) => ({ available: true, calendarConnected: g?.calendarConnected ?? false, mailConnected: false, redirectUri: g?.redirectUri ?? '' }))
      } else {
        setError(e instanceof Error ? e.message : 'Could not send')
      }
    } finally {
      setBusy(false)
      setAnswering(false)
    }
  }

  const nameOf = (emails: string[]) => emails.map((e) => people.find((p) => p.email.toLowerCase() === e)?.name ?? (e === me.email.toLowerCase() ? 'you' : e)).join(', ')

  return (
    <div className="chat">
      <p className="muted" style={{ margin: 0, fontSize: 13 }}>
        {isCandidate
          ? `Messages with ${candidateName}. The email has a link that opens this chat for them. Their answers come here and to you by email${candidateEmail ? '' : ' (add their email so they can sign in)'}.`
          : channel === 'CLIENT'
            ? `Messages with ${clientName ?? 'the client'}'s team about ${candidateName}. They see this once you share the candidate with them; the candidate never does.`
            : `Only your team sees this, never the candidate. Whoever you choose gets it by email, with a link to this chat.${scoutOn ? ' Scout answers here too.' : ''}`}
      </p>
      {messages && messages.length === 0 && <span className="muted">No messages yet.</span>}
      {messages && messages.length > 0 && (
        <ul
          className="chat-list"
          ref={listRef}
          aria-label={isCandidate ? 'Candidate conversation' : channel === 'CLIENT' ? 'Client conversation' : 'Team conversation'}
        >
          {messages.map((m) => {
            if (m.authorType === 'SCOUT')
              return (
                <li key={m.id} className="chat-msg chat-scout">
                  <div className="chat-subject">
                    <span aria-hidden="true">{SCOUT}</span> Scout
                  </div>
                  <Markdown text={m.body} />
                  {m.askConversationId && <Prepared conversationId={m.askConversationId} onDone={onSent} />}
                  <div className="chat-meta">{new Date(m.createdAt).toLocaleString()}</div>
                </li>
              )
            const mine = m.authorType === 'STAFF' && m.authorEmail === me.email
            const who = m.authorType === 'CANDIDATE' ? candidateName : (m.authorName ?? m.authorEmail)
            return (
              <li key={m.id} className={`chat-msg${mine ? ' mine' : ''}`}>
                {m.subject && <div className="chat-subject">{m.subject}</div>}
                <div className="chat-body">{m.body}</div>
                <div className="chat-meta">
                  {mine ? 'You' : who} · {new Date(m.createdAt).toLocaleString()}
                  {m.fromMailbox ? ' · by email' : m.sentTo?.length ? ` · ${m.emailed ? 'emailed to' : 'to'} ${nameOf(m.sentTo)}` : m.emailed ? ' · emailed' : ''}
                  {whatsappLabel(m.whatsapp) ? ` · ${whatsappLabel(m.whatsapp)}` : ''}
                </div>
              </li>
            )
          })}
        </ul>
      )}
      {answering && (
        <p className="muted" role="status" style={{ margin: 0 }}>
          {SCOUT} Scout is looking it up…
        </p>
      )}
      {notice && <div className="alert alert-info">{notice}</div>}
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      <form
        className="stack"
        onSubmit={onSubmit}
        aria-label={isCandidate ? 'Message candidate' : channel === 'CLIENT' ? 'Message client' : 'Message team'}
        style={{ gap: 8 }}
      >
        {isCandidate && (
          <label className="field">
            Start from a template
            <select className="select" value={template} onChange={(e) => applyTemplate(e.target.value)}>
              <option value="">Choose…</option>
              {EMAIL_TEMPLATES.map((t) => (
                <option key={t.key} value={t.key}>
                  {t.label}
                </option>
              ))}
            </select>
          </label>
        )}
        {isCandidate && sendEmail && (
          <label className="field">
            Email subject
            <input className="input" value={subject} maxLength={300} onChange={(e) => setSubject(e.target.value)} />
          </label>
        )}
        <label className="field">
          {isCandidate ? 'Message' : channel === 'CLIENT' ? `Message to ${clientName ?? 'the client'}` : 'Message to the team'}
          <textarea
            className="textarea"
            style={{ minHeight: isCandidate ? 140 : 70, fontFamily: 'inherit', fontSize: 14 }}
            value={body}
            maxLength={10_000}
            onChange={(e) => setBody(e.target.value)}
            aria-describedby={isTeam ? 'chat-readers' : undefined}
            placeholder={
              isCandidate
                ? 'Write to the candidate…'
                : channel === 'CLIENT'
                  ? 'e.g. The Aadhaar and CodeWalnut résumé are now shared with you.'
                  : 'e.g. Can you take the interview on Friday?'
            }
          />
        </label>
        {isTeam && (
          <div className="chat-readers" role="group" aria-label="Who gets it by email">
            <span className="muted" id="chat-readers">
              {readers.length ? 'By email to:' : 'Nobody gets it by email yet.'}
            </span>
            {readers.map((email) => (
              <button key={email} type="button" className="stage-chip" aria-label={`Don't email ${nameOf([email.toLowerCase()])}`} onClick={() => setChosen(readers.filter((r) => r !== email))}>
                {nameOf([email.toLowerCase()])} ✕
              </button>
            ))}
            {people.length > readers.length && (
              <select className="select" aria-label="Add a colleague" value="" onChange={(e) => setChosen([...readers, e.target.value])}>
                <option value="">Add a colleague…</option>
                {people
                  .filter((p) => !readers.includes(p.email))
                  .map((p) => (
                    <option key={p.email} value={p.email}>
                      {p.name}
                    </option>
                  ))}
              </select>
            )}
          </div>
        )}
        {isCandidate && (
          <div className="stack" style={{ gap: 4 }} role="group" aria-label="Also send by">
            <span className="muted" style={{ fontSize: 13 }}>
              Always saved here and shown on their candidate page. Also send by:
            </span>
            <label className="row" style={{ gap: 8, fontSize: 14, flexWrap: 'nowrap', alignItems: 'flex-start' }}>
              <input type="checkbox" checked={sendEmail} disabled={!candidateEmail} onChange={(e) => setSendEmail(e.target.checked)} />
              {candidateEmail ? `Email to ${candidateEmail} (from my Gmail)` : 'Email: no email address on file'}
            </label>
            <label className="row" style={{ gap: 8, fontSize: 14, flexWrap: 'nowrap', alignItems: 'flex-start' }}>
              <input type="checkbox" checked={sendWhatsApp} disabled={!candidatePhone} onChange={(e) => setSendWhatsApp(e.target.checked)} />
              {candidatePhone ? `WhatsApp to ${candidatePhone}` : 'WhatsApp: no mobile number on file'}
            </label>
            {sendWhatsApp && (
              <span className="muted" style={{ fontSize: 12, paddingLeft: 24 }}>
                {whatsAppApi?.apiEnabled
                  ? `Sent from CodeWalnut's WhatsApp Business number.${whatsAppApi.repliesEnabled ? ' Replies appear here.' : ''}`
                  : 'Opens WhatsApp (app or web) with your message ready; press Send there. Replies arrive in your WhatsApp.'}
              </span>
            )}
          </div>
        )}
        {needsGoogle && (
          <ConnectGoogle
            status={google}
            purpose="Emails are sent from your own Gmail, so replies come back to your inbox. Or untick email to send in-app only."
            returnTo={`/candidates/${applicationId}?tab=candidate`}
          />
        )}
        <div className="row">
          <Button type="submit" size="sm" disabled={busy || !body.trim() || needsGoogle || (sendEmail && !subject.trim())}>
            {busy
              ? 'Sending…'
              : isCandidate && sendEmail && sendWhatsApp
                ? 'Send email & WhatsApp'
                : isCandidate && sendEmail
                  ? 'Send email'
                  : isCandidate && sendWhatsApp
                    ? 'Send WhatsApp'
                    : 'Send'}
          </Button>
          {scoutOn && (
            <Button type="button" size="sm" variant="secondary" disabled={busy || !body.trim()} onClick={() => void send(true)}>
              {SCOUT} Ask Scout
            </Button>
          )}
        </div>
      </form>
    </div>
  )
}

/** ASK-13: what Scout prepared, for whoever asked; it waits for a click on each. */
function Prepared({ conversationId, onDone }: { conversationId: string; onDone?: () => void }) {
  const [chat, setChat] = useState<AskChat | null>(null)
  useEffect(() => {
    getConversation(conversationId)
      .then(setChat)
      .catch(() => setChat(null))
  }, [conversationId])
  const actions = chat?.messages.findLast((m) => m.role === 'assistant')?.actions
  if (!actions?.length) return null
  return (
    <ActionCards
      conversationId={conversationId}
      actions={actions}
      onChange={(c) => {
        setChat(c)
        onDone?.()
      }}
    />
  )
}
