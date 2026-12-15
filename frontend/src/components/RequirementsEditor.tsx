import { useEffect, useState } from 'react'
import { getRequirements, saveRequirements, type Requirements } from '../api/aiReviews'
import { Button, Card } from './ui'

/**
 * The opening's must-haves and nice-to-haves (AINT-39): AI interview reviewers see them beside every answer. One per
 * line; "Fill from the job description" reads them from its "Must have" and "Good / nice to have" sections.
 */
export function RequirementsEditor({ jobId, description }: { jobId: string; description: string | null }) {
  const [must, setMust] = useState('')
  const [nice, setNice] = useState('')
  const [fromJd, setFromJd] = useState<Requirements | null>(null)
  const [set, setSet] = useState(false)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    getRequirements(jobId)
      .then((r) => {
        setFromJd(r.fromDescription)
        setSet(!r.current.fromDescription)
        setMust(r.current.mustHaves.join('\n'))
        setNice(r.current.niceToHaves.join('\n'))
      })
      .catch((e: Error) => setError(e.message))
  }, [jobId, description])

  async function save() {
    setBusy(true)
    setError(null)
    try {
      const r = await saveRequirements(jobId, must, nice)
      setSet(!r.fromDescription)
      setMust(r.mustHaves.join('\n'))
      setNice(r.niceToHaves.join('\n'))
      setNotice('Saved. Reviewers see these beside every AI interview answer for this opening.')
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not save')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card className="stack" style={{ gap: 8 }}>
      <strong>What reviewers judge answers against</strong>
      <span className="muted" style={{ fontSize: 13 }}>
        Must-haves and nice-to-haves, one per line. AI interview reviewers see them next to the candidate’s answers and résumé.
        {!set && ' Not set yet: reviewers see what’s read from the job description below.'}
      </span>
      <div className="row" style={{ gap: 12, flexWrap: 'wrap', alignItems: 'stretch' }}>
        <label className="stack" style={{ gap: 4, flex: '1 1 300px' }}>
          <span>Must have</span>
          <textarea value={must} onChange={(e) => setMust(e.target.value)} rows={7} style={{ fontFamily: 'inherit', fontSize: 14 }} />
        </label>
        <label className="stack" style={{ gap: 4, flex: '1 1 300px' }}>
          <span>Nice to have</span>
          <textarea value={nice} onChange={(e) => setNice(e.target.value)} rows={7} style={{ fontFamily: 'inherit', fontSize: 14 }} />
        </label>
      </div>
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {notice && (
        <div role="status" className="alert alert-info">
          {notice}
        </div>
      )}
      <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
        <Button disabled={busy} onClick={() => void save()}>
          Save
        </Button>
        {fromJd && (fromJd.mustHaves.length > 0 || fromJd.niceToHaves.length > 0) && (
          <Button
            variant="ghost"
            onClick={() => {
              setMust(fromJd.mustHaves.join('\n'))
              setNice(fromJd.niceToHaves.join('\n'))
            }}
          >
            Fill from the job description
          </Button>
        )}
      </div>
    </Card>
  )
}
