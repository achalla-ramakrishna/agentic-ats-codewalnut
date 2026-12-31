import type { ChatMessage, Conversation } from '../api/ask'
import { ActionCards } from './ActionCards'
import { Markdown } from './Markdown'
import '../pages/AskPage.css'

/** What was said to Scout and what it answered, with its cards; in the small chat and on the page with all chats. */
export function ScoutMessages({ chatId, messages, onChange }: { chatId: string | null; messages: ChatMessage[]; onChange: (c: Conversation) => void }) {
  return messages.map((m, i) =>
    m.role === 'user' ? (
      <div key={i} className="ask-msg ask-msg-user">
        {m.text}
      </div>
    ) : (
      <div key={i} className="ask-msg ask-msg-assistant">
        <Markdown text={m.text} />
        {m.actions && m.actions.length > 0 && chatId && <ActionCards conversationId={chatId} actions={m.actions} onChange={onChange} />}
      </div>
    ),
  )
}
