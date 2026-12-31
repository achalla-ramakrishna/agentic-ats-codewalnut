# ADR-0060: Daily updates are written by the tracker and sent by a person

- **Status**: accepted
- **Date**: 2026-12-30
- **Relates to**: ADR-0050 (fewer screens), ADR-0058 (sharing), PIPE-65 to PIPE-68

## Context

At the end of the day CodeWalnut writes to its CEO about all candidates, and to each agency about the candidates that agency sent. Each
email is a table: candidate, status, what is next, notes. Writing them by hand took the end of every day, and what was written there
didn't find its way back to the candidates' records. An agency must never read about another agency's candidates, scores, pay or who
the client is. ATS Grove didn't know which agency a candidate came from.

## Decision

1. **The emails are made from the progress of the day** (PIPE-65 to PIPE-67), in a dialog on that box. There is no new page or menu.
2. **A person approves every email.** They can change every word, then see the email exactly as it goes out, and only from there send
   it, from their own Gmail. Only the version that was looked at can be sent, and one a day to each reader. Nothing is sent by a clock.
3. **There are two kinds of readers, and one never becomes the other.** A colleague hears about everyone, with phones, scores and the
   last note, and must be able to see candidates in ATS Grove, as must whoever is copied. An agency hears about its own candidates.
4. **A candidate has one agency** (`candidate.agency_id`, V79), set by a person. Every row is checked against it on saving and again on
   sending, whatever the page sends. An agency's draft has other words than ours: "Under review" instead of a decision that is still open, and no
   scores or notes. A text about pay or with the client's name is refused.
5. **What somebody adds to a candidate's notes for a colleague is kept on the candidate's record** when the email is sent, so the update
   and the tracker don't drift apart. An agency's notes are not our notes, so they stay in the email.
6. **What was sent is kept** (`daily_update`), with candidates by id only. Names and phones are looked up when it is shown.

## Consequences

- The first time, somebody has to say which candidates each agency sent. After that it is remembered.
- A name of another candidate typed into free text isn't noticed; that is what looking at the email is for.
- The client is recognised by its name in ATS Grove. A nickname isn't.
