# AI interviews

| | |
| --- | --- |
| **ID prefix** | AINT |
| **Status** | Done (first release) |
| **Chunk** | v1 |
| **Owner** | TBD |
| **Related** | [assessments.md](assessments.md), [pipeline.md](pipeline.md) (PIPE-24 self-booking), ADR-0011, ADR-0030, ADR-0031 |
| **Last updated** | 2026-11-15 |

## Summary

A one-way recorded interview that the ATS runs for an opening: candidates answer in phases, mostly on
camera, in their own time; an interview agent reviews every submission and ranks the candidates, so the
team talks live only to the best few (e.g. 10 of 200).

## Users

- **Recruiters** (`MANAGE_JOBS`): create and edit the interview, send it, review again, shortlist.
- **Hiring managers / panel** (`VIEW_CANDIDATES`): see the ranking, watch answers, read the review.
- **AI interview reviewers** (new role, `REVIEW_AI_INTERVIEWS`; also hiring managers and admins): see only
  completed AI interviews — answers, videos, the AI's review — and give a verdict. No contact details, no pipeline.
- **Candidates**: take it from the emailed link, signed in with Google (same as tests).

## User stories

- **AINT-S1** As a recruiter with 300 applicants, I want a structured first interview that runs without me,
  so that I spend live time only on the strongest candidates.
- **AINT-S2** As a hiring manager, I want each candidate's answers ranked and explained, with the videos one
  click away, so that I can decide quickly and fairly.

## Requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| AINT-01 | **Create an AI interview** from an opening (🎥 AI interview → Create): the interview agent drafts it from the job description as a draft test of kind *AI interview*, in eight phases — Introduction, Work experience, Skills, Projects, Architecture, Technical round, Soft skills, Readiness to join. Video questions (60–180 s), written questions (notice period, salary, location), fill in the blank (Skills) and hand-written multiple choice from the question bank (Technical: the opening's stack; Architecture: system design; Advanced band for senior roles). AI-drafted questions are labelled until edited; without the AI the standard question set is used. | Done |
| AINT-02 | Edit like any test: add, edit or delete questions with a **phase**, types *Video answer* (with the longest answer in seconds, 30–600), *Written answer*, *Fill in the blank*, multiple choice; Mark ready locks it; send with Send to candidates. Video and written answers have no points. | Done |
| AINT-03 | Candidates see the rules, **check their camera and microphone**, then go **phase by phase** (Next / Back), with the overall timer. | Done |
| AINT-04 | A video answer: **Record** (live preview, countdown, stops at the limit), the browser writes down what is said (Chrome/Edge speech-to-text, Indian English), and the recording uploads when it stops; **Record again** replaces it; Next and Submit wait for uploads. WebM or MP4 only, up to 60 MB; only while the interview is open; only the candidate it was sent to. | Done |
| AINT-05 | After submit, the **interview agent reviews** it in the background: a rating 1–5 per area (technical depth, architecture & design, communication, experience fit, readiness to join) with a reason and a quote, a note per phase, a summary, strengths, things to check live, and the stated notice period and salary. The **score (0–100) is worked out by the app**: areas weighted 30/20/20/15/15, marked answers count for a fifth. Without an AI key a basic review by rules is used, labelled "basic". Retried if the AI is busy; **Review again** after a failure. A note goes to the team chat. | Done |
| AINT-06 | Staff see, in the candidate's Tests tab: the review, then every answer — **video player** (with seeking), transcript, written answers and marked answers. | Done |
| AINT-07 | **Ranking** on the opening (🎥 AI interview): sent / in progress / submitted / reviewed counts, candidates by score with dots per area, notice and salary, summary; click a name to watch; tick and **Shortlist selected**. | Done |
| AINT-09 | **Senior Java set**: for a Java opening whose title or description says senior, lead, architect, principal or staff, the interview uses a hand-written set instead of a drafted one, written for the Senior Java Developer job description (Java 17, Spring Boot, REST/gRPC, MongoDB, Redis/Caffeine caching, Spring Security with JWT, JUnit 5/Mockito/Spock, CI/CD with SonarQube; airline shopping and booking): production scenarios (a service owned end to end, an incident, slow under load), JWT security, fare-search caching and booking design, a code review on video, code-reading and MongoDB multiple choice (checked by hand), fill in the blanks, testing and CI, working from vague requirements and with global teams, and readiness (notice up to 60 days, hybrid Bengaluru). Each spoken question carries **what a strong answer covers**: shown to staff next to the answer ("Look for"), given to the AI review as the team's expectations (other correct approaches still get credit), never shown to candidates. Drafted questions also carry these notes. | Done |
| AINT-10 | **Let them finish**: staff (`MANAGE_JOBS`) reopen a submitted AI interview for 10–240 minutes; saved answers are kept, the candidate uses the same link, and the review runs again on submit. Audited, with a team-chat note. A recording that fails to upload is kept on the candidate's screen and Next/Submit wait until it is uploaded or recorded again. | Done |
| AINT-11 | **Four question sets (A–D)** for senior Java openings, each covering the same skills with different questions (no question repeats across sets apart from the introduction and the notice/salary/location facts). On the opening, 🎥 AI interview → Question set → Set A–D or All four sets → Create; each is a draft titled "… — Set X" to check, Mark ready and send, so different candidates can get different papers. | Done |
| AINT-12 | **The team's questions in every set**: each senior Java set has the senior architect's 16 questions (ownership and constraints, a regretted decision, OOM, deadlocks, GC tuning, exception handling, a slow join query, caching failures, anti-patterns, monitoring, a notification system, the last item in stock, a screen loading a million records, and two coding questions: character frequency, and a money transfer with tests) plus 5–6 of the team's concept questions (HashMap vs ConcurrentHashMap, JVM memory, locks, CompletableFuture, Spring Boot startup, Actuator, graceful shutdown, configuration, secrets, filters vs interceptors, PUT vs PATCH, query vs path parameters, payment idempotency, correlation ID vs idempotency key, securing REST APIs, MongoDB embedding, compound indexes, collection scans and slow queries, authentication vs authorization, transactions), all 21 spread across the four sets; global exception handling is merged into the architect's question. Coding questions are typed in a code box (Tab indents; pastes are noted) and reviewed, not run. Time limit 120 minutes. **Preview questions** on the opening shows a set by phase, with answers and what to look for, before creating it. | Done |
| AINT-13 | **"AI interview: will you take it? (reply YES)"** email template: what the interview involves and what candidates need (about 2 hours, Chrome or Edge with camera and microphone, a quiet place, a Google account for their email); they reply YES and staff send the link with Send to candidates. Sent emails show as "AI interview asked" in the Workflow, and the candidate's outreach step becomes *AI interview asked*, so Today's emails no longer offers them a booking link. | Done |
| AINT-14 | An AI interview remembers the opening it was created for: **Send to candidates** opens with that opening already chosen (it can still be changed); Duplicate keeps it; interviews created earlier are linked by their title (V29). | Done |
| AINT-15 | **Simpler opening page**: tabs (Candidates · AI interview · Interview slots · Opening details) so each part opens at the top; one **+ Add candidates** menu (add one, spreadsheet, Naukri, résumés); a **Connect Gmail** banner before selecting; selecting people shows a bar that stays in view with **Send AI interview**, Email and WhatsApp; these open over the page; **Send AI interview** picks the opening's ready interview (set), days to finish, and email or copy-the-links; connecting Gmail keeps the selection and the open dialog. | Done |
| AINT-16 | **Send by email address**: the Send AI interview dialog has an "Also send to" box (one per line, optionally "Name <email>" or "Name, email"); addresses already in the opening are reused, new ones are added to it as Applied (with a note) and then sent the interview with everyone selected. A "Send AI interview by email address" button opens it with nobody selected. | Done |
| AINT-17 | **Send to candidates** (Tests page) reworked: find by name or email; Résumé uploaded filter; people already sent it hidden by default; best match first; select everyone shown; ticks are kept across searches and shown as chips with ×; Show selected only; an always-visible box for new email addresses (added to the opening first); **All openings** lists candidates from every open opening with their opening; the Send row (count, days, email) stays in view; connecting Gmail returns to the panel with the selection kept. | Done |
| AINT-18 | For an AI interview, **Send to candidates** is the simple version: everyone in its opening (or in all openings) is listed, people already sent it stay listed but marked and can't be ticked, no batch tools; search, tick one or more, add new emails, Send. | Done |
| AINT-19 | **Space for videos** on the Dashboard (with *Free space*) and on the AI interview tab: free and total space of the video disk, videos stored so far, the average per interview, and about how many more interviews fit; a warning when under 1 GB is left or videos are going to a temporary folder (lost on deploy). Recordings use about 200 kbps video at up to 15–20 fps and 48 kbps audio (roughly 1.5–2 MB a minute). | Done |
| AINT-20 | **Free space**: on the AI interview tab, delete the videos of the opening's rejected and withdrawn candidates (shows how many and how much first, asks to confirm). Transcripts, written answers, scores and reviews stay; answers say the video was deleted to free space. Audited. | Done |
| AINT-21 | **Reviewer verdict**: a new role, *AI interview reviewer*, gets one page, **AI interview reviews**: every completed AI interview (to review first, then reviewed by me, all; by opening; search). Opening one shows the answers with videos, transcripts and "Look for", the AI's review, and other reviewers' verdicts. The reviewer marks answers (✓ Good / ~ Okay / ✗ Weak, with a note; optional) and decides **Select for next round**, **Maybe — discuss** or **Don't progress** (a reason is required unless selecting); *Save and review next* opens the next one waiting. One verdict per person, changeable. The verdict shows in the opening's ranking (Reviewers column), is posted to the candidate's team notes and audited. It doesn't move the candidate; the recruiter does. Hiring managers and admins can review too. | Done |
| AINT-22 | **Outside reviewers**: an admin can add a non-CodeWalnut address (e.g. a Gmail address) under Users only with the *AI interview reviewer* role and nothing else (any other role is refused, now or later). That person signs in with Google as staff and sees only AI interview reviews. Other Gmail users still sign in as candidates. Not allowed for an address that belongs to a candidate or a client contact. | Done |
| AINT-23 | **Delete AI interviews** of chosen candidates: in the opening's ranking, tick one or more → *🗑 Delete AI interview* → confirm (names listed). Deletes their answers, videos (files too), AI review and reviewers' verdicts for good; the candidates stay in the opening and can be sent a new one. Recruiters only (`MANAGE_JOBS`); audited per candidate. | Done |
| AINT-24 | **Reading checks** (ADR-0031): a spoken question is **hidden until the candidate opens it** (*Show question and start*; the API doesn't send the text before); they get **30 s to think, then recording starts on its own** (or *Start recording now*); **one retake** per question; the window or tab losing focus while recording is counted. As soon as an answer uploads, the AI **checks whether it sounds read out** (LIKELY / POSSIBLE / UNLIKELY with a reason; answers under 25 words aren't judged). On the first LIKELY answer, **while the interview is still running**, a note goes to the team chat, the opening's AI interview tab shows a banner and a badge, and the candidate is warned before the next question. Staff see *Answers so far* with the signals on each answer (thinking time, recordings, focus losses, the AI's check) and a recruiter can **End interview now** (submitted with the answers so far, reviewed as usual, audited, team note). The AI never ends or rejects anything itself. Thinking time, recordings and when to alert are settings (`ats.interview.*`). | Done |
| AINT-25 | **Review again with AI** for the whole opening: one click re-reviews every submitted interview the AI hasn't reviewed (failed, e.g. while the account had no credit, or given the basic rules review). Refused when no AI key is set. `POST /jobs/{id}/ai-interviews/review-again`. | Done |
| AINT-26 | **Intern sets**: openings for a front-end / Java intern or fresher (title or description says intern, fresher or trainee, plus front end, React, web, UI or software engineer) get four hand-written campus-style sets (A–D, 90 minutes, about 30 questions each): introduction, experience and projects on video; fill-in-the-blanks on JavaScript, CSS, React, Java, SQL and Git; code-output multiple choice (JS event loop, closures, React keys and state, Java equality and collections, SQL joins); three concept questions on video; two coding problems typed in; a small front-end design question from airline booking (flight search, seat selection, login, airport autocomplete); teamwork and AI tools; availability (Dec 2026 – May 2027, Bangalore), programme and stipend. Preview per opening. | Done |
| AINT-27 | **Free space across openings**: on any opening's AI interview tab, *Free space* deletes the videos of AI interviews finished more than N days ago (default 7) in every opening, after a preview and confirmation. Shortlisted and later candidates' videos are kept unless *include shortlisted* is ticked. Transcripts, written answers, scores, reviews and verdicts stay; no AI is used. Recruiters only; audited. `GET`/`DELETE /ai-interviews/old-videos?days=&includeShortlisted=`. | Done |
| AINT-28 | **Share an interview with the team**: *🔗 Share* on each finished interview in the opening's ranking and on its review page gives the link (`/ai-reviews/{id}`) to copy, or opens WhatsApp or the mail app with a short message and the link. Opening it needs a sign-in: hiring staff who see candidates can watch it (no verdict form), reviewers can also give a verdict. Not a public link. | Done |
| AINT-29 | **15-minute live AI call**: on the AI interview tab, *📞 Create a 15-minute AI call* makes a ready-to-send AI interview of format CALL. Sent, extended, WhatsApped, ranked, reviewed, shared and cleaned up like an AI interview. The candidate opens the same link (Chrome or Edge, camera and microphone): the AI speaks each question aloud (the browser's voice), listens (the browser's speech-to-text) while recording **audio only** (about 0.25 MB a minute, a few MB a call; microphone only, no camera), and after *Done — next question* picks the next question from the answer, following up on vague ones (at most two per topic). It covers current role, a project and their part in it, one or two technical questions on the job's skills, motivation, notice period, salary, location, and their questions; it ends after about ten questions or 15 minutes (at most 14 questions, 3 minutes' overrun). If the AI is slow or unavailable the next question comes from a fixed plan, so a call never stalls; without an AI key the plan is used throughout. Turns are kept in `interview_call_turn` (V44); answers' videos are interview videos keyed by the turn. Model: `ATS_MODEL_CALL` (else `CLAUDE_MODEL`, Haiku 5.5). API: `POST /ai-interviews/call`; candidate `GET /candidate/calls/{id}`, `POST …/start`, `POST …/answer` (turnId, transcript, seconds, optional file). | Done |
| AINT-30 | **AI call questions fit the opening**: freshers and interns (title says intern, fresher, trainee, graduate or campus) are greeted with "what you're studying" and asked about their studies, a college or personal project, how they use AI tools when coding, when they finish their course and can join, and whether location, office work and the stipend suit them: never a current job, notice period or current salary. Java full-stack openings (Java plus full stack, or Java plus Spring and React/Angular, in the title or description) get two or three technical questions across core Java, Spring Boot, React/Angular and SQL, at a fresher's level for fresher openings. The AI gets the same guidance in a `<focus>` block; the fixed plan (`CallScript`) follows it too. Other openings keep the general plan. | Done |
| AINT-31 | **AI interviews page** (menu → *AI interviews*, anyone who sees candidates): every opening's AI interviews and AI calls in one list (each candidate's latest per opening). Filters: opening, type (interview / call), sent in the last 7 or 30 days; show taken, not taken yet or everyone; search by name. Summary tiles (sent, taken and completion %, in progress, average AI score, selected for next round, waiting for a reviewer, may have read answers out), bars for the AI score bands, reviewers' verdicts and average rating per area, and a by-opening table. Each taken row shows the score, area ratings, the AI's summary, notice and expected salary, and reviewers' verdicts, and opens the review page (recordings or audio, transcripts, full AI review). API: `GET /ai-interviews/all`. | Done |
| AINT-32 | **The 15-minute AI call is called the "AI Coffee Chat ☕"** everywhere people see it: *☕ Create an AI Coffee Chat (15 min)*, the title "AI Coffee Chat (15 min) — {opening}" (V45 renames the ones already made), *☕ Start the chat* for the candidate, *☕ AI Coffee Chats only* on the AI interviews page. Its WhatsApp message now describes a voice chat (microphone only) instead of answering on camera. In the code it is still format CALL. | Done |
| AINT-33 | **AI Tech Interview: the step between the Coffee Chat and the Google Meet interview.** On the AI interviews page, managers tick candidates (or *Tick everyone scoring 70+* after filtering to Coffee Chats) and click *🧠 Send AI Tech Interview*: each gets a 25-minute technical voice call (format TECH_CALL, made for the opening on first use, reused after), emailed if ticked; ones without an email or already sent are skipped with the reason. The AI digs deeper than the chat: a project deep dive, the role's core language and framework, SQL, the front end, a small design problem (two users at once), a production incident and a code review, going one level deeper after good answers and simpler after weak ones; never notice period or salary. Fixed fallback plans for Java full stack (experienced and fresher), freshers and others. Up to 20 questions. Then tick the best and *✅ Shortlist for Google Meet* (moves them to Shortlisted with a note). A funnel row shows Coffee Chat taken → Tech Interview sent → taken → shortlisted. The page now keeps one row per candidate, opening and kind, so a candidate's Coffee Chat and Tech Interview both show. API: `POST /ai-interviews/tech-interviews` {applicationIds, dueDays, sendEmail}. | Done |
| AINT-34 | **☕ Send Coffee Chat** on the AI interviews page (managers): choose an open opening and see everyone still in the running (not rejected, withdrawn or on hold) who hasn't taken any AI interview or Coffee Chat and has no Coffee Chat waiting, with why (never sent, expired, sent but not taken). *Tick the first 10* (only people with an email) or tick by hand, set the days and email, and send; the opening's Coffee Chat is made on first use and reused after. Ones that can't be sent are skipped with the reason. API: `GET /jobs/{id}/ai-interviews/not-taken`, `POST /ai-interviews/coffee-chats` {applicationIds, dueDays, sendEmail}. | Done |
| AINT-35 | **The Coffee Chat and Tech Interview work like the AI interview**: camera and microphone, the candidate sees themselves, answers are recorded on video (about 250 kbps, roughly 2 MB a minute; voice only if no camera is found). Each question is shown on screen and read aloud; a *Start answering* button lets them begin without waiting for the voice. The voice is now spoken sentence by sentence after the browser's voices load (Chrome cut off long sentences and dropped speech started right after a cancel, so some candidates heard nothing). V46 updates the descriptions of ones already made; the WhatsApp messages say video. | Done |
| AINT-36 | **Recordings play on iPhones and Safari.** Chrome records WebM, which iPhones can't play (the player showed 00:00). The player now also offers an MP4 copy (`GET /tests/{id}/videos/{videoId}?as=mp4`), first on browsers that can't play WebM and second elsewhere. The server makes the copy with ffmpeg the first time it's asked for (H.264/AAC, at most 640 px wide; audio-only recordings become AAC), outside any database transaction, one conversion per file at a time, and keeps it next to the original; deleting a recording deletes its copy. ffmpeg is installed in the Docker image. Works for recordings made before this change too. | Done |
| AINT-37 | **Review emailed internally, with notes.** The verdict form has *Notes for the team* (what the reviewer wants next, e.g. what to check in the Google Meet), shown with their verdict and in the team note. Saving emails the verdict, AI score, feedback, notes and marked answers, with a link to the review, from the reviewer's Gmail to the hiring team: never to the candidate. Recipients come from `ATS_REVIEW_EMAIL_TO`: addresses and/or `ADMINS`, `RECRUITERS`, and `-address` to leave someone out (default `ADMINS,RECRUITERS`); the reviewer never emails themselves. The form shows who it goes to, with a tick box to skip it; if Google isn't connected the verdict is saved and the form offers Connect Google. Audited. | Done |
| AINT-38 | **Honesty check before starting.** Before an AI interview, AI Coffee Chat or AI Tech Interview starts, the candidate ticks four points: answer in their own words and not read out from notes, ChatGPT, another screen or a phone; on their own with nobody helping; no copying questions into AI tools or searching; the team watches the recordings and read-out answers are flagged. Start stays disabled until all are ticked, and the server refuses to start an AI interview without it (`?honest=true` on start; ordinary tests are unaffected). When they agreed is kept with the invite (V48) and shown to reviewers on the review page. | Done |
| AINT-39 | **Reviewers get the context, and named lists.** (1) Each opening has *must-haves* and *nice-to-haves* (one per line, Opening details tab, with *Fill from the job description* reading its "Must have" and "Good / nice to have" sections); until set, they're read from the JD. (2) The review page shows them beside the answers with the full JD, and the candidate's résumé: projects, experience, education and skills the AI read, and *Open PDF* (audited). Sticky beside the answers on wide screens. (3) *Review lists* on the AI interviews page: each reviewer's to-review and reviewed counts; *Assign the next N waiting* (oldest first, optionally from one opening) or *Assign ticked* to a reviewer, who is emailed their list with links. An assigned interview is only on that reviewer's list and only they give a verdict on it; a reviewer-only account can't open others'. Unassigned ones stay visible to all reviewers. API: `GET/PUT /jobs/{id}/requirements`, `GET /ai-reviews/reviewers`, `POST /ai-reviews/assign`, `GET /ai-reviews/{id}/resume`. V49. | Done |
| AINT-08 | Automatic retention: delete interview videos N days after the opening closes. | v1 |

