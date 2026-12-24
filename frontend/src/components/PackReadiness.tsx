import { useEffect, useState } from 'react'
import { packReadiness, type InterviewRound, type PackReadinessRow } from '../api/interviews'

/** INT-47: before booking, what the interviewer won't find in the candidate pack. Says so; doesn't block. */
export function PackReadiness({ applicationIds, round }: { applicationIds: string[]; round: InterviewRound | null }) {
  const [rows, setRows] = useState<PackReadinessRow[] | null>(null)
  const ids = applicationIds.join(',')

  useEffect(() => {
    let current = true
    packReadiness(ids, round)
      .then((r) => current && setRows(r))
      .catch(() => current && setRows(null))
    return () => {
      current = false
    }
  }, [ids, round])

  if (!rows || rows.length === 0) return null
  const lacking = rows.filter((r) => r.missing.length > 0)
  if (lacking.length === 0) {
    return (
      <span className="muted" role="status" style={{ fontSize: 13 }}>
        ✓ The interviewers will have everything from the earlier rounds.
      </span>
    )
  }
  return (
    <div className="alert alert-info" role="status">
      <strong>Not ready yet.</strong> The interviewers would go in without:
      <ul style={{ margin: '4px 0 0', paddingLeft: 18 }}>
        {lacking.map((r) => (
          <li key={r.applicationId}>
            {rows.length > 1 && `${r.candidateName}: `}
            {r.missing.join(', ')}
          </li>
        ))}
      </ul>
    </div>
  )
}
