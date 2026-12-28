# ADR-0053: The app reads the hiring mailbox and calendar by itself

- **Status**: accepted
- **Date**: 2026-12-28
- **Relates to**: ADR-0047 (Hiring Autopilot and its Google account), ADR-0050 (one hiring flow)

## Context

A good part of the hiring happens in Gmail and Google Calendar: assignments are sent by hand, candidates answer with a link
to their work, and calls are booked in the calendar. The app didn't know, so its pages were wrong and people kept two lists.

## Decision

1. **One connected account is the source**: the one the Autopilot already uses. No mailbox of a single user is read because
   they signed in; whoever connects the account allows Gmail and Google Meet on Google's own page, each one read-only
   (`gmail.readonly`, `meetings.space.readonly`; the calendar scope was there).
2. **It checks on opening the app and every hour of the working day** (9:30 am to 6:30 pm India time; until 29 December 2026
   three times a day). On opening is when someone looks; the fixed times cover the hours when nobody does. This replaces reading the inbox every 30 minutes. A check runs in the background, one per company, and the
   page shows what it knew until then.
3. **It records facts, people decide.** Sent, handed in, booked, moved, cancelled, declined and who joined are facts. Passed,
   rejected and on hold are not, even when a meeting took place or an email sounds clear. The one stage it sets is Selected
   for interview when an in person interview is booked, exactly as booking in the app does.
4. **It emails nobody and writes nothing to Google.** The only email stays the one 2-day extension, where a person turned
   the Autopilot on for that opening.
5. **Rules, not AI, find assignments, work and interviews**: subjects, links to our repositories and to GitHub, the guests'
   addresses. They are the same every time and can be tested. Emails stay untrusted data (ADR-0047).

## Consequences

- What is booked or sent from other people's accounts is only known if the connected account is invited or copied.
- Google keeps who joined a call for 30 days, and names people without their address, so the app shows the names as they are
  and draws no conclusion from them.
- The Google Cloud project needs the Gmail API and the Google Meet REST API. Without one of them, the other parts still work and
  the pages say what is missing.
