import { Link } from 'react-router-dom'
import type { Job } from '../api/tracker'
import { StageBar } from './StageBar'
import { Badge } from './ui'
import { useStages } from './useStages'

/** One opening at a glance (JOB-13): who it's for, how many are needed, and how far its candidates have come. */
export function OpeningCard({ job }: { job: Job }) {
  const stages = useStages()
  const reached = stages.filter((s) => !s.exit && (job.stageCounts[s.key] ?? 0) > 0)
  return (
    <li className="opening-card">
      <div className="opening-card-top">
        <Link to={`/jobs/${job.id}`}>{job.title}</Link>
        <Badge tone={job.status === 'OPEN' ? 'primary' : 'neutral'}>{job.status.replace('_', ' ').toLowerCase()}</Badge>
      </div>
      <p className="muted">{[job.client?.name ?? 'CodeWalnut', job.hiringTypeLabel, job.location].filter(Boolean).join(' · ')}</p>
      <p className="opening-card-count">
        <strong>{job.total}</strong> candidate{job.total === 1 ? '' : 's'}
        {job.openings ? <span className="muted"> · {job.openings} needed</span> : null}
      </p>
      <StageBar job={job} />
      {reached.length > 0 && (
        <ul className="opening-card-stages" aria-label="Where they are">
          {reached.map((s) => (
            <li key={s.key}>
              {s.label} <strong>{job.stageCounts[s.key]}</strong>
            </li>
          ))}
        </ul>
      )}
    </li>
  )
}
