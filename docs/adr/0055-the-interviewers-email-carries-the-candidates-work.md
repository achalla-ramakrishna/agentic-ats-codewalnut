# ADR-0055: The interviewer's email carries the candidate's work

- **Status**: accepted
- **Date**: 2026-12-28
- **Changes**: ADR-0049, decision 2 (the email held one link and nothing else)
- **Relates to**: INT-46, INT-47, INT-57, INT-58, ASMT-58

## Context

Each interviewer gets their own email with a link to the candidate's details. Interviewers want the work itself at hand: the résumé, the AI
interview, the pull request and the AI's reading of the code, without signing in first.

## Decision

1. **The same email carries it.** The résumé and the AI score sheet are attached; the pull request, both AI scores and their summaries are in the
   text. The link to the page stays, for the rest and for the feedback form. It names the candidate's email address too, which the page keeps
   out (INT-08): the interviewer meets it on the calendar invite and in the résumé anyway.
2. **Never on the calendar invite.** The candidate is on it and would get the files.
3. **Only what that interviewer may open on the page**, so nothing about pay, and only to people who can open the page.
4. **What isn't there doesn't block**: the email names it.
5. **The hiring team is copied**: whoever books, and the people an admin ticked under Users. A list of people instead of free addresses, so a
   copy can only go to active staff who see candidates, and it ends with their role.
6. **Files go to Gmail's upload address**, which takes messages up to 35 MB. A résumé is at most 10 MB.

## Consequences

- A copy of the résumé and of the score sheet stays in the interviewer's mailbox after the interview. The ATS can't take it back or see who
  opened it; the email asks them not to forward it. The audit log says how many files were sent.
- Someone taken off an interview keeps what they were already sent.
- The email reader skips every email the app sent itself: a copy with a résumé would otherwise look like an application.
