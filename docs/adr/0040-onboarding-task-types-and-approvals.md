# ADR-0040: Task types, files and AI-assisted approval of onboarding tasks

- **Status**: accepted
- **Date**: 2026-12-12
- **Relates to**: ADR-0032 (onboarding module), ADR-0034 (one platform, many companies), ADR-0037 (new-hire portal),
  ONB-18…ONB-24

## Context

Onboarding tasks were "mark done and it's done". The product owner asked for typed tasks with descriptions and
attachments, packets that have a name and can take extra tasks, an approver for each task and a super admin who
approves, and for approval to be easy rather than a second round of busywork. The agreed design is in the product
plan's "Tasks and approvals" section; this records the parts that are costly to change.

## Decision

1. **Task types are company data** (`onboarding_task_type`). Each has a name, one of the built-in groups (payroll,
   IT equipment, client…), an approval level and an optional approver and backup. Every company gets ten defaults
   (HR, Finance, Insurance, Infra, IT access, Client, Legal, Team, Training, Other). Templates and tasks point to a
   type; the task keeps its built-in group too (copied from the type) so the dashboard, the portal and earlier rules
   keep working unchanged.
2. **Three approval levels**, set by the type and overridable per task: *no approval*; *AI-checked*, approved
   automatically when every check passes and undoable for 24 hours; *a person approves*, shown with the AI's checks.
   Defaults: Finance, Client and Legal need a person; HR, Insurance, Infra and IT access are AI-checked; Team,
   Training and Other need none.
3. **What "done" means** is a short list on the template task. When a task is marked done, the AI checks each line
   against the note, the new hire's answers and the attached proof, and says which passed and why. With no list there
   is nothing to check. If the AI can't run, the check fails safe: the task waits for a person. Without an API key a
   simple word match stands in and says so.
4. **Who approves.** The task's named approver, else the type's, plus the type's backup; with none named, the
   company's admins. Admins (`SIGN_OFF_ONBOARDING`) can approve anything. **Nobody approves a task they completed.**
   Approvals waiting more than two working days are flagged to admins; there is no separate escalation job.
5. **New status `WAITING_APPROVAL`.** It is not finished: the packet completes only when every task is done or not
   needed. Sent-back tasks return to *in progress* with the reason. For the new hire, a task waiting for approval
   counts as done for them ("being checked").
6. **One Day-1 sign-off per packet** by an admin, once every task is finished, from a summary of what was done and
   how it was approved. Reopening a task clears the sign-off.
7. **Files** are uploaded once (`onboarding_file`, bytes in the database, 10 MB, PDF/Office/text/images) and referred
   to from the template task (forms and policies) or the packet task (proof of the work). A packet copies only the
   template's files. Files are visible to coordinators, the task's owner and whoever may approve it.
8. **Packets have a name** (default "New hire · role · client") and can stack **add-on templates** after the main
   one, skipping tasks whose title is already there. Coordinators can **describe tasks in a sentence** for the AI to
   draft (nothing is saved until they add them) and see **suggestions**: tasks earlier packets for the same client had
   that this one doesn't.

## Consequences

- Most tasks close without a person, but every automatic approval is visible and reversible for a day.
- Finance, client and legal work always has a second pair of eyes; self-approval is impossible.
- Files in the database are simple and company-scoped but grow the database; move to object storage if volume grows.
- Approval by email, Slack or WhatsApp buttons, daily digests and an escalation job are not built yet.
