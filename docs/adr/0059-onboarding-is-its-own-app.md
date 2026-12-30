# ADR-0059: Onboarding is its own app and leaves this one

- **Status**: accepted
- **Date**: 2026-12-30
- **Relates to**: ADR-0032 (onboarding module), ADR-0033 (one sign-in for both), ADR-0038 (one workspace at a time), ADR-0044
  (mentor role), ADR-0052 (packets move with a one-time code). Replaces ADR-0038; ends the onboarding part of the others here.

## Context

CodeWalnut asked for hiring and onboarding as two applications, each with its own repository, and for the onboarding code to leave the
ATS once the new app works by itself. Onboarding Grove is live with its own users, sign-in and database, and packets were moved to it
one at a time (ADR-0052). Keeping a second copy here would let people work on a packet in the wrong place.

## Decision

1. **The onboarding screens, addresses, jobs and AI prompts are gone from this app.** So are the choice between two workspaces after
   signing in and the switch in the menu: the app is ATS Grove for everyone.
2. **Old links still lead somewhere.** `/onboarding/…` and `/welcome` from emails and bookmarks show one page, signed in or not, with a
   button to the same page in Onboarding Grove. Its address is `ATS_ONBOARDING_URL`.
3. **The onboarding tables stay, untouched.** No migration drops them, so nothing is lost if a packet has to be looked up. Nothing in
   the app reads or writes them.
4. **The three onboarding roles stay on the accounts that have them and open nothing.** They can't be given any more, only taken away.
   Someone who has no other role is told where onboarding is. The audit log keeps its old entries readable.
5. **An accepted offer leads to Onboarding Grove**: HR starts the packet there. The two apps share no data and no sign-in.

## Consequences

- Packets must be moved **before** this version goes live: the button that moves them is part of what is removed.
- HR types a new hire's details again in Onboarding Grove. Handing an accepted offer over automatically would be a new decision.
- The company setting *Onboard* has no effect here and is no longer shown.
- Dropping the old tables is a later migration, once CodeWalnut says the old packets aren't needed.
