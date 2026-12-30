import { Link } from 'react-router-dom'
import type { StepCount } from '../api/openingDashboard'
import type { Job } from '../api/tracker'
import { HIRING_STEPS } from './hiringSteps'
import { Badge } from './ui'

/** One opening at a glance (JOB-13): who it's for, how many are needed, and how many candidates are at each step. */
export function OpeningCard({ job, steps }: { job: Job; steps?: StepCount }) {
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
      {steps && (
        <ul className="opening-card-steps" aria-label="Where they are">
          {HIRING_STEPS.map((s) => (
            <li key={s.key} className={steps[s.key] ? undefined : 'muted'}>
              {s.name} <strong>{steps[s.key] ?? 0}</strong>
            </li>
          ))}
        </ul>
      )}
    </li>
  )
}
