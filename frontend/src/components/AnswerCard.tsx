import { Link } from 'react-router-dom'
import type { Conversation } from '../api/ask'
import type { SharedAnswer } from '../api/candidates'
import { ActionCards } from './ActionCards'
import { Markdown } from './Markdown'
import { PdfAndShare } from './PdfAndShare'
import { Button, Card } from './ui'
import '../pages/CandidatesPage.css'

const when = (iso: string) => new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' })

/** ASK-10: the newest answer of a chat, above the list. Changes it proposes still need a click each (ASK-07). */
export function AnswerCard({ chat, onChange, onAnother }: { chat: Conversation; onChange: (c: Conversation) => void; onAnother: () => void }) {
  const at = chat.messages.findLastIndex((m) => m.role === 'assistant')
  const answer = chat.messages[at]
  const proposes = !!answer?.actions?.length

  if (!answer) return null
  return (
    <Card>
      <section className="answer" aria-label="Answer">
        <p className="answer-question">{chat.messages[at - 1]?.text}</p>
        <Markdown text={answer.text} />
        {answer.actions && proposes && <ActionCards conversationId={chat.id} actions={answer.actions} onChange={onChange} />}
        <div className="row">
          <PdfAndShare view={{ kind: 'ANSWER', conversationId: chat.id }} what="this answer" />
          <Button size="sm" variant="ghost" onClick={onAnother}>
            Ask another question
          </Button>
        </div>
        <p className="muted answer-note">
          Scout is an AI: check anything important before acting on it. <Link to="/ask">Earlier answers</Link>
        </p>
      </section>
    </Card>
  )
}

/** PIPE-64: an answer a colleague shared, as it was then. */
export function SharedAnswerCard({ answer, onClose }: { answer: SharedAnswer; onClose: () => void }) {
  return (
    <Card>
      <section className="answer" aria-label="Shared answer">
        <p className="answer-question">{answer.question}</p>
        <Markdown text={answer.answer} />
        <div className="row">
          <PdfAndShare view={{ kind: 'ANSWER', sharedAnswerId: answer.id }} what="this answer" />
          <Button size="sm" variant="ghost" onClick={onClose}>
            Close
          </Button>
        </div>
        <p className="muted answer-note">
          Shared by {answer.sharedBy} on {when(answer.sharedAt)}. Written by Scout, an AI; things may have changed since.
        </p>
      </section>
    </Card>
  )
}
