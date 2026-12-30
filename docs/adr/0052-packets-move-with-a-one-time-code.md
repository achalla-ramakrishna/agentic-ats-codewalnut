# ADR-0052: Packets move from the ATS with a one-time code

- **Status**: accepted
- **Date**: 2026-12-26
- **Relates to**: ADR-0032 (onboarding), ADR-0050; the decision to make Onboarding Grove its own app

## Context

Onboarding Grove is its own app with its own database, but the ATS holds packets that are in the middle of their work:
notes, approvals, held induction sessions, and possibly bank and ID documents. They have to arrive complete, once, and
without anyone working on two copies.

## Decision

1. **App to app, not through a file.** A file on someone's computer would hold the new hire's personal details. An admin
   gets a code in the ATS and enters it in Onboarding Grove, which collects the packet over HTTPS.
   *Changed on 2026-12-30:* nobody copies the code any more, because people mixed the two apps up. The button in the ATS opens
   Onboarding Grove with the code after the `#` of the address, which browsers don't send to a server; the page takes it out
   of the address and shows the packet. Bringing it in stays a click. Entering a code by hand still works.
2. **The code is the permission**: 192 random bits, stored only as a hash, for one packet, for 15 minutes, once. A new
   code replaces the earlier one. Only people with `SIGN_OFF_ONBOARDING` (admins) get one.
3. **All or nothing.** Onboarding Grove saves everything in one transaction and only then asks the ATS to finish. The ATS
   compares a fingerprint and refuses if the packet changed meanwhile; then nothing is saved. A stored field that
   Onboarding Grove doesn't know also stops the move.
4. **The ATS keeps its copy, locked**, as a cancelled packet with the date and the new address. Every rule that keeps
   cancelled packets quiet (no edits, reminders, invites or portal) already applies. An admin can open it again.
5. **Records keep their ids and dates.** People are matched by email and task types by name; what is missing is created.
   Nobody becomes an admin this way.
6. **Nothing is sent by itself.** An open packet arrives with its invite marked *not sent*, so HR decides when the new
   hire gets the new address.

## Consequences

- Both apps read the same record names. `packet-move-sample.json` is the same file in both repositories and tests on each
  side compare it with the real records, so a new field has to be added in both.
- Templates, the handbook, Autopilot settings and its activity log don't come along; only packets do.
- When onboarding is removed from the ATS, this goes with it.
