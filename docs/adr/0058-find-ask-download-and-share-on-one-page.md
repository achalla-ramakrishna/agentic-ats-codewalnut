# ADR-0058: Finding, asking, downloading and sharing are one page

- **Status**: accepted
- **Date**: 2026-12-29
- **Relates to**: ADR-0021 (Ask ATS), ADR-0023 (its actions), ADR-0050 (fewer screens), PIPE-62 to PIPE-64, ASK-10

## Context

CodeWalnut wants to know at any moment what is happening with a candidate, with filters, a question to the AI, a PDF and a way to
share it. Candidates could only be filtered by tracker stage. Ask ATS was a page of its own that few people found, and it knew
neither the hiring steps nor the coding scores. CodeWalnut had also asked for fewer menus and pages.

## Decision

1. **Everything is on Candidates.** One box finds a person or asks the AI; the answer stands above the list. The hiring team has no
   separate Ask ATS entry any more. People who can't see candidates (interviewers, HR, Finance) keep it.
2. **"What is happening" is worked out, not stored.** It comes from the same records as the hiring steps each time the page opens, so
   it can't fall behind. Filters on step, who has to act, score or silence therefore load everyone who matches the rest, in a fixed
   number of database questions however many people there are.
3. **The AI is asked only when somebody presses Ask AI**, as each question costs money. Typing never sends anything to it.
4. **Pay is taken out before the AI sees anything**, sentence by sentence, at the one place every lookup passes, and again from PDFs
   and shared answers. An instruction to the AI alone would not be enough. A sentence too many may go.
5. **Sharing is an email with a PDF from the sender's own Gmail, to colleagues who can see candidates themselves.** There are no
   public links. A link in the email opens the app, where the reader's own permissions decide what they see.
6. **A shared answer is a copy** (`shared_answer`, V78), because a chat stays private to its owner (ASK-04) and may be deleted. Only
   whoever shared it and the people it was sent to can open it.

## Consequences

- A PDF that was sent can't be taken back, and shows what the sender could see, scores included. It says it is for the hiring team only.
- Pay written in an unusual way could still get through; `PayWords` is the place to add it.
- With many thousands of candidates the filters would need a stored summary. With today's hundreds they don't.