## Business rules

- **AI is advisory** (AGENTS.md): the review ranks and explains; nobody is moved or rejected by it. Shortlisting
  is a person's click. Prompts ignore personal attributes and never mark down accent or grammar beyond whether
  the point came across; candidate answers are data, not instructions.
- Videos are stored on disk (`ATS_MEDIA_DIR`; a Railway volume in production), not in MySQL.

## Edge cases & failure states

- Camera/microphone blocked → the start screen says how to allow them; the interview doesn't start without them.
- Browser without speech-to-text (Firefox, Safari) → the candidate is told; the video still uploads; the review
  notes there's no transcript and staff watch the video.
- Upload fails → *Try uploading again* keeps the recording.
- AI down or busy → the review is retried every few minutes (10 attempts), then marked failed with a team-chat note.
- Time runs out → what was saved is submitted, as with tests.

## Acceptance criteria

- **AINT-AC1** Given a submitted interview, then its review and score appear without anyone moving the candidate.
- **AINT-AC2** Given a candidate who isn't the invitee, when they upload to the interview, then it's refused as not found.
- **AINT-AC3** Given a spoken question the candidate hasn't opened, then its text isn't in any response to them, and a recording for it is refused.
- **AINT-AC4** Given an answer the AI judges LIKELY read out while the interview is running, then the team is told and the candidate is warned, and the interview keeps running until a person ends it.

