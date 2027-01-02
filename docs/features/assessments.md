# Tests and coding assessments

| | |
| --- | --- |
| **ID prefix** | ASMT |
| **Status** | Built-in tests done (first release); provider integration later |
| **Chunk** | 5 |
| **Owner** | TBD |
| **Related** | [pipeline.md](pipeline.md) |
| **Last updated** | 2026-10-04 |

## Summary

A coding assessment is CodeWalnut's main screening signal, so it is a built-in
stage: send a test from a provider or a take-home assignment, pull back the
score, and advance or flag automatically.

## Users

Recruiters send and review; Hiring Managers and interviewers read results.

## User stories

- **ASMT-S1** As a Recruiter, I want to send the right test for the role in one
  click so that screening doesn't stall.
- **ASMT-S2** As a Recruiter, I want candidates above the threshold advanced
  automatically so that good people move fast.

## Requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| ASMT-01 | Per job: assessment type (provider test or take-home), test id or assignment brief, pass threshold, deadline (days). | MVP |
| ASMT-02 | Provider integration (one of HackerRank / Codility / HackerEarth): send invite, receive score and report link via signed webhook. | MVP |
| ASMT-03 | Take-home: send brief and a submission link; candidate submits a GitHub repo URL; reviewer scores against a rubric. | MVP |
| ASMT-04 | Reminders at 24 h and 48 h before deadline; expired invites flagged. | MVP |
| ASMT-05 | Score ≥ threshold → auto-advance (configurable) or flag for review; below → flag, never auto-reject. | MVP |
| ASMT-06 | Result (score, max, percentile if given, report link) shown on the application and in the debrief. | MVP |
| ASMT-07 | Plagiarism / proctoring flags from the provider shown if available. | v1 |

### Built-in tests (shipped 2026-10-03, ADR-0011)

