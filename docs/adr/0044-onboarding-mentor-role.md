# ADR-0044: The Onboarding mentor role, and messages when the induction is planned

- **Status**: accepted
- **Date**: 2026-12-13
- **Relates to**: ADR-0033 (shared staff roles), ADR-0035 (modules and roles), ADR-0042 (Induction Program),
  ADR-0043 (reminders), ONB-35

## Context

Each new joinee has a CodeWalnut mentor who helps run their induction. Until now any staff member who could work
onboarding tasks could be picked as mentor, and nothing told the mentor or the new hire. The product owner asked for
a mentor role in Onboarding Grove: mentors upload the materials and schedule the trainings, and email and WhatsApp
messages go out when these things are planned. CodeWalnut's mentors are named people.

## Decision

1. **A new role, Onboarding mentor**, with a new capability `MENTOR_NEW_HIRES` (Onboarding module) plus
   `WORK_ONBOARDING_TASKS`. Company admins have it too. Only holders can be named a mentor, when a packet starts or
   later; a mentor named before this change keeps working.
2. **What a mentor can do stays per new hire**: on the packets they mentor, they schedule and move sessions, upload
   materials, add the recording, and review quizzes and exercises (as in ADR-0042). They see those new hires under a
   new **My new hires** page with progress and the next thing to do. Being a mentor does not show other packets.
3. **Messages when things are planned**, sent right after the change is saved, so a failed message never undoes it:
   - session scheduled or moved to a new time: email (from the person's Gmail, with the portal link) and WhatsApp to
     the new hire; the trainer and mentor already get the Google Calendar invite;
   - materials added: email and WhatsApp to the new hire naming the files;
   - mentor named: email to the mentor with a link to the induction, and email and WhatsApp to the new hire
     introducing their mentor (when a packet starts, only the mentor is emailed; the new hire gets their invite).
   WhatsApp goes only when WhatsApp Business is set up and the packet has a valid mobile number. What was sent is
   shown on the session ("Last message") or on the page, and is in the audit log.

## Consequences

- An admin gives each mentor the role under Users. Until someone has it, the mentor list is empty and the page says so.
- New hires get more messages: one per scheduled or moved session and per batch of materials, plus the reminders.
  Re-sending an invite for the same time sends nothing.