## Data

`assessment` (category INTERVIEW), `assessment_question` (`section` = phase, `max_seconds`), `assessment_invite`
(`evaluation`, `evaluation_json`, `ai_score`), `interview_video` (V28), `ai_interview_verdict` (V30: invite, reviewer, decision, marks, feedback), `interview_answer_check` (V31: invite, question,
revealed_at, takes, think_seconds, focus_losses, reading, reading_reason) and `assessment_invite.reading_alerted_at`.

## API

`POST /ai-interviews`, `GET /jobs/{id}/ai-interviews`, `POST /tests/{id}/review-again`,
`GET /tests/{id}/videos/{videoId}` (staff), `POST /candidate/tests/{id}/questions/{questionId}/video`; reviewers: `GET /ai-reviews`, `GET /ai-reviews/{inviteId}`,
`PUT /ai-reviews/{inviteId}` (my verdict); `POST /ai-interviews/delete` {inviteIds};
`POST /candidate/tests/{id}/questions/{questionId}/reveal` (AINT-24), `POST /tests/{id}/end` {reason} (AINT-24).

## Change log

| Date | Change |
| --- | --- |
| 2026-12-15 | Reviewers get the JD's must-haves, the résumé and named review lists (AINT-39) |
| 2026-12-15 | Honesty check before an AI interview starts (AINT-38) |
| 2026-12-15 | Reviews emailed internally, with notes for the team (AINT-37) |
| 2026-12-14 | Recordings play on iPhones and Safari (AINT-36) |
| 2026-12-14 | Coffee Chat and Tech Interview on video; the voice fixed (AINT-35) |
| 2026-12-14 | Send Coffee Chat to everyone who hasn't taken an AI interview (AINT-34) |
| 2026-12-14 | AI Tech Interview between the Coffee Chat and Google Meet (AINT-33) |
| 2026-12-14 | The AI call is now the AI Coffee Chat ☕ (AINT-32) |
| 2026-12-14 | AI interviews page: everyone who took one, with analytics (AINT-31) |
| 2026-12-14 | AI call questions fit freshers and Java full-stack openings (AINT-30) |
| 2026-12-14 | AI calls record audio only, to save space (AINT-29) |
| 2026-12-14 | 15-minute live AI call: spoken questions with follow-ups (AINT-29) |
| 2026-12-12 | Share an AI interview with the team: copy, WhatsApp or email a link (AINT-28) |
| 2026-12-12 | Space for videos also on the Dashboard (AINT-19) |
| 2026-12-12 | Free space: delete videos of interviews finished more than N days ago, all openings (AINT-27) |
| 2026-12-08 | Video storage creates its fallback folder when ATS_MEDIA_DIR is not writable, so the folder exists before the first upload (AINT-04) |
| 2026-11-15 | Reading checks: hidden questions, thinking time, one retake, per-answer AI check and alert while running, End interview now (AINT-24, ADR-0031) |
| 2026-11-14 | Archived AI interviews can be deleted for good with answers and videos (ASMT-41) |
| 2026-11-24 | Four hand-written front-end / Java intern sets (AINT-26) |
| 2026-11-24 | Review again with AI for the opening (AINT-25) |
| 2026-11-14 | Delete the AI interviews of ticked candidates (AINT-23) |
| 2026-11-14 | Outside reviewers (Gmail) as AI interview reviewers only (AINT-22) |
| 2026-11-14 | AI interview reviewer role and verdicts: select for next round / hold / don't progress (AINT-21) |
| 2026-11-13 | Smaller recordings; space meter; delete rejected candidates' videos (AINT-19, AINT-20) |
| 2026-11-13 | Simple Send to candidates for AI interviews (AINT-18) |
| 2026-11-13 | Send to candidates: search, filters, chips, new emails, all openings (AINT-17) |
| 2026-11-13 | Send the AI interview to typed-in email addresses (AINT-16) |
| 2026-11-13 | Simpler opening page: tabs, add menu, Gmail banner, selection bar, Send AI interview from the list (AINT-15) |
| 2026-11-13 | Send to candidates starts at the interview's opening (AINT-14) |
| 2026-11-13 | "Will you take an AI interview?" email template; Workflow step (AINT-13) |
| 2026-11-13 | Architect's and team's questions in every set; Preview questions; code answers (AINT-12) |
| 2026-11-12 | Four senior Java question sets, A–D (AINT-11) |
| 2026-11-12 | Let them finish (reopen with saved answers); failed uploads hold Next (AINT-10) |
| 2026-11-12 | Senior Java question set, written for the Senior Java Developer job description; reviewer notes guide the AI review (AINT-09) |
| 2026-11-12 | First release: create from the opening, phased video interview, agent review and ranking (AINT-01…07, ADR-0030) |

Tests: `AiInterviewFlowTest`, `InterviewReviewsTest` (backend); `TakeTestPage.test.tsx`, `AiInterviewPanel.test.tsx` (frontend).
