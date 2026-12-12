# ADR-0032: Onboarding is a module of this app, with packets copied from templates

- **Status**: accepted; partly superseded by ADR-0033 (staff roles can be given onboarding tasks)
- **Date**: 2026-12-12
- **Relates to**: docs/features/onboarding.md (ONB), ADR-0002 (clients as records), ADR-0013 (view as)

## Context

The product has two modules: hiring (the ATS) and onboarding, with more to come (for example learning). When a
candidate is offered, HR needs a workflow of tasks for that hire (employment form, payroll, health insurance,
laptop, access, training, client onboarding), each done by a different person. Similar profiles join repeatedly,
so the plan must be reusable.

## Decision

- **Same application, same deployment.** Onboarding lives in this codebase and the same Railway service. It reuses
  Google sign-in, users, capabilities and `AccessPolicy`, the audit log, view-as and the candidate data, so
  starting onboarding from an offered candidate needs no re-entry.
- **Two new roles, two new capabilities.** *Onboarding coordinator* (`MANAGE_ONBOARDING`, `WORK_ONBOARDING_TASKS`)
  runs templates and packets; *Onboarding task owner* (`WORK_ONBOARDING_TASKS`) works assigned tasks. Existing ATS
  roles are unchanged, so people like the insurance or finance owner get only what they need.
- **Packets copy tasks from a template.** A packet stores its own tasks, not a link to the template's, so editing a
  template never rewrites a hire already in progress. Default assignees and due offsets carry over; the creator
  can override assignees when starting and afterwards.
- **Assignment is a coordinator's decision.** Only coordinators assign; tasks can only go to people with an
  onboarding role, so nobody gets work they can't see.

## Alternatives considered

- **A separate onboarding service.** Rejected for now: it would duplicate sign-in, users, audit and candidate data
  for one team's use. The module boundary (own tables, service, controller, capabilities) keeps a later split open.
- **Packets that reference template tasks live.** Rejected: a template change would silently change every packet.
- **Giving every staff role task access.** Rejected: it would add onboarding to every menu and let tasks go to
  people who never asked for them.

## Consequences

- One deploy ships both modules; the navigation shows each person only the module parts their roles allow.
- Multi-tenancy for other customers (organisation scoping) is still to do and will need an ADR superseding
  ADR-0002 decision 1; the onboarding tables are new and simple to scope when that happens.
- Notifications to assignees and a new-hire portal are follow-ups (ONB-10, ONB-11).
