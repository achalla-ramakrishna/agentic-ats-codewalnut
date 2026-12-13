# ADR-0041: Steps, checklists and AI readiness plans for onboarding

- **Status**: accepted
- **Date**: 2026-12-13
- **Relates to**: ADR-0037 (new-hire portal), ADR-0040 (task types and approvals), ONB-26…ONB-28

## Context

Onboarding is meant to make a new engineer productive from Day 1: agentic engineering, raising great pull
requests, the tech stack, the client's culture, processes, stakeholders and domain, the project's architecture,
where to go at the client for the laptop and ID card, and a CodeWalnut mentor. The product owner asked for these as
tasks with sub-tasks, for a tab panel that moves from one step to the next instead of a long vertical list, and for
the AI to fill in the content.

## Decision

1. **Steps are a label on each task** (`step`, up to 60 characters), not a table of their own. A packet or template
   shows its steps as tabs in the order of each step's first task. Tasks from before steps fall into a step that
   follows from their kind (paperwork, laptop and access, client and domain, ...). Renaming or adding a step is
   editing a task; no separate list can drift out of step with the tasks.
2. **Sub-tasks are a checklist on the task** (`subtasks_json`, at most 20 items). A template keeps the titles; a
   packet task also keeps who ticked each item and when. Editing the list keeps what was already ticked for items
   that stay. Sub-tasks have no owner, due date or approval of their own; anything that needs those is a task.
3. **Ticking.** Staff tick on their own tasks (coordinators on any); the first tick moves the task to in progress, and
   marking it done stays a separate step so the owner can add a note or proof for the AI check. For the new hire,
   ticking the last item finishes the step (then the usual approval applies), because their learning tasks have
   nothing else to hand in.
4. **Readiness plans.** HR gives the client, project, role, tech stack, notes on the client's office and the areas
   to cover; the AI drafts steps, tasks and checklists, using the company's handbook articles and the tasks earlier
   hires for the same client had. The tech stack becomes one task per part of the system ("Front end: React",
   "Back end: Spring Boot", "Database: MongoDB"). Nothing is saved until HR keeps tasks, either in a template (a
   reusable client add-on) or in a packet being started. Without an API key, or if the AI fails, a built-in plan
   with the same steps is used and labelled as such.
5. **Leaving template tasks out.** When starting a packet, HR can leave any template task out. A readiness plan
   added at the start leaves out the template's generic learning tasks in the steps it covers (for example the
   generic tech-stack task once React, Spring Boot and MongoDB tasks are added), and the extra tasks are placed in
   their steps in the template's order.
6. **CodeWalnut's starter template** becomes a readiness plan in nine steps: Paperwork, Your mentor, Laptop, ID and
   access, Agentic engineering, Great pull requests, Tech stack, Client and domain, Architecture, Day 1. Learning
   tasks are done by the new hire before Day 1. Packets already started keep their tasks and get steps only.

## Consequences

- Steps are free text, so two spellings make two tabs; the editors suggest existing steps to avoid that.
- The order of steps follows task positions; moving a step means moving its first task.
- What the AI plans is a draft: it can be generic for a client the company knows little about. It gets better as
  the handbook grows and more hires for the client are onboarded.
