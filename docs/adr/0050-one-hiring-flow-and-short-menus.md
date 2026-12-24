# ADR-0050: One hiring flow, one page per candidate, and a short menu for each role

- **Status**: accepted
- **Date**: 2026-12-24
- **Relates to**: ADR-0024 (stages), ADR-0033 (one sign-in), ADR-0047 (Autopilot), ADR-0048 (rounds), ADR-0049 (interviewer's
  screen), ASMT-54, ASMT-55, INT-50 to INT-53, OFR-10 to OFR-15, PIPE-54 to PIPE-57, ADM-18

## Context

The menu had grown to about twenty items for a recruiter, and what was known about one candidate was spread over a side
panel, seven tabs on the opening, and separate pages for tests, reviews, interviews and requests. People had to search for
the next thing to do. Coding reviews were a few numbers and a note. Nobody approved an offer, and HR had no role of its own
in hiring.

## Decision

1. **One flow**: 15 min call, AI interview (optional), coding assignment, in person interview, HR round, offer, Finance
   approval, offer sent, onboarding. The stages stay as they are; the flow is worked out from what happened, so a
   skipped step shows as skipped and nothing has to be kept in step by hand.
2. **One page per candidate** (`/candidates/{applicationId}`) with those steps, one button for the next one, and the
   profile, tests, messages and history behind tabs. It replaces the side panel; old links lead to it.
3. **Short menus.** The server gives each screen a parent. Screens without one are in the menu, the others are reached from
   their parent. Every screen keeps its address and its own permission check, so this changes where things are found, not
   who may see them. An opening has three tabs instead of seven.
4. **Reviewer and interviewer stay two roles.** A reviewer judges AI interviews and pull requests and never meets the
   candidate; an interviewer meets them on Google Meet. One person can have both and then sees both.
5. **HR is a hiring role without the candidate list.** HR sees a candidate once every interviewer accepted them. It holds
   the HR round, makes the offer, sends it and starts onboarding.
6. **Finance approves every offer** (the former Approver role). No threshold: a rule that fires sometimes is one people
   forget. The approval is for the figures that were approved, so changing them needs a new one, and nobody approves an offer
   they made.
7. **Onboarding stays in the same application** for now.

## Consequences

- "Offer sent" is set by sending an approved offer. By hand it is only for direct placements, where the client makes the
  offer, and for an admin recording an offer made outside ATS Grove. Adding or importing someone straight at that stage is
  still possible, for people hired before.
- Pay is on the offer's own page only. It is not in lists, emails to staff, notes, Home or the audit log.
- With no Finance user, admins are asked to approve. A single admin who also makes the offers can't approve their own.
- The Autopilot treats a person's 15 min call as the first step: it sends no AI Coffee Chat then and waits for the answer.
