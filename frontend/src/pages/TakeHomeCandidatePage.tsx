import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { openTakeHome, submitTakeHome, type TakeHomePublic } from '../api/takeHome'
import { Button, Card } from '../components/ui'

/** ASMT-52: the candidate's coding assignment, from their private link (no sign-in); they hand in a pull-request link. */
export function TakeHomeCandidatePage() {
  const { token = '' } = useParams()
  const [data, setData] = useState<TakeHomePublic | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [pr, setPr] = useState('')
  const [notes, setNotes] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    openTakeHome(token)
      .then((d) => {
        setData(d)
        setPr(d.prUrl ?? '')
        setNotes(d.notes ?? '')
      })
      .catch((e: Error) => setError(e.message))
  }, [token])

  async function submit() {
    setBusy(true)
    setError(null)
    try {
      setData(await submitTakeHome(token, pr, notes))
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not hand it in')
    } finally {
      setBusy(false)
    }
  }

  const due = data
    ? new Date(data.dueAt).toLocaleString('en-IN', { dateStyle: 'full', timeStyle: 'short', timeZone: 'Asia/Kolkata' })
    : ''
  const repoName = data ? data.repoUrl.replace('https://github.com/', '') : ''

  return (
    <main style={{ maxWidth: 720, margin: '32px auto', padding: '0 16px' }} className="stack">
      <h1 style={{ margin: 0 }}>Your coding assignment</h1>
      {error && (
        <p role="alert" className="alert alert-error">
          {error}
        </p>
      )}
      {!data && !error && <p className="muted">Loading…</p>}
      {data && (
        <>
          <Card>
            <div className="stack">
              <p style={{ margin: 0 }}>
                Hi {data.firstName}, this is the coding assignment for the <strong>{data.jobTitle}</strong> role:{' '}
                <strong>{data.title}</strong>.
              </p>
              <p style={{ margin: 0 }}>{data.brief}</p>
              <p style={{ margin: 0 }}>
                ⏱ Please spend <strong>no more than {data.effortHours} hours</strong>. Hand in by <strong>{due}</strong> (India time).
              </p>
            </div>
          </Card>
          <Card>
            <div className="stack">
              <h2 style={{ margin: 0, fontSize: 18 }}>How to do it</h2>
              <ol style={{ margin: 0, paddingLeft: 20, lineHeight: 1.7 }}>
                <li>
                  Open the starter repository{' '}
                  <a href={`${data.repoUrl}/tree/${encodeURIComponent(data.revision)}`} target="_blank" rel="noreferrer">
                    {repoName}
                  </a>{' '}
                  at <code>{data.revision}</code> and read its README: it's the full brief.
                </li>
                <li>
                  Clone it, check out <code>{data.revision}</code>, then create your branch: <code>git switch -c candidate/solution</code>.
                </li>
                <li>
                  Push it to a <strong>private</strong> repository of your own on GitHub. Please don't fork it publicly or share your solution.
                </li>
                {data.reviewerGithub && (
                  <li>
                    Add <strong>{data.reviewerGithub}</strong> as a collaborator on your repository, so we can open your pull request.
                  </li>
                )}
                <li>Follow the README: start it with Docker Compose, use Claude or any AI tool, and commit in small steps.</li>
                <li>
                  Open a pull request from <code>candidate/solution</code> into <code>main</code>, with the docs the README asks for (decisions,
                  agentic work log, performance, and the issue or acceptance map).
                </li>
                <li>Paste the pull request link below.</li>
              </ol>
            </div>
          </Card>
          <Card>
            {data.status === 'REVIEWED' ? (
              <p style={{ margin: 0 }}>Thank you: your assignment has been reviewed. We'll be in touch about next steps.</p>
            ) : (
              <div className="stack">
                {data.prUrl && (
                  <div className="alert alert-info">
                    Handed in: <a href={data.prUrl}>{data.prUrl}</a>
                    {data.late && ' (after the deadline)'}. You can update it until it's reviewed.
                  </div>
                )}
                <label className="stack" style={{ gap: 4 }}>
                  <span style={{ fontWeight: 600 }}>Your pull request link</span>
                  <input
                    value={pr}
                    onChange={(e) => setPr(e.target.value)}
                    placeholder="https://github.com/you/your-repo/pull/1"
                    aria-label="Your pull request link"
                  />
                </label>
                <label className="stack" style={{ gap: 4 }}>
                  <span>Anything we should know? (optional)</span>
                  <textarea rows={3} maxLength={3000} value={notes} onChange={(e) => setNotes(e.target.value)} aria-label="Notes" />
                </label>
                <div>
                  <Button disabled={busy || !pr.trim()} onClick={submit}>
                    {busy ? 'Handing in…' : data.prUrl ? 'Update my pull request' : 'Hand in'}
                  </Button>
                </div>
              </div>
            )}
          </Card>
        </>
      )}
    </main>
  )
}