| ID | Requirement | Priority |
| --- | --- | --- |
| ASMT-08 | **Tests** page (`MANAGE_JOBS`): create a test (title, kind: aptitude / Java / Python / JavaScript / SQL / other, time limit 5–180 min, pass mark), add questions: one right answer, several right answers, or short answer, each with optional code, points and an explanation. | Done |
| ASMT-09 | **Draft with AI**: topic, level and count; drafted questions are labelled "AI draft — check it" until edited; marking ready asks for confirmation while unchecked drafts remain. Dev/demo use a built-in starter bank. | Done |
| ASMT-10 | Draft → **Mark ready** locks the questions; **Back to draft** only while nobody was sent it; **Duplicate** makes an editable copy; **Archive** hides it. | Done |
| ASMT-11 | **Send test** from the candidate drawer (`MANAGE_JOBS` + `MESSAGE_CANDIDATES`): pick a ready test, due in 1–7 days, optional note, by email and/or WhatsApp; the message with the link lands in the candidate chat. Needs the candidate's email; one open copy of the same test per candidate. | Done |
| ASMT-12 | The candidate opens the link, signs in with Google (same email), sees the rules and starts; the timer (server-enforced, 30 s grace) runs even if they close the page; answers save every few seconds; at zero, saved answers are submitted. Candidates never receive correct answers or their score. | Done |
| ASMT-13 | Scoring: all-or-nothing per question; short answers ignore case, spaces and quotes. Result = score / max, %, passed if ≥ pass mark. History notes "Test sent" and "Test submitted — 80%". | Done |
| ASMT-14 | Results: drawer (status, score, per-question answers for staff), opening Test column and **Passed a test** filter, AI suggestions (closest to selection orders by stage, then test, then match) and the AI assistant. | Done |
| ASMT-15 | Tests not started after 2 days are highlighted with **Remind**; expired ones can be reminded with 2 more days; staff can **Withdraw** a test. | Done |
| ASMT-16 | Code-writing questions run in a sandbox. | v1 |
| ASMT-18 | **Question bank** (Tests → Question bank, `MANAGE_JOBS`): questions by area, section, topic and difficulty, with pictures; filter, search, show answers, add your own (with a PNG/JPEG picture), edit, archive (ADR-0014). | Done |
| ASMT-19 | Built-in aptitude bank: 173 questions across Numerical ability (incl. data interpretation charts/tables), Logical reasoning (incl. clocks, Venn diagrams and non-verbal picture puzzles with picture options) and Verbal ability; 2 easy / 2 medium / 2 hard per generated topic. | Done |
| ASMT-20 | **AI drafts for the bank** wait in "Waiting for review" and are never used until a person approves or edits them; chart data from the AI is drawn by the app. | Done |
| ASMT-21 | **Build from bank**: presets (Quick screening, TCS NQT, Wipro NLTH, Cognizant GenC, Infosys) or a custom easy/medium/hard count per section; order easy → hard, by section, or shuffled; least-used questions first; shortages explained. Creates a draft test to check, then Mark ready and send as usual. | Done |
| ASMT-22 | **Add from the question bank** into any draft test. | Done |
| ASMT-23 | Candidates see section headings, pictures and picture options; results show the score per section. | Done |
| ASMT-26 | **Delete** a test only while nobody has started or submitted it; invites sent but not started are removed (their links stop working, with a warning first). Once taken, archive instead so results stay. Audited. | Done |
| ASMT-27 | **Built-in aptitude bank v2**: 26 topics × 50 questions (17 easy, 17 medium, 16 hard), answers from generators and solvers; a **topic guide** says what each topic covers with an example; the old 173-question bank is archived on start-up. | Done |
| ASMT-28 | **Build by topics**: tick topics, questions per topic, a difficulty mix and an order (easy → hard, hard → easy, topic by topic, shuffled), then create; per-level shortages explained. | Done |
| ASMT-24 | **Technical banks**: Java, Python, JavaScript, React, Angular and SQL, each with topics in three experience bands (Fundamentals for freshers, Applied for 1–3 years, Advanced for 3+ years), 792 hand-written questions with code snippets, presets per level, build by topics, AI drafts per area (ADR-0015). | Done |
| ASMT-30 | **Send to candidates** from a ready test: pick an opening, tick candidates (those already sent it, without an email, rejected or withdrawn can't be picked), set days to finish and email (WhatsApp via the Business API), and send to all at once with a result per candidate. **Copy link** on a sent test in the candidate's panel. Candidates still sign in with Google using their email. | Done |
| ASMT-31 | In an opening, the candidate panel has a **Send test** button at the top and a **Tests** tab (results, remind, copy link); with no ready test it links to the builder. | Done |
| ASMT-32 | **New test results**: when a candidate submits (or time runs out), the result shows as new — a count on **Tests** in the menu, a **New test results** list on the Tests page (Open goes to the candidate's Tests tab; Mark seen / Mark all seen), a "New result" badge in the candidate panel, and a note with the score in the candidate's team chat. A result stops being new when someone who manages tests opens its answers or marks it seen. No email: the app sends email only from a signed-in person's Gmail. | Done |
| ASMT-33 | **CS fundamentals** and **System design** banks (11 topics × 12 questions each), shared by every developer role. | Done |
| ASMT-35 | **Node.js**, **Testing & QA automation**, **DevOps & cloud** and **Data analytics** banks (11 topics × 12 questions each) and five new roles: Node.js backend, full-stack Node + React (MERN), QA automation engineer, DevOps / cloud engineer, data analyst. | Done |
| ASMT-34 | **Role tests**: Build from bank → By role: pick a role and a level (fresher, junior, mid, senior, lead); the test mixes the right areas and bands, and results show a score per area and band. | Done |
| ASMT-29 | **Coding questions**: candidates write a program (Java, Python, JavaScript or C++) in a code editor, run it on the sample tests (up to 30 times per question), and on submit it is graded in a sandbox (self-hosted Judge0, ADR-0016) against hidden tests, with points for each test passed. Staff write coding questions (samples, hidden tests, limits, starter code), try a solution against every test, and see the code with per-test results; **Grade again** if the runner was down. | Done |
| ASMT-36 | **Built-in coding problems**: 60 problems in 12 topics (basics, strings, arrays, hashing, two pointers, stacks, sorting, recursion, graphs, dynamic programming, greedy, heaps), in Build from bank → Coding with freshers / 1–3 years / 3+ years presets; developer role tests include one coding problem per level. | Done |
| ASMT-37 | **Integrity signals**: tab switches and pastes while the test is open, and the number of sample runs, shown to staff with the result as things to ask about (never an automatic penalty). | Done |
| ASMT-38 | **Data structures & algorithms bank**: 15 topics × 50 questions (17 easy, 17 medium, 16 hard), about a third of them code-reading questions in Java, Python, JavaScript or C++ that were each run to check the answer. Fundamentals (freshers and interns): complexity, arrays and strings, hashing, linked lists, stacks and queues, recursion, sorting and searching, and data structures in your language. Applied (1–3 years): trees, heaps, two pointers and sliding window, graphs. Advanced (3+ years): dynamic programming, greedy and intervals, tries, union-find and bits. In Build from bank with freshers / 1–3 years / 3+ years presets; developer role tests add DSA questions at fresher (fundamentals) and junior (applied) level, as does the graduate trainee test. | Done |
| ASMT-39 | **Software engineering intern screening**: role tests for the Java, Python and MERN tracks (fresher only; 75 minutes, pass 60%): aptitude (quant, logical, verbal), 7 questions on the track's language, a new **Web, APIs & tools** area (HTTP and REST, HTML/CSS, Git/Docker/Kubernetes basics), SQL including a new *Scenario queries* topic (second highest salary, manager joins, duplicates, top per group), DSA and one coding problem; MERN adds React and Node.js. A 30-question *Software engineering intern — aptitude* pattern. In Send to candidates, each candidate's background (Java, Python, MERN, Mixed) is read from their AI résumé reading (`GET /jobs/{id}/backgrounds`) and *Select everyone with a … background* ticks the matching ones; staff still review and send. | Done |
| ASMT-40 | **Tests list**: filter All / AI interviews / Tests, by status and by name; newest first with a Last changed column so copies can be told apart; tick several and **Delete or archive** them (never-sent ones are deleted, sent ones archived so answers stay; confirmed first); opening a test scrolls to it. | Done |
| ASMT-41 | **Delete archived tests for good** to free space: Status → *Archived* (or Show archived), tick them (*Tick all shown*) → *Clean up N ticked*, or open one → *🗑 Delete for good*. Removes the test with every candidate's answers, scores, AI interview videos (files too), AI reviews and reviewers' verdicts; says how many videos and how much space was freed. Only archived tests (archive first); confirmed first; recruiters only; audited. The candidates stay in their openings. | Done |
| ASMT-42 | **Extend the due date** for candidates who haven't taken a test or AI interview: in the opening's AI interview ranking, *Tick everyone who hasn't taken it* (or tick some) → *📅 Extend due date* → days (default 15) → *Extend*. Not-started and past-due invites open again until 23:59 India time that many days from today; started or submitted ones are skipped and named. Optionally emails each their link and the new date (the reminder email; needs Google connected). Recruiters only; audited. API `POST /tests/extend` {inviteIds, days}. | Done |
| ASMT-43 | **WhatsApp the link**: opening → 🎥 AI interview → tick candidates → *💬 WhatsApp link*, or *💬 WhatsApp them the link* right after sending. Each person gets their own link, the time it takes, how to sign in and the due date. Without the WhatsApp Business API each click opens WhatsApp (Web or app) with the message typed in; with it, *Send to all*. Only open invites (past due → extend first); needs the candidate's mobile number; saved in the candidate's chat; audited. API `POST /tests/{id}/whatsapp`. | Done |
| ASMT-50 | **Hands-on coding assignment** (opening → 💻 Hands-on). (1) *Draft from the job description*: the AI writes a realistic client-style feature for the role's must-haves (template without an AI key: a booking service for Java/full-stack, a flight results page for front-end, an expense splitter otherwise), with requirements, open questions, what to hand in, a time box, a six-line rubric (plans first, owns the AI's output, quality, tests, hygiene, judgment) and how to run the session. The hiring team edits it. (2) *Email them to approve*: the chosen interviewers are emailed the assignment from the sender's Gmail with a link to `/hands-on/{id}`, where only they *Approve* or *Ask for changes* (comment needed); the person who asked is emailed back. Status: draft, waiting, approved (all asked approved), changes asked; editing makes it a draft again. (3) On the call the interviewer makes the candidate's private link (`/hands-on/do/{token}`, no sign-in, once per candidate) and shares it; the candidate shares their screen, builds in their own editor with any AI tool, and hands in their https repo link and notes there. The candidate never sees the rubric. (4) The interviewer scores the rubric 1–5, adds notes and a verdict (hire, maybe, no hire); it's posted to the candidate's team notes with the average and the repo. Advisory: nobody is moved. Separate from the live coding room (INT-36). V51. | Done |
| ASMT-51 | **Imagineer hands-on exercise**: for the Imagineer in Tech (IIT MTech) opening, *Draft* gives a hand-written two-hour exercise without calling the AI: turn free-text airline disruption notices into validated records, writing their own labelled evaluation set, comparing an LLM-only approach with rules-first-then-LLM on that data, with schema validation, bounded retries and 'unknown' instead of guesses, tests that run without the LLM, and a recommendation from the numbers. Its rubric scores research and framing, alternatives on data, determinism, owning the AI's output, quality and tests, and communication. | Done |
| ASMT-52 | **Take-home coding assignment** from a CodeWalnut starter repository (Java 21, Spring Boot, React, MongoDB, Docker Compose): *Greenfield: build from a spec* (`CW-Codewalnut/codewalnut-catalog-greenfield`, a product-search feature from a scaffold) or *Repair: fix an existing app* (`CW-Codewalnut/codewalnut-catalog-repair`, ten seeded issues with regression-test evidence). On an opening's Candidates tab, tick candidates → *💻 Send coding assignment*: choose the assignment, the revision to start from (pin a tag or commit so everyone gets the same code), an effort cap (2–8 hours; default 6, as the repositories plan 4–8 hours), a deadline (2–7 days), a reviewer and their GitHub username(s); each candidate is emailed (from the sender's Gmail) a private link (`/assignment/{token}`, no sign-in) with the brief, the steps (clone at the pinned revision, branch `candidate/solution`, push to a private repo, add the reviewer, follow the README, open a PR with the docs the README asks for: decisions, agentic work log, performance, issue or acceptance map) and a box for the pull-request link (GitHub PR links only; can be updated until reviewed). Tracked Sent → Opened → Pull request handed in → Reviewed (or Past the deadline / Cancelled), separately from the hiring stage; one in progress per candidate. *Coding assignments* (menu, `VIEW_INTERVIEWS`; hiring team sees all, reviewers their own) and the opening's 💻 Hands-on tab list them; the reviewer (or hiring team) scores the template's six-line rubric 1–5 with notes and a verdict (Hire / Maybe / No hire), which goes into the team notes with the PR link. Sending is also noted. The Hiring brief shows sent / handed in per opening and flags pull requests waiting for review. Audited (TAKE_HOME_SENT, TAKE_HOME_SUBMITTED, TAKE_HOME_REVIEWED). Grove doesn't call GitHub. | Done |
| ASMT-54 | **Reviewers and each opening's code reviewer**: *Settings → Code reviewer* on an opening names who reviews its coding assignments (anyone who can review or interview); sending an assignment uses them unless someone else is picked. The **Reviewer** role (the former AI interview reviewer) has one page, *My reviews*, with AI interviews and coding pull requests; reviewers never meet the candidate. The same person can also be an Interviewer and then sees both menus. | Done |
| ASMT-55 | **Coding feedback form**: a score 1–5 and a comment for each of the assignment's areas, what was good, what to improve, what the interviewer should ask about, and Accepted, Maybe or Rejected with a required reason. *Save draft* keeps it for the reviewer only. The result, scores, comments and pull request go to the interviewer's screen (INT-46), the candidate's page and the team notes. The candidate never sees it. | Done |
| ASMT-56 | **Assignments sent outside the app** (`POST /take-homes/recorded`, `MANAGE_JOBS`): what was sent from someone's own mailbox is recorded with its own dates, and, once work came back, the day and the link to the pull request or repository on GitHub. Nobody is emailed. Recording someone again only adds what came back since. Work handed in waits for its review like any other (the opening's code reviewer, ASMT-54), shows on Home, Interviews and the candidate's page, and the Autopilot leaves that person to the hiring team. Without an answer it only shows as sent: the candidate stays ready for the call, and it is never a missed deadline. Someone who handed in work isn't sent another assignment before it is reviewed. | Done |
| ASMT-57 | **Assignments sent and handed in by email are recorded by themselves** (PIPE-60, if the connected account allows Gmail). An email sent from that mailbox to a candidate that carries a coding assignment (by its subject or a link to our exercise repository) is recorded as sent outside the app (ASMT-56), once per candidate, whichever opening it is for. A candidate's email with a link to a pull request, or in answer to an assignment a link to their repository, hands in the assignment they have open, one the app sent too, with the date of the email. Only what they wrote themselves counts, not the quoted text or a link to our own repository. Until it is reviewed a later link replaces the earlier one, but a repository never replaces a pull request. Work from an address that belongs to no candidate is listed for the hiring team. Nobody is emailed; the opening's code reviewer sees it on Home. | Done |
| ASMT-58 | **AI code review with a score sheet** (ADR-0054; `code_review`, V75). When a candidate hands in a coding assignment, in the app or by email, the AI reads all of their code on GitHub against the starter repository's specification. *Coding assignments* then shows a score out of 100, the points of the five areas (ASMT-59) and two sentences, with *View scorecard*, *Download PDF* and *Preview*. The sheet has every acceptance criterion with its evidence and gap, strengths, observations on the backend, the frontend and the tests, warnings to look at first, an improvement plan and a 45-minute pairing plan; its links open the exact file and line that was read. *Review with AI* (`POST /take-homes/{id}/code-review`) reads the work again, with a note when the candidate was asked for something else; *Review everyone waiting with AI* (`POST /take-homes/code-reviews`, `MANAGE_JOBS`) does it for work that has no sheet yet, after showing the cost. The hiring team and the assignment's reviewer see it (`GET /take-homes/{id}/score-sheet.pdf`), and the people on an interview with the candidate on their page (`GET /interviews/{id}/score-sheet.pdf`, INT-46); the candidate never does. Nothing is built or run, nobody is emailed. 70 or more passes the coding step (INT-60) unless a reviewer says otherwise (ASMT-55); below that a person, or Scout where it runs the process (INT-61), puts them on hold: no score rejects anybody. Repositories with GitHub's longer version names (64 characters instead of 40) are read too. A private repository or a failed review says why; the earlier sheet stays, and a later link than the one reviewed is pointed out. Work on a Greenfield assignment that was sent by email (ASMT-56, ASMT-57) is judged by what those emails asked for (`TakeHomeTemplates.emailedScope`: search only; no login, admin features or deployment), unless the note says otherwise; the sheet names that scope. | Done |
| ASMT-59 | **One scoring standard, and the scorecard under Step 3** (ADR-0056; `code_review`, V77). The five areas are requirements and correctness 30, backend engineering and code quality 20, frontend engineering and usability 15, testing and verification 20, performance, decisions and AI engineering 15. Each has weighted sub-points, 23 in all (`bank/CodeReviewGuide`); for the Repair assignment each of the ten tickets counts 3. The AI marks every sub-point with its finding, gap and place in the code, the app adds them up, and an independent check (Aegis) compares the sheet with the code; its corrections are applied and shown with the points before. Both work through four cases on the candidate's page: the last pages, a failed first load, a failed later load and a slow old answer (ADR-0057). What wasn't asked for or can't be judged is labelled and left out, and the score then reads "61 of 85 points, no full score", never "/100". The standard's name is on the sheet; earlier sheets keep their score without sub-points. Under *Coding assignment* in Hiring steps (`GET /take-homes/{id}/scorecard`) stand the score; where the review is (submitted, being read, access blocked, not reviewed, scored by the AI, tests verified) and *Your team hasn't decided yet* until someone accepts or rejects; what to check before deciding, in full; the version, its date and evidence; a link to the exact code; *View scorecard* and *Preview* (areas, strengths, gaps, next step, earlier scorecards). Reading the work again makes the next version; every earlier one keeps its address (`GET /code-reviews/{id}/score-sheet.pdf`). *I ran the tests* (`POST /code-reviews/{id}/tests-run`) records who ran the candidate's tests and what happened. For the hiring team and the assignment's reviewer only. None of it changes the score, the step's status or the candidate, and nobody is ranked by it. | Done |
| ASMT-60 | **Both review lists put the best match first** (*Reviews* → *AI interviews* and *Coding pull requests*, the coding assignments page and an opening's own list). **Best match**, of 100: the résumé against the job description counts 40 (the match the job portal gave when no résumé was read), the AI interview 30 (the latest full one; the Coffee Chat only when they took nothing else), and their work 30: the best score of the code they handed in (ASMT-58), else how much of what the opening works with the projects on the résumé show (PIPE-75). Not everybody takes every step, so what isn't there yet is left out instead of counting as nothing. Each row shows the parts. Whoever is rejected, on hold or joined is marked and comes last. In the AI interviews list those you haven't decided on and your own list (AINT-39) stay on top, pressing a heading sorts by it (candidate, opening, best match, AI score, finished) and pressing it again turns it around; *Save and review next* opens the best one waiting. The coding list has an order list: best match, best code, newest, name; work waiting for a review comes before work already reviewed and before who hasn't handed in. API: `match` in `GET /ai-reviews` and `GET /take-homes`. It asks no AI and decides nothing about anyone. | Done |
| ASMT-25 | Per-section timers and optional negative marking. | v1 |
| ASMT-17 | Automatic reminders (needs a sender that works without a staff session, e.g. WhatsApp Business API or a shared mailbox). | v1 |

## Business rules

- Auto-reject on score is not allowed; a person decides.
- Webhooks are idempotent by provider event id.

## Edge cases & failure states

- Webhook never arrives → poll the provider daily for pending invites.
- Candidate asks for an extension → Recruiter extends deadline; audited.

## Acceptance criteria

- **ASMT-AC1** Given a score above threshold with auto-advance on, then the
  application moves to the next stage with a `StageEvent` by "system".
- **ASMT-AC2** Given a replayed webhook, then no duplicate result is stored.

## Data

`Assessment`, `AssessmentConfig` (per job).

## API (planned)

`POST /applications/{id}/assessments`, `GET /assessments/{id}`,
`POST /webhooks/{provider}`.

## Open questions

- [ ] Which assessment tool is used today, if any?

## Change log

| Date | Change |
| --- | --- |
| 2027-01-02 | ASMT-58: a coding score of 70 or more passes the step; 3 days to hand in unless another number is chosen (INT-60, INT-61) |
| 2027-01-01 | ASMT-60: both review lists put the best match first: job description, AI interview, and code or projects |
| 2026-12-29 | ASMT-58: repositories with GitHub's longer version names are read; they were called private before |
| 2026-12-29 | ASMT-59: the AI review and its independent check each work through four cases on the candidate's page that a review had missed |
| 2026-12-29 | ASMT-59: Step 3 shows in full what to check before you decide, and says in plain words that the team hasn't decided yet |
| 2026-12-28 | ASMT-58: work on an emailed Greenfield assignment is judged by what the email asked for |
| 2026-12-28 | ASMT-59: a scoring standard with 23 sub-points, an independent check, scorecards that stay, and the scorecard under Step 3 (ADR-0056) |
| 2026-12-28 | ASMT-58: the AI reviews the code of a coding assignment and fills in a score sheet to preview or download (ADR-0054) |
| 2026-12-28 | ASMT-57: assignments sent and handed in by email are recorded by themselves |
| 2026-12-28 | ASMT-56: record coding assignments sent and handed in outside the app |
| 2026-12-24 | A code reviewer per opening, one page for reviewers, and a coding feedback form with comments and a reason (ASMT-54, ASMT-55, ADR-0050) |
| 2026-11-25 | WhatsApp the test / AI interview link (ASMT-43) |
| 2026-11-17 | Extend the due date for candidates who haven't taken it (ASMT-42) |
| 2026-11-14 | Delete archived tests for good with their answers and videos (ASMT-41) |
| 2026-11-13 | Tests list filters, Last changed, tidy up ticked tests (ASMT-40) |
| 2026-10-08 | Intern screening: Java/Python/MERN track tests, Web, APIs & tools bank, SQL scenario queries, select candidates by résumé background (ASMT-39) |
| 2026-10-04 | Data structures & algorithms bank (750 questions) and DSA in fresher and junior role tests (ASMT-38) |
| 2026-09-25 | Created from SPEC.md |
| 2026-10-04 | Coding questions graded in a Judge0 sandbox; 60 built-in coding problems; integrity signals (ASMT-29, ASMT-36, ASMT-37) |
| 2026-10-03 | Node.js, QA automation, DevOps and Data analytics banks; five new roles (ASMT-35) |
| 2026-10-03 | CS fundamentals and System design banks; role tests by level (ASMT-33, ASMT-34) |
| 2026-10-03 | New test results: menu count, list, team-chat note (ASMT-32) |
| 2026-10-03 | Send test button and Tests tab in the candidate panel (ASMT-31) |
| 2026-10-03 | Send a test to several candidates at once; Copy link (ASMT-30) |
| 2026-10-03 | Technical banks for Java, Python, JavaScript, React, Angular and SQL by experience level (ASMT-24, ADR-0015) |
| 2026-10-03 | Aptitude bank v2 (26 topics × 50) with topic guide; build a test by topics, difficulty mix and order (ASMT-27, ASMT-28) |
| 2026-10-03 | Delete a test nobody has taken (ASMT-26) |
| 2026-10-03 | Question bank with app-drawn pictures, built-in aptitude bank, paper builder with presets, section scores (ASMT-18…ASMT-23, ADR-0014) |
| 2026-10-03 | Built-in tests: library, AI drafting, send, timed taking, auto-score, results, reminders (ASMT-08…ASMT-15, ADR-0011) |

Tests: `AssessmentFlowTest`, `QuestionBankFlowTest`, `AptitudeBankTest`, `ClaudeAssessmentDrafterTest` (backend); `TestsPage.test.tsx`, `QuestionBank.test.tsx`,
`TakeTestPage.test.tsx`, `TestsSection.test.tsx` (frontend).
