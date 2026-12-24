# ADR-0048: Two named interview rounds, and only their interviewers owe feedback

- **Status**: accepted
- **Date**: 2026-12-24
- **Relates to**: ADR-0017 (interview feedback), ADR-0022 (workflow next steps), ADR-0047 (hiring Autopilot), INT-40 to INT-43

## Context

The hiring process is: a 15-minute call, the AI interview, a coding assignment, a 45-minute in person interview on Google
Meet whose feedback decides whether to go on, then the HR round. Interviews had no round, so the app couldn't tell
the in person one from HR's or suggest what comes next. Feedback was also expected from whoever organised the interview,
so an interview booked by a scheduler looked unfinished after the interviewer had answered.

## Decision

1. **An interview (and an interview request) can have a round**: `IN_PERSON` or `HR`, or none. A fixed pair, not a
   configurable list: these are the rounds a person runs today, and the next-step rules depend on their meaning.
   Interviews without a round, including every existing one, behave as before.
2. **In a round, the interviewers owe feedback, not the organiser or scheduler.** They can still read it, straight away.
   When nobody is listed, the organiser owes it.
3. **Asking is an email with a link**, sent from the Gmail of the person who clicks (or the Autopilot's account), only
   once the interview has started. The Autopilot asks when it ends and once more a day later.
4. **A yes suggests the HR round; it doesn't book it.** Feedback stays a record for people to decide on (INT rules).

## Consequences

- A third round needs a code change and a decision about what it leads to.
- Interviews already booked have no round, so the HR round isn't suggested for them.
- The Autopilot's personal interview is now the in person interview. It doesn't arrange the HR round.
