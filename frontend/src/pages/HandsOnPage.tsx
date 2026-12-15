import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { getHandsOn, type HandsOn } from '../api/handsOn'
import { HandsOnPanel } from '../components/HandsOnPanel'
import { PageHeader } from '../components/ui'

/** ASMT-50: an opening's hands-on assignment on its own page: the link in the interviewers' approval email. */
export function HandsOnPage() {
  const { id = '' } = useParams()
  const [a, setA] = useState<HandsOn | null | undefined>(undefined)
  const [error, setError] = useState<string | null>(null)
  useEffect(() => {
    getHandsOn(id)
      .then(setA)
      .catch((e: Error) => setError(e.message))
  }, [id])
  return (
    <>
      <PageHeader
        title="Hands-on coding assignment"
        description={a ? `For ${a.jobTitle}. Check it and approve it, or ask for changes; on a call, make a candidate’s link and score them.` : undefined}
      />
      {error && (
        <div role="alert" className="alert alert-error">
          {error}
        </div>
      )}
      {a && (
        <>
          {a.canEdit && <Link to={`/jobs/${a.jobId}?tab=hands-on`}>← Back to the opening</Link>}
          <HandsOnPanel initial={a} />
        </>
      )}
    </>
  )
}
