# ADR-0042: The Induction Program

- **Status**: accepted
- **Date**: 2026-12-13
- **Relates to**: ADR-0005 (calendar), ADR-0037 (new-hire portal), ADR-0040 (approvals), ADR-0041 (steps), ONB-29…ONB-33

## Context

Every new joinee should go through a proper induction before Day 1: live training on agentic engineering, great pull
requests, the tech stack, the client's culture and stakeholders, the domain and the architecture. The product owner
asked for the Induction Program to be one task with many sub-tasks, conducted for every new joinee on a schedule,
with Google Meet invites, materials that mentors upload and share, Fathom recordings kept for reference, quizzes and
exercises handed in through the platform, and the progress on the onboarding dashboard.

## Decision

1. **One task, many sessions.** A packet's Induction Program is an ordinary task (`induction = true`, type Training,
   step "Induction program"). Its sub-tasks are **sessions** in their own table (`induction_session`), because a
   session has far more than a checklist item: a trainer, a time and Meet invite, materials, a recording, a quiz with
   the new hire's result, and an exercise with its review. A template marks one task as the induction; its checklist
   lines are the session names. The task finishes itself when every session is done, and reopens if one is undone.
2. **Done means learned.** A session is done when it was held, its quiz (if any) is passed and its exercise (if any)
   accepted.
3. **Who works on it.** Coordinators run it. The packet has a named **mentor** (active staff who can work onboarding
   tasks), who can also add and remove sessions. Each session has a **trainer**, who edits that session only. Both
   see their work under My onboarding tasks and on a page for that hire's induction. AI interview reviewers can't be
   mentors or trainers.
4. **Google Meet** invites go from the Google account of whoever schedules, through the existing calendar client, to
   the new hire, the trainer and the mentor. Moving the time updates the same event; removing it cancels it.
   Sessions without a time are spread one per working day before the joining date, and move with it.
5. **Recordings are links, not files.** The Fathom share link is kept, with an optional transcript that the AI
   sums up for the next hire. Video stays in Fathom. Materials are files (the onboarding file store, 10 MB each).
6. **Quizzes** are multiple choice, marked by the server, with a pass mark (70% by default) and unlimited retries.
   The right answers never reach the portal. The AI drafts questions from the session's description, transcript
   summary and material names; nothing is saved until the trainer saves. Without AI, starter questions for the
   standard topics are used.
7. **Exercises** take a written answer and/or an https link. The AI reviews the answer first against "what a good
   answer has"; the trainer or mentor then accepts it or sends it back with a comment. Only a person accepts.
8. **Knowledge builds up.** A new session copies the newest earlier session with the same name, from the same client
   first: its description, trainer, materials, quiz and exercise. Earlier recordings of the same session are listed
   for the new hire and the trainer, same client first.
9. **Dashboard.** For each active hire: sessions done, quizzes passed, exercises accepted, the next session, and
   whether sessions left exceed working days left. Across hires, by session name: average quiz score, retries and
   exercises sent back, to show where people struggle.
10. **CodeWalnut's starter template** gets the Induction Program as its own step before the self-study steps, with
    six sessions. Packets already started can add it from the packet page.

## Consequences

- One more table, three columns; no change to existing tasks. The induction task obeys the usual approval rules of
  its type (Training: none).
- A trainer must be onboarding-capable staff; outside trainers would need a staff account.
- Quiz answers and exercise text are company data in the platform, like other onboarding answers. Recordings remain
  wherever Fathom keeps them; the platform stores only links and an optional transcript.
