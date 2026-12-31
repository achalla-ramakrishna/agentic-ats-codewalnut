# ADR-0061: Scout prepares, a person presses

- **Status**: accepted
- **Date**: 2026-12-31
- **Relates to**: ADR-0021 (Ask ATS), ADR-0023 (actions behind a click), ADR-0050 (fewer screens), ADR-0058 (one page to find people), ASK-11 to ASK-13

## Context

The hiring team wants to say what should happen and have it picked up, instead of looking for the screen that does it. ATS Grove already had
an assistant, Ask ATS, that answers questions and proposes six kinds of actions, but it was one entry in a menu, it couldn't do the steps
people ask for most (send an assignment, arrange a call), and it had a different name on every page. ATS Grove is also to be offered to other
companies and to recruiting firms, with the agent as a part of it that has a name.

## Decision

1. **The agent is called Scout, with 🧭, everywhere.** ATS Grove is the application; Scout works in it, with what ATS Grove knows, and speaks
   for itself. The code, the tables and the addresses keep "ask": renaming them helps nobody.
2. **Scout is where people already are**: in a small chat at the bottom right of every page (first at the top of Home; moved the same day,
   ASK-14, so it is at hand everywhere and takes no room on Home), and in the team chat. No page or menu was added.
3. **Scout prepares and a person presses.** Everything that sends, books or changes is a card with *Do it*, whatever the wording of the
   instruction. An AI can misread "Asha passed" and a candidate can't unread an email. The first line on Home is made without the AI, so
   opening the page costs nothing.
4. **An action is the service behind the screen, run as the person.** Nothing is allowed through Scout that isn't allowed on the page. It is
   checked when prepared and again when done, in a transaction of its own.
5. **Scout never guesses who, when or why.** The interviewer, the time and the reason for a rejection come from the person; if one is missing it
   asks. Offers stay on their screen.
6. **In the chat Scout talks to the hiring team only.** Not to candidates or clients, and what it answers isn't shown to interviewers who were
   added to a chat, since it may tell them what others wrote before they gave their own feedback. The buttons are for whoever asked.

## Consequences

- Every question costs a call to the AI (`ATS_MODEL_ASK`, else `CLAUDE_MODEL`); a question in the chat costs the same as on Home.
- A new action needs a type in `AskActionService`, its check, its run, and a label on the card.
- Letting Scout do some things without a click (a reminder, for instance) would be a new decision, for each kind.
