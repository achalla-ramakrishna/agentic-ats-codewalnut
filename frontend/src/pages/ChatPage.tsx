import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { getTeamChat, type TeamChat } from '../api/messages'
import { useMe } from '../auth/AuthContext'
import { Conversation } from '../components/Conversation'
import { Card, PageHeader } from '../components/ui'

/** MSG-29: where the link in a team email leads a colleague who can't open the candidate, such as an interviewer. Not in any menu. */
export function ChatPage() {
  const { applicationId = '' } = useParams()
  const me = useMe()
  const [chat, setChat] = useState<TeamChat | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    getTeamChat(applicationId)
      .then(setChat)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : 'Could not open this chat'))
  }, [applicationId])

  if (error)
    return (
      <p role="alert" className="alert alert-error">
        {error}
      </p>
    )
  if (!chat) return <p className="muted">Loading…</p>
  return (
    <div className="stack">
      <PageHeader title={`Chat about ${chat.candidateName}`} description={chat.jobTitle} />
      <Card>
        <Conversation
          applicationId={applicationId}
          channel="TEAM"
          asksScout={me.capabilities.includes('MESSAGE_CANDIDATES') && me.capabilities.includes('VIEW_CANDIDATES')}
          candidateName={chat.candidateName}
          candidateEmail={null}
          jobTitle={chat.jobTitle}
          me={{ email: me.email, name: me.name }}
        />
      </Card>
    </div>
  )
}
