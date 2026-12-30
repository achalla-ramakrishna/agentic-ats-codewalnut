# ADR-0056: One scoring standard, an independent check, and scorecards that stay

- **Status**: accepted; the cost changed with ADR-0057
- **Date**: 2026-12-28
- **Relates to**: ADR-0054 (the AI prepares a score sheet), ADR-0050 (one hiring flow, reviewers)

## Context

The AI's score sheet gave points to five areas, with nothing under them, so nobody could see where a point went, and two reviews of
the same work differed by a few points. CodeWalnut now has a written standard: 23 sub-points with their own weights, rules for what
can't be judged, and an independent check of every scorecard. A new review also replaced the last one, so a link someone had kept
opened something else.

## Decision

1. **One standard in one place**: `CodeReviewGuide` holds the five areas (30, 20, 15, 20, 15), their sub-points, the weights and what
   each looks at. The AI marks each sub-point with its finding, gap and place in the code; the app adds them up. The standard has a
   name (*December 2026*) that is printed on every sheet and changes with any weight.
2. **It counts from now on.** Sheets from before keep their score and have no sub-points; nobody's points are split afterwards.
3. **Missing isn't the same as not provable.** Full points when the code demonstrates it, a share when partly, none only when
   something asked for is missing or wrong. That nobody ran the code costs nothing; tests, runs and measurements have their own
   sub-points. One defect costs points once.
4. **No total that looks comparable when it isn't.** What wasn't asked for, or couldn't be judged, is labelled and left out of the
   points. Such a sheet says "61 of 85 points, no full score" everywhere, never "/100".
5. **An independent check (Aegis).** A second question, with its own instructions, gets the same code and the finished sheet and looks
   only for mistakes: facts, points that don't follow, scope, claims nobody verified. The app applies its corrections and shows what the
   points were. If the check can't be done, the sheet stays and says so.
6. **Every finished review stays**, with a number and its own address. Reading the work again makes the next version. A review without a
   sheet (running, failed, access blocked) is at most one per assignment and is tried again as itself.
7. **Evidence levels are kept apart**: written by the candidate, reported by them, run by GitHub's checks, run by one of us. Only the
   last makes a review "Tests verified", with who and what.
8. **The score never touches the candidate's status.** The step shows both, next to each other.

## Consequences

- A review costs about 1 to 1.50 US dollars instead of 0.50 to 1, and takes some minutes longer: the check reads all the code again.
- Sign-in, roles and admin pages have no sub-point of their own. The sheet reports them under the acceptance criteria and in the
  summary; insecure code costs points under security and configuration.
- For the Repair assignment the standard names no sub-points for the first area, so each of its ten tickets counts 3 points.
- Two scores can be compared when the standard and the task are the same. The app doesn't rank people by them.
