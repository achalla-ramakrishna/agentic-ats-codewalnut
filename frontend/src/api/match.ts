/** ASMT-60: how well somebody on a review list fits their opening, each of 100; null: not known yet. */
export interface Match {
  /** The order of the list. */
  points: number | null
  /** The résumé against the job description. */
  jobFit: number | null
  /** What the opening works with, in the résumé's projects; null once there is a code score. */
  projects: number | null
  aiInterview: number | null
  code: number | null
  /** Why they come last, e.g. Rejected. */
  closed: string | null
}

export const HOW_MATCHED =
  'Best match, of 100: the résumé against the job description counts 40, the AI interview 30 and the code they handed in 30 (without code, the projects on the résumé). What they haven’t done yet is left out.'

/** What the match rests on, in a few words. */
export const matchParts = (m: Match) =>
  [
    ['Job fit', m.jobFit],
    ['Projects', m.projects],
    ['AI interview', m.aiInterview],
    ['Code', m.code],
  ]
    .filter(([, n]) => n !== null)
    .map(([label, n]) => `${label} ${n}`)
    .join(' · ')

/** Highest first; what isn't known comes last. */
export const highest = (a: number | null | undefined, b: number | null | undefined) => (b ?? -1) - (a ?? -1)
