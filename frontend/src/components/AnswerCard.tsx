import type { SharedAnswer } from '../api/candidates'
import { Markdown } from './Markdown'
import { PdfAndShare } from './PdfAndShare'
import { Button, Card } from './ui'
import '../pages/CandidatesPage.css'

const when = (iso: string) => new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' })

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
