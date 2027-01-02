# ADR-0062: One hiring process, which Scout runs up to the first call

- **Status**: accepted
- **Date**: 2027-01-02
- **Relates to**: ADR-0026 (job portal imports), ADR-0047 (the Autopilot), ADR-0061 (Scout prepares, a person presses), INT-60 to INT-62

## Context

Every opening had its own rules, and the steps began with a call by a person. Most candidates waited for that call: hundreds had applied,
few had a date, and every step waited for somebody to press a button. Results were there, but nobody had said what passes. Most
applicants come from a job portal without a résumé, and asking for one cost a week each and lost many.

ADR-0061 says that Scout prepares and a person presses, and that letting it do something without a click is a decision of its own.

## Decision

1. **One process for all openings**, in this order: résumé check, AI interview, coding assignment, 15 min call, in person interview, HR
   round, offer. What candidates can do alone comes before what takes a person's time.
2. **A number passes a test** (match 50%, AI interview 60, code 70), and each step has a time limit. They are constants in
   `HiringProcess`, not settings: rules that differ by opening were what nobody could follow.
3. **Scout does the steps before the call without a click**, where somebody of the hiring team turned it on. That is the exception to
   ADR-0061, for these actions only: sending the two tests, one reminder each, asking for a résumé, for access to the code or for call
   times, booking the 15 min call, and putting on hold. In the chat Scout still prepares and a person presses.
4. **Scout never rejects.** Too low or no answer means on hold (since 2 January 2027 called the talent pool, INT-66, and
   after one more reminder, INT-65), which nobody is told and anybody can undo. A rejection stays a person's.
5. **No résumé doesn't stop a good profile.** The ATS writes one from what the portal gave, marked as its own work, and the tests say the
   rest. It is never treated as the candidate's résumé.
6. **Off by default, and shown before it is on**: the same code that acts lists what it would do, with names.
7. **Limits on email**: working hours, 40 a run, 200 a day, one opening for each person.

## Consequences

- The older Autopilot (ADR-0047) stays for openings Scout doesn't run. On one opening only one of them works.
- A wrong score holds somebody back without a person looking. Two scores that disagree go to a person, holds are listed by name in the
  opening's log and in the digest, and the whole team can take anybody off hold.
- A score is not the whole of a person: the numbers decide who is tested further, and people decide from the call on.
- Code is scored by the AI as soon as it is handed in, which costs a few cents each.


## Addendum (INT-63): both tests together

Candidates didn't know which test they would do first, and waiting for the AI interview's score before the code added days. Scout now sends the coding assignment straight after the AI interview, while that isn't taken yet, and scores whichever arrives first. The pass marks and the order in which a person's time is spent don't change: the call needs both tests passed. The résumé check still comes first, so only candidates who pass it get tests.
