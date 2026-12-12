# ADR-0039: The new hire's invite is emailed automatically

- **Status**: accepted
- **Date**: 2026-12-12
- **Relates to**: ADR-0006 (email from the staff member's own Gmail), ADR-0037 (new-hire portal), ONB-17

## Context

ADR-0037 left the invite to HR: copy a message and send it by hand. That is a step people forget, and it delays
the new hire's start on their part of onboarding. The product owner asked for the invite to go out automatically
when a packet starts.

## Decision

1. **When.** A packet starts with its invite *pending*. It is emailed as soon as the packet is active, has the new
   hire's email and has at least one step for the new hire. If the email is missing at the start, it goes when HR
   adds it; if HR corrects the email, it goes again to the new address. Changing anything else never re-sends it.
2. **How.** By email, from the Gmail of the coordinator who made the change (ADR-0006), so replies reach a person.
   It names the company, the joining date, the new hire's steps (not the staff tasks), the portal link and the
   Google account to sign in with. WhatsApp stays a copy-and-send option: the WhatsApp Business API only allows
   approved templates to someone who hasn't written first, and there is no approved invite template yet.
3. **Never blocks the packet.** The email is sent after the packet is saved, in its own transaction. If it can't
   go (Google not connected, Gmail error), the packet is kept and shows "The invite wasn't sent" with the reason,
   a Connect Google button where that is the cause, and Send invite. Sent invites show to whom, when and from whom,
   with Send again.
4. **Audit.** `ONBOARDING_INVITE_SENT` and `ONBOARDING_INVITE_NOT_SENT`, with the channel only; the email body is
   not logged.
5. Packets started before this have no invite status; nothing is sent for them unless HR sends it or changes the
   email.

## Consequences

- New hires usually hear from us within seconds of the offer turning into a packet.
- A coordinator without Google connected sees the problem on the packet straight away rather than finding out later.
- A WhatsApp invite needs an approved template first; then it can be added as a second channel.
