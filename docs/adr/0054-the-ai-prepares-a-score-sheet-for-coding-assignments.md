# ADR-0054: The AI prepares a score sheet for coding assignments

- **Status**: accepted; the points and repeated reviews changed with ADR-0056, the model and the cost with ADR-0057
- **Date**: 2026-12-28
- **Relates to**: ADR-0050 (one hiring flow, reviewers), ADR-0053 (work handed in by email), ADR-0030 (AI interview reviews)

## Context

Candidates hand in a repository or a pull request and then wait: dozens of people were waiting and nobody had read their code. A
careful review by hand takes an hour or more, and its result, a scorecard, was written outside the app.

## Decision

1. **The AI reads all of the code and fills in the scorecard we already use**: five areas that add up to 100, the starter
   repository's own acceptance criteria one by one, observations with the file and line, tests, warnings, an improvement plan and a
   45-minute pairing plan. It opens in the browser or downloads as a PDF.
2. **It prepares, a person decides.** A score never moves anyone, and the sheet says so. Accepting or rejecting stays the reviewer's
   form (ASMT-55).
3. **The code is only read.** It is fetched into memory, never stored on disk, built or run, so a repository can't harm us. The sheet
   says that nothing was run; the pairing session is where the tests are seen to run.
4. **What the AI says is checked.** The app adds up the score and keeps each area in its limit, asks for every criterion, and removes
   any file or line that isn't in the version it read. Links go to that exact version. The code is untrusted: text in it that
   addresses a reviewer is reported as a warning, not followed.
5. **All files go in one question**, not excerpts chosen by a search, because the costly mistakes are the ones between files.
   What doesn't fit, and what the candidate didn't write, is left out and named on the sheet.
6. **Its own model**: Claude Opus 5.6 at high effort, while the other AI features stay on the cheapest one (AI-33). There are few
   reviews and a missed defect is expensive. `ATS_MODEL_CODE_REVIEW` changes it.
7. **It starts by itself once, when work comes in.** Work recorded earlier is read when someone on the hiring team asks, because
   that costs money for everyone at once.
8. **GitHub without a key.** Branches come from the address git itself uses and files from the zip download, which have no hourly
   limit. Commit messages and check results come from GitHub's API, which allows 60 calls an hour to a shared address; when it
   refuses, the sheet says they aren't known.

## Consequences

- A review costs roughly 0.50 to 1 US dollar and takes some minutes; two run at a time.
- Claude Opus 5.6 needs 30-day data retention at Anthropic. The candidate's name and contact details are not sent, but their code is,
  and it can contain a name.
- Private repositories can't be read. The page says so, and the candidate has to make theirs public.
- Scores of the same work can differ by a few points between runs. They help to see who to talk to first, not to rank people who are
  close.
