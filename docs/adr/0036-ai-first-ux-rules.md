# ADR-0036: AI-first UX rules

- **Status**: accepted
- **Date**: 2026-12-12
- **Relates to**: docs/ux-rules.md, ADR-0021 (Ask ATS), ADR-0023 (actions confirmed as cards)

## Context

The product's users increasingly prompt an AI rather than fill in forms. New hires should finish their part of
onboarding in minutes, on a phone, and get answers to their questions without waiting for HR.

## Decision

Adopt the 18 rules in `docs/ux-rules.md` for every module. The ones that shape code most:

- Every screen's actions are reachable from the assistant (rule 1), and every action is an API with the same
  permissions and audit log, so agents can use it (rule 17).
- The assistant proposes, a person confirms on a card (rule 3), as Ask ATS already does (ADR-0023).
- Fields are pre-filled from what the product already knows (rule 2); forms shrink to confirmation cards.
- Flows have a target time to done, which is measured (rule 16).

## Consequences

- Reviews of new screens check them against the rules; a screen that only works by filling a form needs a reason.
- The new-hire portal (next phase) is built as a conversation with confirmation cards, not as forms.
