# ADR-0043: Reminders for induction sessions

- **Status**: accepted
- **Date**: 2026-12-13
- **Relates to**: ADR-0006 (email from the user's Gmail), ADR-0008 (WhatsApp), ADR-0034 (companies), ADR-0039
  (onboarding invite), ADR-0042 (Induction Program), ONB-34

## Context

Induction sessions only work if the new hire, the trainer and the mentor turn up. The product owner asked for
reminders on WhatsApp and email. Two limits shape the design:

- **Email** goes from the signed-in staff member's Gmail (ADR-0006). The Google token is kept in their session only,
  so a background job has no one to send as. There is no system mail account.
- **WhatsApp** can message someone who hasn't written first only through the one approved template (first name,
  role, one-line message), and only when WhatsApp Business is set up (ADR-0008).

## Decision

1. **Automatic WhatsApp to the new hire, a day and an hour before.** A job runs every 5 minutes
   (`ats.induction.reminder-ms`) and, for each scheduled session, sends the template message with the session's
   name, time (India) and Meet link: once from 24 hours before, and once from 65 minutes before. Each is recorded on
   the session (`reminder_day_at`, `reminder_hour_at`) and sent at most once; moving or cancelling the invite clears
   both. A session scheduled less than 3 hours ahead gets only the hour-before reminder. The job reads every company's
   sessions and sends each as the session's company (ADR-0034).
2. **Nothing is retried.** If a send fails, or WhatsApp isn't set up, or the packet has no valid mobile number, the
   reminder is still marked so the job doesn't try every 5 minutes; a late reminder is worse than none. The session
   page says why reminders won't go and offers the next two options.
3. **"Send reminder now"** on a scheduled session (trainer, mentor or coordinator): emails the new hire, the trainer
   and the mentor from the sender's Gmail (not the sender themselves), and WhatsApps the new hire when the API is
   set up. The new hire's email links to the portal. The page shows who sent the last reminder, when, and what it
   reached; it is also in the audit log (`INDUCTION_REMINDER_SENT`).
4. **"Remind on WhatsApp"** link when the API isn't set up: opens WhatsApp with the reminder ready to send from the
   person's own phone, as click-to-chat works elsewhere.
5. **Trainers and mentors rely on Google Calendar** for automatic reminders: they are guests on the Meet invite, so
   Google reminds them as their calendar settings say. Staff have no mobile number in the app.

## Consequences

- New hires get two WhatsApp reminders per session with no one doing anything, once WhatsApp Business is set up and
  the packet has their mobile number.
- Automatic **email** reminders are not sent. Adding them needs a server-side sender (a Google Workspace service
  account with domain-wide delegation, or an SMTP or transactional mail account) and a decision on which address
  they come from. That is a later choice; the reminder job is where it would plug in.
- Template messages are billed by Meta per conversation; two per session per new hire.
