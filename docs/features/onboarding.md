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
| Onboarding mentor | Mentor new hires: run their induction (schedule sessions, upload materials, review quizzes and exercises) and follow them under My new hires |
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
| ONB-18 | Task types: each company has its own list (ten defaults), each with a built-in group, an approval level (none, AI-checked, a person approves) and an optional approver and backup. Admins manage them (Task types page). Template and packet tasks pick a type. | MVP |
| ONB-19 | Files: template tasks carry forms and policies; packet tasks also take proof of the work, added by the owner or a coordinator while the task is open. Up to 10 MB each, PDF, Word, Excel, text, CSV or images; visible to coordinators, the owner and the approvers. | MVP |
| ONB-20 | Done means and AI check: a template task lists what "done" means. Marking a task done runs the check against the note, the new hire's answers and the proof. With no approval it is done; AI-checked tasks whose checks all pass are approved automatically (undo within 24 hours), otherwise they wait for a person; tasks needing a person always wait, with the checks shown. | MVP |
| ONB-21 | Approvals: approvers see what waits for them with the checks (My tasks, and an Approvals page for admins), and approve, send back with a reason or undo the AI's approval. "Approve all that passed" approves only tasks whose checks all passed. Nobody approves a task they completed; waits over two working days are flagged. | MVP |
| ONB-22 | Day-1 sign-off: the packet shows how ready the hire is (done, approved by the AI or a person, sent back, waiting, still to do); once every task is finished an admin signs off Day 1 once. Reopening a task clears it. | MVP |
| ONB-23 | Building a packet: it has a name (default "New hire · role · client"), can stack add-on templates after the main one without duplicate tasks, and coordinators can describe tasks in a sentence for the AI to draft and then add the ones they keep. | MVP |
| ONB-24 | Suggestions: on a packet with a client, tasks that earlier packets for the same client had and this one doesn't, most common first, each with one-click Add. | MVP |
| ONB-25 | Starting a packet takes the new hire's name, personal email, mobile number (digits, spaces and + only; prefilled from the candidate), role, client and joining date. For each template task the coordinator picks who does it and who approves it and can attach documents; extra tasks can be added in the same step with a type, owner (staff or the new hire), approver, due date, what "done" means and documents. The same approver and documents are offered when adding a task later. | MVP |
| ONB-26 | Tasks are grouped into steps (e.g. Paperwork, Your mentor, Agentic engineering, Great pull requests, Tech stack, Client and domain, Architecture, Day 1). Templates, packets and the new hire's portal show the steps as tabs, one at a time, with progress per step and Previous/Next. | MVP |
| ONB-27 | A task can have a checklist of sub-tasks. The task's owner ticks items (the first tick starts the task); the new hire's step is finished when they tick the last item. Editing the checklist keeps what was ticked. | MVP |
| ONB-28 | HR can build a readiness plan with AI from the client, project, role, tech stack and client office: steps, tasks and checklists for the mentor, agentic engineering, great PRs, each part of the stack, the client's culture, stakeholders and domain, the architecture and Day 1 at the client. It uses the handbook and earlier hires for the same client, and is kept in a template or added when starting a packet, where it replaces the template's generic learning tasks; any template task can be left out. Without AI a standard plan is used. | MVP |
| ONB-29 | Every packet can have an Induction Program: one task whose sub-tasks are live sessions (by default agentic engineering, great pull requests, tech stack, client culture and stakeholders, domain, architecture). Templates mark a task as the induction; its lines are the sessions. HR, the packet's mentor and each session's trainer work on it; the task finishes when every session is done. | MVP |
| ONB-30 | A session gets a Google Meet invite from the scheduler's Google account to the new hire, trainer and mentor; materials the trainer or mentor uploads; and the Fathom recording link, with an optional transcript the AI sums up. Unscheduled sessions are spread over the working days before joining. | MVP |
| ONB-31 | A session can have a multiple-choice quiz with a pass mark; the AI drafts questions for the trainer to edit. The new hire takes it in the portal and may retry until they pass; answers are never sent to the portal. | MVP |
| ONB-32 | A session can have an exercise; the new hire hands in an answer or a link, the AI reviews it first, and the trainer or mentor accepts it or sends it back with a comment. | MVP |
| ONB-33 | Trainers and mentors see their sessions under My onboarding tasks. The dashboard shows each hire's induction (sessions, quizzes, exercises, next session, behind) and, by session, where people struggle. New sessions reuse the last hire's content for the same client, and earlier recordings are offered. | MVP |
| ONB-34 | Induction session reminders: WhatsApp to the new hire a day and an hour before each scheduled session, automatically, when WhatsApp Business is set up and the packet has their mobile number. "Send reminder now" emails the new hire, trainer and mentor from the sender's Gmail and WhatsApps the new hire; without the API, a click-to-chat link. The session shows what was sent and why automatic reminders won't go (ADR-0043). | MVP |
| ONB-35 | The Onboarding mentor role. Only mentors (and admins) can be named a new hire's mentor, when the packet starts or later; the mentor is emailed with a link to the induction. Mentors run their new hires' induction (schedule sessions, upload materials, review quizzes and exercises) and see them under My new hires with progress and what to do next. When a session is scheduled or moved, materials are added, or a mentor is named, the new hire gets an email (from the sender's Gmail) and a WhatsApp (when WhatsApp Business is set up) (ADR-0044). | MVP |
| ONB-36 | Learning lives in the Induction program. Agentic engineering, Great pull requests, Tech stack training, Client induction, Domain training and Project architecture are sessions of one Induction task, not separate steps. Each template session has a description and materials that every new hire gets in their portal. The readiness plan adds sessions to the induction (stack sessions replace the generic one). The starter template gains "Create the company email ID", owned by whoever HR names (ADR-0045). | MVP |
| ONB-37 | The new hire's company email. The owner of the "Creates the company email" task (or a coordinator) adds the address to the packet, which finishes the task. From then on the new hire signs in to the portal with it; their personal email no longer opens it and the portal says which to use. They are told by email at their previous address and by WhatsApp, and later messages go to the company email (ADR-0046). | MVP |
| ONB-38 | ✉️ Email owner: on a packet, each open task with a staff owner has *Email owner*, and the packet has *Email all task owners* (one email per owner listing their open tasks). It goes from the coordinator's Gmail with the new hire, role, client, joining date, each task's due date and what to do, and a link to My onboarding tasks. Coordinators only; if Google isn't connected nothing goes and the page offers Connect Google. Audited. Sent when the coordinator clicks, not automatically (ONB-10 stays v1). | MVP |
| ONB-39 | **HR-driven workflow.** (1) Task owners are emailed automatically from HR's Gmail when a packet starts (one email per owner with all their tasks), when a task is added with an owner, and when HR saves a task with a new owner (ONB-46); the email links to My onboarding tasks (notes, files, proof) and, for the induction, its page. (2) Induction sessions: HR proposes up to three times (India time) and the trainer is emailed to pick one; on the induction page the trainer clicks a time, or *None of these work* with a note that is emailed to HR. (3) An accepted time becomes the Google Meet invite to the new hire, trainer and mentor: at once from the trainer's calendar when their Google is connected; otherwise HR clicks *Send Meet invites for accepted times*. The new hire is told as for any scheduled session (ONB-34). Badges show *Pick a time*, *Waiting for the trainer to pick*, *Trainer asked for another time* and *Time accepted · invite to send*. V50. | MVP |
| ONB-40 | **Clearer step view and task resources.** On a packet, a step tab shows only that step's tasks as compact rows (status icon, title, owner, due date, 📎 count, status); clicking a row opens that task's editor, one at a time. *+ Add tasks to <step>* reveals suggestions, describe-and-draft and the add form. Each task has **Resources**: links and videos (Google Docs, Loom, YouTube, Fathom, any https page; videos show 🎬) plus documents (*+ Attach a document*). Coordinators and the task's owner can add or remove links (owners on *My onboarding tasks*); links must be http(s). Stored as `onboarding_task.links_json` (V61). | Done |
| ONB-41 | **Onboarding Autopilot** (one per company; Onboarding page → 🤖 Onboarding Autopilot). Every 30 minutes, for each active packet, it emails from the shared Autopilot Google account (PIPE-43): task owners N days before and on the due date; the escalation list when a task is N days overdue; the new hire every 3 days about open portal steps (from 2 weeks before joining, once invited); approvers when a task has waited N hours; trainers who haven't picked a proposed induction time after a day, and sends Meet invites for accepted times; and a Day-1 readiness check N days before joining. Each reminder happens once (`onboarding_autopilot_action.ref_key`); a digest goes to the notify list at most every 12 hours. It never changes owners, cancels tasks or signs off Day 1. Tables V62. | Done |
| ONB-42 | **Outside task owners and follow-ups.** People outside the company's domains (a vendor's or new joiner's Gmail) can be added under Users as **Onboarding task owner**; they sign in with Google and see only *My onboarding tasks*. A candidate's or new hire's own sign-in address can't be made a user (it opens their portal); use another address. Owners are still emailed when they get a task (ONB-39); the Onboarding Autopilot follows up once if the task is still *To do* N days later (default 1; `onboarding_task.assigned_at`, V64). The per-task button is now **✉️ Send reminder** and the packet's **✉️ Remind all task owners**. | Done |
| ONB-43 | **Outside onboarding coordinators and mentors.** Addresses outside the company's domains may also be **Onboarding coordinator** and **Onboarding mentor** (as well as task owner and AI interview reviewer), e.g. partner HR or a mentor on a Gmail address. They sign in with Google and get only those onboarding rights; hiring and admin roles stay company-only. An outside coordinator sees every new hire's details, including ID documents and bank details (the Users page says so). | Done |
| ONB-44 | **Packet progress dashboard.** Each packet shows **📊 Progress** (collapsible) above Day 1. It has tiles for % done, days to joining (or since), overdue, waiting for approval and still open. Below them: progress bars by step and by owner (the new hire counts as one owner) with overdue counts, and a *Needs attention* list (overdue, sent back, waiting for approval, due within 2 days but not started, no owner). It also shows portal status (invited, last seen, their open steps), induction (held / scheduled / to schedule) and the Onboarding Autopilot's latest actions for this packet. Built from the packet, its induction and the Autopilot log; nothing new is stored. | Done |
| ONB-45 | **A Meet invite reaches the right people or doesn't go.** Every induction invite goes to the new hire the packet is for (their company email once there is one, otherwise the email on the packet) and to whoever runs the session: its trainer, plus the mentor if there is one. If the new hire's email is missing, or there is neither a trainer nor a mentor, nothing is sent (400) and the message says what to add; the session shows who the invite goes to, or what is missing, with the button off. A time the trainer accepts meanwhile is kept, and *Send Meet invites for accepted times* sends it once the packet is complete. | Done |
| ONB-46 | **One Save per task, which emails the owner.** On a packet, a coordinator fills in a task (title, step, type, *Done by*, due date, status, what to do, checklist, what "done" means, note) and clicks **Save**; nothing is stored or sent before that. If the task is still open and a staff member does it, saving a new owner or a change to the title, due date, what to do, checklist or "done" means emails that person, and the button says so (*Save and email Priya*). Changing only the note, step, type or status sends no email. The email about one task links straight to it (`/onboarding/my-tasks?task=<id>`) and says which Google address to sign in with; after signing in, the owner lands on that task and completes it there. If the email can't go, the task stays saved and the page says why. Typing that isn't saved is kept while other tasks are open and marked *Not saved*. Ticks, links, documents and approvals still save on their own. | Done |
| ONB-47 | **Invite colleagues to a session's Meet.** Whoever runs an induction session (a coordinator, the mentor or its trainer) can add up to ten colleagues under *Also invite*; coordinators pick them on the packet and *Use for all sessions* puts the same people on every session not held yet. They get the invite along with the new hire, the trainer and the mentor, each once; people who have since left are skipped. Adding someone sends nothing by itself: they are included when the invite is sent or moved. If Google isn't connected for the current sign-in, the session says so next to the button, with a *Connect Google* link. | Done |
| ONB-48 | **Move a packet to Onboarding Grove.** On a packet, an admin clicks *Move to Onboarding Grove*, which opens the packet there, ready to bring in, with a code that works once, for 15 minutes (shown to copy only when `ATS_ONBOARDING_URL` is empty). Onboarding Grove collects the packet with it: details, tasks, notes, answers, approvals, sessions, uploaded files and documents, and the people in them. Once everything has arrived, the copy here is locked, shows *Moved to Onboarding Grove* with a link, and sends nothing more; if the packet changed meanwhile, the move is refused. Task owners see on *My onboarding tasks* how many of theirs moved, and the new hire is pointed to the new address. An admin can use the copy here again. See ADR-0052. | Done |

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
- Sending a Meet invite without the new hire's email, or with nobody to run the session → 400 with what to add; no calendar event (ONB-45).
- Adding a guest who isn't active staff with onboarding access → 400; the guests stay as they were (ONB-47).
- Working on a packet that moved → 409 *This packet moved to Onboarding Grove*; a used, replaced or old code → 404 (ONB-48).
- Opening an emailed task that now belongs to someone else → My onboarding tasks says it isn't on your list (ONB-46).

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
`GET|POST /onboarding/handbook`, `PUT|DELETE /onboarding/handbook/{id}`,
`GET|POST /onboarding/types`, `PUT /onboarding/types/{id}`, `POST /onboarding/files`,
`POST /onboarding/packets/{id}/tasks/{taskId}/files`, `GET|DELETE /onboarding/packets/{id}/tasks/{taskId}/files/{fileId}`,
`GET /onboarding/templates/{id}/files/{fileId}`, `GET /onboarding/approvals`, `POST /onboarding/approvals/approve-many`,
`POST /onboarding/packets/{id}/tasks/{taskId}/approve|send-back|undo-approval`, `POST /onboarding/packets/{id}/sign-off`,
`POST /onboarding/packets/{id}/tasks/draft`, `GET /onboarding/packets/{id}/suggestions`.

New hire (candidate session): `GET /portal/onboarding`, `POST /portal/onboarding/tasks/{taskId}/read` (nothing saved),
`POST /portal/onboarding/tasks/{taskId}/documents`, `PUT /portal/onboarding/tasks/{taskId}/answers`,
`POST /portal/onboarding/packets/{packetId}/ask`.

## Out of scope

Payroll or HRMS integration, the readiness academy and knowledge features (see the product plan).

## Open questions

- [ ] Product name for the suite (see the product plan).
- [ ] Who holds the Onboarding task owner role at CodeWalnut (finance, insurance, IT).
- [x] Mentors at CodeWalnut: Kaiser, Harsha, Rabbani, Shashank and Vishnu (an admin gives them the Onboarding mentor role).

## Change log

| Date | Change |
| --- | --- |
| 2026-12-12 | First release: templates, packets from templates, assignment, My onboarding tasks (ONB-01…ONB-09). |
| 2026-12-12 | Same sign-in for both modules: staff roles work onboarding tasks; sidebar and roles grouped by module (ONB-07, ONB-13, ONB-14; ADR-0033). |
| 2026-12-12 | Onboarding dashboard (ONB-15): `GET /api/v1/onboarding/dashboard`, coordinators and admins only. |
| 2026-12-12 | New-hire portal and handbook (ONB-11, ONB-16; ADR-0037). The starter template gains four new-hire tasks. |
| 2026-12-12 | The portal invite is emailed automatically when a packet starts (ONB-17; ADR-0039). |
| 2026-12-12 | Task types, files, AI-checked and human approvals, Day-1 sign-off, packet names, add-on templates, drafting tasks from a sentence and suggestions (ONB-18…ONB-24; ADR-0040). |
| 2026-12-12 | Mobile number on the packet; approver, documents and extra tasks chosen while starting a packet (ONB-25). |
| 2026-12-13 | Steps as tabs, checklists on tasks, readiness plans built with AI, and template tasks that can be left out of a packet (ONB-26…ONB-28). |
| 2026-12-13 | The Induction Program: sessions with trainers, Meet invites, materials, recordings, quizzes and exercises; mentors; dashboard figures (ONB-29…ONB-33, ADR-0042). Packet tasks are edited as cards; the client is picked from a list. |
| 2026-12-13 | Induction session reminders by WhatsApp (automatic) and email ("Send reminder now") (ONB-34, ADR-0043). |
| 2026-12-13 | The Onboarding mentor role, My new hires, and email and WhatsApp to the new hire when sessions are scheduled, materials are shared or a mentor is named (ONB-35, ADR-0044). |
| 2026-12-13 | Learning steps folded into Induction sessions with template descriptions and materials; "Create the company email ID" task (ONB-36, ADR-0045). |
| 2026-12-13 | New hires switch to their company email once it is added to the packet (ONB-37, ADR-0046). |
| 2026-12-23 | Meet invites need the new hire's email and someone to run the session (ONB-45). Tasks on a packet are saved with one Save, which emails the owner a link to that task (ONB-46). |
| 2026-12-24 | Colleagues can be added to a session's Meet invite, and a missing Google connection shows next to the button (ONB-47). |
| 2026-12-26 | Packets can move to Onboarding Grove with a one-time code; the copy here is locked (ONB-48, ADR-0052). |
| 2026-12-30 | *Move to Onboarding Grove* opens the packet there; no code to copy (ONB-48, ADR-0052). |
