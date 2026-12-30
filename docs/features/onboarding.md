# Onboarding

| | |
| --- | --- |
| **ID prefix** | ONB |
| **Status** | Moved to its own app, Onboarding Grove (ADR-0059) |
| **Related** | ADR-0059, [auth-and-users.md](auth-and-users.md) (AUTH-24, AUTH-25), [offers-and-placements.md](offers-and-placements.md) (OFR-13) |
| **Last updated** | 2026-12-30 |

Onboarding packets, tasks, the induction program and the new hires' own pages are in **Onboarding Grove**, which has its own
repository, sign-in and database. The requirements ONB-01 to ONB-48 and their history are kept there, in
`docs/features/onboarding.md`.

What is left here:

- Old onboarding links open a page that leads to the same page in Onboarding Grove (AUTH-24).
- The onboarding roles open nothing and can't be given (AUTH-25).
- An accepted offer links to Onboarding Grove (OFR-13).
- The old onboarding tables stay in the database. The app neither reads nor changes them.

## Change log

| Date | Change |
| --- | --- |
| 2026-12-30 | Onboarding left this app (ADR-0059) |
| 2026-12-30 | The last packets moved, opening in Onboarding Grove without copying a code (ONB-48, ADR-0052) |
| 2026-12-26 | Packets can move to Onboarding Grove with a one-time code; the copy here is locked (ONB-48, ADR-0052) |
| 2026-12-12 | First release (ADR-0032) |
