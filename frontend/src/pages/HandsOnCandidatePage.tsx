import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { openHandsOn, submitHandsOn, type HandsOnPublic } from '../api/handsOn'
import { Button, Card } from '../components/ui'
import '../components/HandsOnPanel.css'

/**
 * ASMT-50: the candidate's hands-on assignment, opened from the private link the interviewer shares on the call; no
 * sign-in. They read the brief, build it in their own editor (AI tools allowed) while sharing their screen, then hand in
 * their repository here.
 */
export function HandsOnCandidatePage() {
  const { token = '' } = useParams()
  const [data, setData] = useState<HandsOnPublic | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [repo, setRepo] = useState('')
  const [notes, setNotes] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    openHandsOn(token)
      .then((d) => {
        setData(d)
        setRepo(d.repoUrl ?? '')
        setNotes(d.notes ?? '')
      })
      .catch((e: Error) => setError(e.message))
  }, [token])

  async function submit() {
    setBusy(true)
    setError(null)
    try {
      setData(await submitHandsOn(token, repo, notes))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not hand it in')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div style={{ maxWidth: 820, margin: '0 auto', padding: '24px 16px' }} className="stack">
      <strong style={{ fontSize: 15 }}>CodeWalnut Careers</strong>
      {error && !data && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {data && (
        <Card className="stack" style={{ gap: 12 }}>
          <h1 style={{ margin: 0, fontSize: 24 }}>
            💻 {data.title}
          </h1>
          <span className="muted">
            Hands-on assignment for {data.jobTitle} · about {data.minutes} minutes
          </span>
          <div className="alert alert-info" style={{ margin: 0 }}>
            Hi {data.firstName}! Keep sharing your screen with your interviewer. Work in your own editor, and use Claude or any AI tool
            the way you would at work. We’re looking at how you deliver quality with AI: plan first, check what the AI writes, test it,
            and explain your choices. Think out loud.
          </div>
          <p style={{ margin: 0, whiteSpace: 'pre-wrap' }}>{data.brief}</p>
          {[
            ['What to build', data.requirements],
            ['Questions to decide or ask about', data.openQuestions],
            ['What to hand in', data.deliverables],
          ].map(([title, items]) =>
            (items as string[]).length > 0 ? (
              <div key={title as string}>
                <span className="hands-on-label">{title as string}</span>
                <ul className="hands-on-list">
                  {(items as string[]).map((i) => (
                    <li key={i}>{i}</li>
                  ))}
                </ul>
              </div>
            ) : null,
          )}
          <div className="stack" style={{ gap: 8, borderTop: '1px solid var(--color-border)', paddingTop: 12 }}>
            <strong>{data.submitted ? '✅ Handed in. You can update it until the interviewer scores it.' : 'Hand it in'}</strong>
            <label className="stack" style={{ gap: 4 }}>
              <span>Link to your repository (https://…)</span>
              <input value={repo} onChange={(e) => setRepo(e.target.value)} placeholder="https://github.com/you/project" />
            </label>
            <label className="stack" style={{ gap: 4 }}>
              <span>Anything we should know? (optional: how you used AI, what you’d do next)</span>
              <textarea rows={3} value={notes} onChange={(e) => setNotes(e.target.value)} className="hands-on-textarea" />
            </label>
            {error && (
              <div role="alert" className="alert alert-error">
                {error}
              </div>
            )}
            <div>
              <Button disabled={busy || !repo.trim()} onClick={() => void submit()}>
                {data.submitted ? 'Update' : 'Hand it in'}
              </Button>
            </div>
          </div>
        </Card>
      )}
    </div>
  )
}
