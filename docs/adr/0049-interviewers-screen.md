# ADR-0049: One screen for the interviewer, and the candidate never gets its link

- **Status**: accepted
- **Date**: 2026-12-24
- **Relates to**: ADR-0017 (interview feedback), ADR-0030 (AI interviews), ADR-0048 (rounds), INT-08, INT-44 to INT-49

## Context

An interviewer had a Meet invite and little else. The résumé, the AI interview review, the coding pull request and its
review, and earlier recordings were on different pages, most of which interviewers can't open. The feedback form asked
about the same six areas for every role and its answer wasn't a clear yes or no.

The Google Calendar invite can't carry a link to those details: the candidate is on the same event and reads the same text.

## Decision

1. **One screen per interview**, at the feedback form's address: Meet link, JD, candidate details, form. Not a second page.
2. **A separate email to the interviewers**, sent when it's booked, carries the link. The invite and every email to the
   candidate never mention it. The link needs a staff sign-in and is checked against that interview each time, so a
   forwarded link shows nothing to anyone else.
3. **Interviewers may open the AI review of someone they're interviewing, without pay.** Salary is asked in the AI
   interview, so hiding one field isn't enough: the server drops the answers and videos of that part, any other answer or
   sentence that mentions pay, and the reviewers' team notes. Hiding too much is preferred to showing too little.
4. **What to rate comes from the opening**, by rules: typed must-haves, else the JD's skills. The decision is Accepted or
   Rejected, stored in the existing values so earlier feedback keeps its meaning.
5. **Missing details warn, they don't block** a person who is booking. The Autopilot won't ask for an interview without a
   résumé.

## Consequences

- An opening without a JD gets general areas; the form says so.
- The résumé file is shown as the candidate wrote it, so it may contain their phone or email.
- Sentences about pay are found by words (salary, CTC, LPA, lakhs, ₹ …). A figure without any such word, outside the
  notice period and salary part of the interview, would not be caught.
- Whoever books must have connected Google, for the Meet link and the email. Otherwise the page says who wasn't emailed.
