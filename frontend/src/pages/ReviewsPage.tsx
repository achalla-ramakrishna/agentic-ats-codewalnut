import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { reviewQueue } from '../api/aiReviews'
import { listTakeHomes } from '../api/takeHome'
import { useCan } from '../auth/AuthContext'
import { TakeHomeList } from '../components/TakeHomeList'
import { PageHeader } from '../components/ui'
import { AiReviewsPage } from './AiReviewsPage'

/**
 * Everything a reviewer checks, in one place (ASMT-54): AI interviews and coding pull requests. A reviewer never meets
 * the candidate; interviews on Google Meet are under My interviews.
 */
export function ReviewsPage() {
  const [params, setParams] = useSearchParams()
  const team = useCan('VIEW_CANDIDATES')
  const [waiting, setWaiting] = useState<{ ai: number; coding: number } | null>(null)

  useEffect(() => {
    Promise.all([reviewQueue(), listTakeHomes()])
      .then(([ai, coding]) =>
        setWaiting({ ai: ai.interviews.filter((r) => !r.mine).length, coding: coding.filter((c) => c.status === 'SUBMITTED').length }),
      )
      .catch(() => setWaiting({ ai: 0, coding: 0 })) // each list says itself what went wrong
  }, [])

  // Opens on whatever is waiting: the coding tab when only pull requests are.
  const chosen = params.get('show')
  const show = chosen === 'coding' || (chosen !== 'ai' && waiting?.ai === 0 && waiting.coding > 0) ? 'coding' : 'ai'
  const tab = (key: 'ai' | 'coding', label: string) => (
    <button type="button" role="tab" aria-selected={show === key} onClick={() => setParams({ show: key }, { replace: true })}>
      {label}
      {waiting && waiting[key] > 0 ? ` (${waiting[key]} to review)` : ''}
    </button>
  )
  return (
    <div className="stack">
      <PageHeader
        title={team ? 'Reviews' : 'My reviews'}
        description="AI interviews to check and coding pull requests to review. What you decide goes to the hiring team and the interviewer."
      />
      <div className="tabs" role="tablist" aria-label="What to review">
        {tab('ai', 'AI interviews')}
        {tab('coding', 'Coding pull requests')}
      </div>
      {show === 'ai' ? <AiReviewsPage embedded /> : <TakeHomeList />}
    </div>
  )
}
