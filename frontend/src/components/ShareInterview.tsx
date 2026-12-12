import { useState } from 'react'
import { Button } from './ui'

/** The page where the team watches one candidate's finished AI interview (they sign in to open it). */
export const interviewLink = (inviteId: string) => `${window.location.origin}/ai-reviews/${inviteId}`

/**
 * Share a candidate's finished AI interview with the team (AINT-28): copy the link, or open WhatsApp or the mail
 * app with a short message and the link. The link needs a sign-in, so only the hiring team and reviewers can open it.
 */
export function ShareInterview({ inviteId, candidateName, jobTitle }: { inviteId: string; candidateName: string; jobTitle: string }) {
  const [open, setOpen] = useState(false)
  const [copied, setCopied] = useState(false)
  const link = interviewLink(inviteId)
  const text = `${candidateName}'s AI interview for ${jobTitle}: please watch it and give your verdict. ${link}`
  return (
    <span className="share-interview" style={{ position: 'relative', display: 'inline-block' }}>
      <Button size="sm" variant="ghost" aria-expanded={open} onClick={() => setOpen(!open)}>
        🔗 Share
      </Button>
      {open && (
        <span
          className="card stack"
          role="dialog"
          aria-label={`Share ${candidateName}'s AI interview`}
          style={{ position: 'absolute', zIndex: 20, right: 0, top: '100%', gap: 6, minWidth: 300, padding: 10, fontSize: 13 }}
        >
          <input readOnly value={link} aria-label="Interview link" onFocus={(e) => e.currentTarget.select()} style={{ width: '100%', fontSize: 12 }} />
          <span className="row" style={{ gap: 6, flexWrap: 'wrap' }}>
            <Button
              size="sm"
              onClick={() => {
                void navigator.clipboard?.writeText(link)
                setCopied(true)
              }}
            >
              {copied ? '✓ Copied' : 'Copy link'}
            </Button>
            <a className="btn btn-sm btn-secondary" href={`https://wa.me/?text=${encodeURIComponent(text)}`} target="_blank" rel="noreferrer">
              💬 WhatsApp
            </a>
            <a
              className="btn btn-sm btn-secondary"
              href={`mailto:?subject=${encodeURIComponent(`AI interview: ${candidateName} (${jobTitle})`)}&body=${encodeURIComponent(text)}`}
            >
              ✉️ Email
            </a>
          </span>
          <span className="muted">
            Your teammate signs in to open it. Someone without access? Admin → Users → add them as an AI interview reviewer.
          </span>
        </span>
      )}
    </span>
  )
}
