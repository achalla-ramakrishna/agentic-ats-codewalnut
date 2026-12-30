import { useEffect, useState } from 'react'
import { packReadiness, type InterviewRound, type PackReadinessRow } from '../api/interviews'

/** INT-47, INT-57, INT-58: before booking, what the interviewers are emailed, what isn't there yet and who is copied. It never blocks. */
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
  return (
    <div className="alert alert-info" role="status">
      <strong>Emailed to the interviewers, never to the candidate</strong>
      <ul style={{ margin: '4px 0 0', paddingLeft: 18 }}>
        {rows.map((r) => (
          <li key={r.applicationId}>
            {rows.length > 1 && `${r.candidateName}: `}
            {r.has.length > 0 ? r.has.join(', ') : 'Nothing from the earlier steps yet'}
            {r.missing.length > 0 && <span className="muted"> (not there yet: {r.missing.join(', ')})</span>}
          </li>
        ))}
      </ul>
      {rows[0].copied.length > 0 && <div style={{ marginTop: 4 }}>Copied: {rows[0].copied.join(', ')}.</div>}
      {rows.some((r) => r.missing.length > 0) && <div style={{ marginTop: 4 }}>You can still book.</div>}
    </div>
  )
}
