# ADR-0057: Code reviews run on the cheapest model

- **Status**: accepted
- **Date**: 2026-12-29
- **Relates to**: ADR-0054 (the AI prepares a score sheet), ADR-0056 (one standard, an independent check)

## Context

A review of a candidate's code ran on Claude Opus 5.6 and cost about 1 to 1.50 US dollars. One starts by itself for every coding
assignment that comes in, and dozens of people hand one in. CodeWalnut found that too expensive and asked for the lowest price.

## Decision

1. **Code reviews use `CLAUDE_MODEL`, Claude Haiku 5.5 unless it is set**, like every other AI feature (AI-33). Its tokens cost a
   fortieth of Opus 5.6's while a question stays under 100,000 tokens, and an eighth above that.
2. **Nothing else changes** (but see *First comparison*): the same questions, the same standard, the same effort and the independent check. The app still adds up
   the points and removes files and lines that don't exist.
3. **The slower queue at half price (the Batch API) isn't used.** It would save another cent or two a review, and people would wait
   an hour or more for a sheet that now takes minutes.
4. `ATS_MODEL_CODE_REVIEW` still picks another model, without a code change.

## Consequences

- A review costs an estimated 3 to 5 US cents, and up to about 50 cents for the largest work it reads. The tokens of each review are kept with it.
- A smaller model can miss defects or judge less evenly. A person decides, as before, and What's new says to open the code behind a
  finding first.
- Scores made by the two models aren't exactly comparable. Finished scorecards keep their score; nobody is scored again by itself.

## First comparison

The same day both models read the same version of one hand-in. Haiku gave 79 and Opus 73. Haiku missed two faults in the page that Opus
found and the code confirms: *Next* went past the last page the API accepts, and a failed first load also said that nothing matched. "Check
the error states" was too general for it. Both questions, the review and the independent check, now name four cases to work through on the
page: the last pages, a failed first request, a failed later request and a slow old answer. They fall under the sub-points for pagination and
for state and failure handling, so the standard and its weights stay as they are. One hand-in says little about how far the models differ.
