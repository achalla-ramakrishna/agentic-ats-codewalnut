# ADR-0033: One person, one sign-in, both modules

- **Status**: accepted
- **Date**: 2026-12-12
- **Relates to**: ADR-0032 (supersedes its "Two new roles" note that existing ATS roles are unchanged, and its
  rejection of "Giving every staff role task access"), docs/features/onboarding.md (ONB-07, ONB-13, ONB-14)

## Context

At CodeWalnut the same people work in hiring and onboarding: a recruiter who offers a candidate often runs that
hire's onboarding, and an interviewer or hiring manager is the natural owner of the client-onboarding or
architecture-training task. ADR-0032 kept the hiring roles out of onboarding, so a recruiter could not be given a
task without an admin adding a second role, and the sidebar mixed both modules in one flat list.

## Decision

- **Every CodeWalnut staff role can be given onboarding tasks.** Recruiter, Hiring manager, Account manager,
  Interviewer and Approver also get `WORK_ONBOARDING_TASKS`: they see *My onboarding tasks* and can be assignees.
  Running onboarding (`MANAGE_ONBOARDING`: packets and templates) stays with the Onboarding coordinator and Admin.
- **AI interview reviewers stay limited.** They may be outside CodeWalnut (AINT-22) and get nothing new.
- **Roles from both modules combine.** A user holds any mix of hiring and onboarding roles; capabilities are the
  union, as before. The Users page groups roles by module so this is easy to set.
- **Navigation is grouped by module.** Each navigation entry carries its module (`HIRING`, `ONBOARDING`,
  `ADMIN`); the sidebar shows a heading per module once a person sees more than one.

## Alternatives considered

- **Keep onboarding roles separate and ask admins to add them.** Rejected: every recruiter would need a second
  role just to receive a task, which is the friction the user asked us to remove.
- **A module switcher (two apps behind one sign-in).** Rejected for now: one sidebar with sections is simpler and
  keeps "My onboarding tasks" one click away from hiring work.

## Consequences

- Staff see one extra sidebar entry, *My onboarding tasks*, usually empty until someone assigns them a task.
- Coordinators can assign tasks to any active staff member except AI interview reviewers.
