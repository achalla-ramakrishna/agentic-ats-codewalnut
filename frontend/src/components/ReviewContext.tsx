import { resumeUrl, type JobBrief, type ResumeBrief } from '../api/aiReviews'

/**
 * Beside the AI interview (AINT-39): what to judge the answers against (the role's must-haves and nice-to-haves, and
 * the full JD) and the candidate's résumé (the file, and the projects and experience the AI read from it).
 */
export function ReviewContext({ inviteId, job, resume }: { inviteId: string; job: JobBrief; resume: ResumeBrief | null }) {
  const noLists = job.mustHaves.length === 0 && job.niceToHaves.length === 0
  return (
    <div className="stack review-context" style={{ gap: 12 }}>
      <section className="card stack" style={{ gap: 6 }} aria-label="Job description">
        <strong>📋 {job.title}: what to look for</strong>
        {noLists ? (
          <p className="muted" style={{ margin: 0, fontSize: 13 }}>
            No must-haves set for this opening yet. Ask the recruiter to add them on the opening’s details tab; the full JD is below.
          </p>
        ) : (
          <>
            <div>
              <span className="review-context-label">Must have</span>
              <ul className="review-context-list">
                {job.mustHaves.map((m) => (
                  <li key={m}>{m}</li>
                ))}
              </ul>
            </div>
            {job.niceToHaves.length > 0 && (
              <div>
                <span className="review-context-label">Nice to have</span>
                <ul className="review-context-list muted-list">
                  {job.niceToHaves.map((m) => (
                    <li key={m}>{m}</li>
                  ))}
                </ul>
              </div>
            )}
          </>
        )}
        {job.description && (
          <details open={noLists}>
            <summary className="muted" style={{ fontSize: 13, cursor: 'pointer' }}>
              Full job description
            </summary>
            <div style={{ whiteSpace: 'pre-wrap', fontSize: 13, marginTop: 6 }}>{job.description}</div>
          </details>
        )}
      </section>

      <section className="card stack" style={{ gap: 6 }} aria-label="Résumé">
        <div className="row" style={{ justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
          <strong>📄 Résumé</strong>
          {resume?.fileName && (
            <a className="btn btn-secondary btn-sm" href={resumeUrl(inviteId)} target="_blank" rel="noreferrer">
              Open {resume.fileName.toLowerCase().endsWith('.pdf') ? 'PDF' : 'file'}
            </a>
          )}
        </div>
        {!resume ? (
          <p className="muted" style={{ margin: 0, fontSize: 13 }}>No résumé on file for this candidate.</p>
        ) : (
          <>
            {(resume.currentRole || resume.headline) && <div style={{ fontSize: 14 }}>{resume.currentRole ?? resume.headline}</div>}
            {resume.education && <div className="muted" style={{ fontSize: 13 }}>🎓 {resume.education}</div>}
            {resume.projects.length > 0 && (
              <div>
                <span className="review-context-label">Projects</span>
                <ul className="review-context-list">
                  {resume.projects.map((p, i) => (
                    <li key={`${p.name}-${i}`}>
                      <strong>{p.name}</strong>
                      {p.summary && <> — {p.summary}</>}
                    </li>
                  ))}
                </ul>
              </div>
            )}
            {resume.experience.length > 0 && (
              <div>
                <span className="review-context-label">Experience</span>
                <ul className="review-context-list">
                  {resume.experience.map((x, i) => (
                    <li key={`${x.organisation}-${i}`}>
                      <strong>{[x.role, x.organisation].filter(Boolean).join(', ')}</strong>
                      {x.period && <span className="muted"> · {x.period}</span>}
                      {x.summary && <div style={{ fontSize: 13 }}>{x.summary}</div>}
                    </li>
                  ))}
                </ul>
              </div>
            )}
            {resume.skills.length > 0 && (
              <div className="muted" style={{ fontSize: 13 }}>
                <span className="review-context-label">Skills</span> {resume.skills.join(' · ')}
              </div>
            )}
            {!resume.headline && resume.projects.length === 0 && resume.experience.length === 0 && (
              <p className="muted" style={{ margin: 0, fontSize: 13 }}>The AI hasn’t read this résumé yet; open the file.</p>
            )}
          </>
        )}
      </section>
    </div>
  )
}
