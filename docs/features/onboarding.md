# Onboarding

| | |
| --- | --- |
| **ID prefix** | ONB |
| **Status** | In progress (first release) |
| **Chunk** | Onboarding module, phase 1 |
| **Owner** | TBD |
| **Related** | [offers-and-placements.md](offers-and-placements.md), [auth-and-users.md](auth-and-users.md), ADR-0032 |
| **Last updated** | 2026-12-12 |

## Summary

Onboarding is the second module of the product, next to hiring. When a candidate reaches Offer sent, an onboarding
coordinator starts a **packet** for them from a reusable **template**. The packet copies the template's tasks
(employment application form, payroll information, health insurance, laptop, accounts and access, training,
client onboarding) and the coordinator assigns each task to the person who does it. Each task owner works their
tasks from **My onboarding tasks**.

## Users

| Role | Uses this feature to |
| --- | --- |
| Onboarding coordinator (HR) | Manage templates; start packets; assign, reassign and add tasks; follow progress |
| Onboarding task owner (finance, insurance, IT, …) | See the tasks assigned to them and mark them done |
| Admin | Everything above |

## User stories

- **ONB-S1** As a coordinator, I want reusable templates so that similar hires get the same plan without retyping it.
- **ONB-S2** As a coordinator, I want to start onboarding from a candidate at Offer sent so that nothing is typed twice.
- **ONB-S3** As a coordinator, I want to assign each task to a person (payroll to finance, insurance to the insurance owner, laptop to IT) so that everyone knows what is theirs.
- **ONB-S4** As a task owner, I want one list of the tasks assigned to me, soonest due first, so that I don't miss a joining date.

## Requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| ONB-01 | Templates: name, description, active/archived, and an ordered list of at least one task. Coordinators create and edit them. | MVP |
| ONB-02 | Template task: title, description, kind (paperwork, payroll, insurance, laptop and equipment, accounts and access, team, training, client onboarding, other), an optional default assignee and an optional due offset in days from joining (−365…365). | MVP |
| ONB-03 | A seeded template "CodeWalnut engineer (India)" covers the employment form, documents, payroll, health insurance, NDA, laptop, access, buddy, induction, agentic engineering, great PRs and client onboarding. | MVP |
| ONB-04 | "Ready to onboard" lists candidates at Offer sent or Joined who have no packet (cancelled packets don't count). A candidate can have only one packet that is not cancelled. | MVP |
| ONB-05 | Starting a packet copies the template's tasks. Each task gets the template's default assignee unless the creator picks someone else; due date = joining date + offset. The packet records its creator and the template's name at that moment. | MVP |
| ONB-06 | Coordinators can add tasks to a packet, change a task's title, description and due date, and edit the hire's details. Moving the joining date moves open tasks' due dates by the same number of days. | MVP |
| ONB-07 | Only coordinators assign and reassign tasks. A task can go to any active CodeWalnut staff member (any role except AI interview reviewer only), ADR-0033. | MVP |
| ONB-08 | My onboarding tasks: the tasks assigned to me in packets that are not cancelled, open first then by due date, with the hire, role, client and joining date. The assignee (or a coordinator) sets status (to do, in progress, done, not needed) and a note; finishing records who and when. | MVP |
| ONB-09 | A packet is completed when every task is done or not needed and goes back in progress if one is reopened. A cancelled packet can't be changed. | MVP |
| ONB-10 | Email or WhatsApp to an assignee when a task is assigned or falls due. | v1 |
| ONB-11 | New-hire portal (ADR-0037): the new hire signs in with Google using the email on their packet, sees their joining, their own steps, how the team is getting ready and their contact. Tasks are done by staff or by the new hire; a new-hire task lists what it asks for (text, date or a document). The new hire uploads a document or writes in their own words, the assistant reads it, and they check and save; nothing is saved before they confirm. ID numbers are never asked for or kept as text. Coordinators copy an invite and see when the new hire last opened the portal and what they shared; the owner of a task of the same kind sees it too. | MVP |
| ONB-12 | Packs (client, role, location) layered on a template; organisation scoping for other customers. | v1 |
| ONB-13 | One person can hold hiring and onboarding roles; Recruiter, Hiring manager, Account manager, Interviewer and Approver can also work onboarding tasks assigned to them (ADR-0033). | MVP |
| ONB-14 | The sidebar groups entries under Hiring, Onboarding and Admin when a person sees more than one module; the Users page groups roles the same way. | MVP |
| ONB-15 | Onboarding dashboard for coordinators: overall completion, who is at risk and why (overdue tasks, or joining within 7 days under 70%), who joins in the next 14 days, packets behind a straight-line pace to the joining date, time to onboard (median, fastest, slowest over 90 days), and open work by task type, owner and client. Each hire links to their packet. | MVP |
| ONB-16 | Questions: the new hire asks anything about joining and gets an answer from the company's onboarding handbook and their own packet, with the source named; if it isn't there, they are told so and who to ask. Coordinators write the handbook (Onboarding handbook page). | MVP |
| ONB-17 | Invite sent automatically: when a packet starts (or its email is added or corrected later) and the new hire has a step to do, the coordinator's Gmail emails them their portal invite, listing their steps. If it can't go (Google not connected, Gmail error), the packet still starts and shows why, with Connect Google and Send invite; Send again re-sends it, and a copy is offered for WhatsApp. | MVP |

## Business rules

- Template edits never change packets already started; packets keep their copy of the tasks.
- A default assignee who later loses the task-owner role is left unassigned when a packet starts, rather than failing.
- Task owners see only their own tasks, never the whole packet or other people's notes.
- Every create, assignment, update and cancellation is audited.
- A new hire sees only their own packet and its new-hire tasks; staff tasks show title, owner's first name and status, never notes.
- The new hire's answers are audited as which items changed, never the values.

## Edge cases & failure states

- Starting a second packet for the same candidate → 409 with the candidate's name.
- Archived template → can't start packets (409).
- Assigning to someone without an onboarding role → 400 with the reason.
- Changing another person's task as a task owner → 403 and an audit entry.

## Acceptance criteria

- **ONB-AC1** Given a template whose payroll task defaults to the finance owner, when a coordinator starts a packet and assigns the laptop to IT, then payroll is assigned to finance, the laptop to IT and the rest are unassigned.
- **ONB-AC2** Given tasks assigned to finance and IT, then each sees only their own under My onboarding tasks.
- **ONB-AC3** Given all tasks done or not needed, then the packet shows Completed.

## Data

`onboarding_template`, `onboarding_template_task`, `onboarding_packet`, `onboarding_task` (V33).

## API

`GET /onboarding/options`, `GET|POST /onboarding/templates`, `GET|PUT /onboarding/templates/{id}`,
`GET /onboarding/ready`, `GET|POST /onboarding/packets`, `GET|PUT /onboarding/packets/{id}`,
`POST /onboarding/packets/{id}/cancel`, `POST /onboarding/packets/{id}/invite`, `POST /onboarding/packets/{id}/tasks`,
`PUT /onboarding/packets/{id}/tasks/{taskId}/assignee`, `PATCH /onboarding/packets/{id}/tasks/{taskId}`,
`GET /onboarding/my-tasks`, `GET /onboarding/dashboard`, `GET /onboarding/packets/{id}/documents/{documentId}`,
`GET|POST /onboarding/handbook`, `PUT|DELETE /onboarding/handbook/{id}`.

New hire (candidate session): `GET /portal/onboarding`, `POST /portal/onboarding/tasks/{taskId}/read` (nothing saved),
`POST /portal/onboarding/tasks/{taskId}/documents`, `PUT /portal/onboarding/tasks/{taskId}/answers`,
`POST /portal/onboarding/packets/{packetId}/ask`.

## Out of scope

Payroll or HRMS integration, the readiness academy and knowledge features (see the product plan).

## Open questions

- [ ] Product name for the suite (see the product plan).
- [ ] Who holds the Onboarding task owner role at CodeWalnut (finance, insurance, IT).

## Change log

| Date | Change |
| --- | --- |
| 2026-12-12 | First release: templates, packets from templates, assignment, My onboarding tasks (ONB-01…ONB-09). |
| 2026-12-12 | Same sign-in for both modules: staff roles work onboarding tasks; sidebar and roles grouped by module (ONB-07, ONB-13, ONB-14; ADR-0033). |
| 2026-12-12 | Onboarding dashboard (ONB-15): `GET /api/v1/onboarding/dashboard`, coordinators and admins only. |
| 2026-12-12 | New-hire portal and handbook (ONB-11, ONB-16; ADR-0037). The starter template gains four new-hire tasks. |
| 2026-12-12 | The portal invite is emailed automatically when a packet starts (ONB-17; ADR-0039). |
