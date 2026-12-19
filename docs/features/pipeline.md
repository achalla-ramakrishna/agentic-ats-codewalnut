# Pipeline

| | |
| --- | --- |
| **ID prefix** | PIPE |
| **Status** | Ready |
| **Chunk** | 2 (referrals v1) |
| **Owner** | TBD |
| **Related** | [candidates.md](candidates.md), [interviews-and-scorecards.md](interviews-and-scorecards.md), [client-submissions.md](client-submissions.md) |
| **Last updated** | 2026-10-04 |

## Summary

Each application (one candidate × one job) moves through the job's stages until
hired/placed, rejected or withdrawn. The board is the Recruiter's main working
view, and every move is recorded for reporting.

## Users

| Role | Uses this feature to |
| --- | --- |
| Recruiter | Move candidates, reject, bulk-action, work the board |
| Hiring Manager / Account Manager | Review shortlists, move candidates in their stages |

## User stories

- **PIPE-S1** As a Recruiter, I want a board per job with candidates in stage
  columns so that I see where everyone is at a glance.
- **PIPE-S2** As a Recruiter, I want to reject 20 candidates at once with a
  reason and a polite email so that I close loops quickly.
- **PIPE-S3** As a Hiring Manager, I want to see only the candidates waiting on
  me so that I don't slow the process down.

## Requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| PIPE-01 | Default stage templates: **Internal** — Applied/Sourced → Recruiter screen → Coding assessment → Technical interviews → HM/culture round → Offer → Hired. **Client** — Applied/Sourced → Recruiter screen → Coding assessment → CodeWalnut tech interview → Submitted to client → Client interviews → Client decision → Offer → Placed. | MVP |
| PIPE-02 | Templates editable by Admin; per-client default template; per-job stage edits (add/remove/reorder) before candidates enter. | MVP |
| PIPE-03 | Kanban board and list view per job; card shows name, current title, experience, days in stage, owner, flags. | MVP |
| PIPE-04 | Drag-and-drop or menu to move stage; bulk move, bulk reject, bulk email. | MVP |
| PIPE-05 | Every move writes a `StageEvent` (from, to, actor, time, reason). | MVP |
| PIPE-06 | Reject requires a reason from a configurable list; for client jobs also "rejected by CodeWalnut" or "rejected by client". Optional templated email, sent now or after a delay (default 24 h, cancellable). | MVP |
| PIPE-07 | Other exits: Withdrawn (candidate's choice, reason) and On hold; both reversible. | MVP |
| PIPE-08 | Stage rules enforced by the API: cannot leave Technical interviews with missing scorecards; cannot enter Submitted to client except via a submission; cannot enter Offer without a decision. | MVP |
| PIPE-09 | Per-stage SLA (hours); cards over SLA are flagged; owners get a daily digest. | MVP |
| PIPE-10 | "My queue": candidates waiting on the signed-in user across jobs. | MVP |
| PIPE-11 | Move an application to a different job (keeps history). | MVP |
| PIPE-12 | Employee referrals: referrer submits a candidate, sees status, bonus eligibility tracked. | v1 |
| PIPE-13 | The candidate panel lists every opening the candidate is in, across clients, with client and stage, linking to each. | Done |
| PIPE-14 | **Add to another opening** (recruiters and admins): put the same candidate forward for another opening, e.g. another client's, at a chosen active stage (default Applied / Sourced) with an optional note. One candidate record, so profile, résumés and documents carry over; stage, notes, tests and interviews stay per opening. Both openings' history records the link ("Also put forward for…", "Added from…"); audited. Refused if already in that opening or it is closed. Unlike PIPE-11, the original application stays. | Done |
| PIPE-15 | **Seven stages**, in this order: Applied / Sourced, Interviewed, Shortlisted, Offer sent, Joined, plus On hold and Rejected. Screening is part of Applied / Sourced; Submitted to client and Client interview are part of Shortlisted; Selected and Offer accepted are part of Offer sent; Withdrawn is Rejected with the reason. The retired stages are never offered; anything that still sends one (old spreadsheets, links, AI wording) lands in the stage that replaced it. Existing candidates were moved accordingly (V23); their history keeps the old stage names. Admin updates go out for Shortlisted, Offer sent and Joined. | Done |
| PIPE-16 | **Import from Naukri** (recruiters and admins): upload Naukri's applicant Excel (.xlsx, or .csv) on an opening. Every row is ranked against the job description: by AI when it is set up (batches of 20, up to 400 rows), otherwise by rules (opening's skills in headline/key skills/designation, years asked, title words, location, notice). Each row shows match %, a one-line reason, what's good and what to check, and whether the person is already in the ATS or this opening. The top 10 that can be added start ticked; Top 10/20/50/All change the choice. Only the ticked rows become candidates (Naukri details as the first note, source NAUKRI); the file and other rows are not stored. Then one editable *Ask for résumé* email goes to each added person from the recruiter's Gmail; replies show in Messages and Workflow → Waiting for our reply, and staff schedule interviews from there. Gender, date of birth and home town columns are never read (ADR-0026). | Done |
| PIPE-17 | **More columns in an opening's candidate list**: Experience, Current role, Key skills, AI summary and Notice, next to Match. Values come from the AI résumé reading when there is one, otherwise from the job-portal import (stored on the application as `portal_profile`; Match then shows the import ranking). Long text stays two lines (hover for all), so rows keep an even height. Email and phone sit under the name; Stage comes right after Match; Updated is off by default. *Columns* chooses which optional columns show, remembered per browser. The search box also finds portal skills and current role. Candidates imported from Naukri before this change get their details from their first note at start-up. | Done |
| PIPE-18 | **Batches for bulk email**: Import from Naukri and Send to candidates have a *Batch size* (default 30, 1–200, remembered per browser). *Select top N* / *Select next N* ticks one batch; people already added or already sent the test are skipped, so repeating picks the next batch. Emails still go one per person from the sender's Gmail (about 2,000 a day on Google Workspace). | Done |
| PIPE-19 | **Email from an opening's list, a page at a time** (recruiters and admins): the list shows one page of *Per page* candidates (default 30, remembered per browser), best match first until another sort is chosen; *Previous / Next* move between pages and any search, filter or sort change returns to page 1. *Select this page* (or the tick box in the header) ticks everyone on the page who has an email and isn't Rejected; *Hide people already emailed* drops anyone emailed from this opening, so page 1 is always the next people to contact. *Email selected* opens one editable email (any template, default *Ask for résumé*) sent one by one from the sender's Gmail, best match first. *Emailed 11 Oct* shows under each person's contact details (`lastEmailedAt` in the opening's list). | Done |
| PIPE-20 | **Résumé uploaded filter and WhatsApp selected**: a *Résumé uploaded* chip lists only people with an original résumé on file (e.g. those who replied with one). *WhatsApp selected* opens a panel with an editable message (default asks for interview slots; *[day, time]* must be filled in first) and one button per person. Without the WhatsApp Business API each click opens WhatsApp with the message ready and the recruiter presses Send; with the API it sends. Every message is saved in the candidate's conversation. Meant for people who already replied, never cold bulk outreach from a personal number. | Done |
| PIPE-22 | **Email from the Workflow page, tab by tab**: tick candidates (or *Select first N*, batch size default 30; only people with an email who aren't closed) and *Email selected*. The email panel opens with the template that fits the tab: *Waiting for our reply* → *Thanks for résumé – interview slots*; *Never contacted* → *Ask for résumé*; *No contact for 7+ days* → *Follow-up*; others → blank. Works across openings: `{jobTitle}` is filled per person. Email rather than WhatsApp for bulk, to avoid WhatsApp blocking new numbers. | Done |
| PIPE-23 | **Workflow by stage, with the emails each person got**: every email sent from a template records the template (`message.template_key`; tests record *test_invite* / *test_reminder*). The Workflow page adds stage chips (All, Applied / Sourced, Interviewed, Shortlisted, Offer sent, Joined, On hold, Rejected) above the follow-up tabs, with counts that follow each other; an *Emails sent* column with one chip per template and date; and a filter *No “X” yet* / *Got “X”*. Bulk email suggests the template from that filter, the tab, or the stage (Applied → résumé request, Shortlisted → shortlisted, Offer sent → selected, Rejected → rejected). Sending *Shortlisted* or *Selected* can also move the person to Shortlisted / Offer sent (ticked by default). | Done |
| PIPE-24 | **Candidates book their own interview slot** (ADR-0028): *Interview slots* on an opening offers times (days, daily windows, 30-minute length, interviewers). The *Book a 30-minute call* email gives each candidate their own `{bookingLink}`; they pick a free time on `/book/{token}` without signing in (and can change it until invited). *Send invites for N booked* (opening panel or Workflow) creates all the Google Calendar + Meet invites at once. Workflow shows *Booked …* and the next step *Slot booked: send the interview invite*. | Done |
| PIPE-25 | **Outreach sequence and Today's emails** (ADR-0029): each candidate's step is worked out (New → Résumé asked → Résumé received → Booking link sent → Booked → Call scheduled → Screened), shown as chips and under Applied in the Workflow. *Today's emails* sends everything due in one click within a daily limit: invites for booked slots, booking links to people who sent a résumé, one booking reminder after 3 days, résumé requests to new Applied people, one résumé follow-up after 3 days. People who wrote to us are left to a person. | Done |
| PIPE-26 | **Export contacts** from an opening (people who contact candidates, `MESSAGE_CANDIDATES`): *⬇ Export contacts* → **For iPhone / Android contacts (.vcf)** (open it on the phone → Add all contacts) or **Spreadsheet (.csv)** (name, phone, email, stage, opening, LinkedIn, added). It exports the ticked people, else the ones matching the search and filters, else everyone. Indian mobiles get +91 so they work for calling and WhatsApp; each contact's company line reads "Candidate – <opening>" so they're easy to find. CSV cells can't run as formulas. Every export is audited (who, how many, which format). | Done |
| PIPE-40 | **Request a personal interview** and the **Selected for interview** stage (between Applied / Sourced and Interviewed, so eight stages in use). On an opening's Candidates tab, tick candidates → *🤝 Request personal interview*: tick the interviewers, optionally a scheduler, pick an email template (Personal interview, Architect / technical round, Final conversation; subject and message editable) and a length. Grove, from the sender's Gmail: emails each candidate a private link (no sign-in, `/interview-window/{token}`) to give up to three time windows (India time) and a note; emails the interviewers and the scheduler once with the profiles (résumé headline, AI interview score and link) and a link to *Interview requests*; moves the candidates to Selected for interview unless they're further along (rejected / withdrawn / on hold untouched). Skips candidates without an email or with a request already open. *Interview requests* (menu; hiring team sees all, interviewers and schedulers their own) shows the windows; an interviewer, the scheduler or the hiring team picks a time inside a window (the hiring team may pick any time) → *Schedule Google Meet* creates the interview and invites the candidate, interviewers and scheduler. Remind (emails the candidate their link again), Copy candidate's link and Cancel for the hiring team. Audited (INTERVIEW_REQUESTED, INTERVIEW_WINDOWS_GIVEN). The candidate's windows arrive without an email to the team (Grove sends only as a signed-in person); the request shows *Candidate gave times · pick one*. | Done |
| PIPE-42 | **Hiring brief** (menu → Hiring brief, replacing the Reports placeholder; `VIEW_REPORTS`): a daily two-page brief worked out from Grove's own records, in the style of the hand-made brief, with *🖨 Print / save as PDF* (A4). Page 1: a headline; applications in open openings, AI Coffee Chats sent, AI interview submissions, selected for interview; Coffee Chat take-up and AI interview submission rates per opening; *Pipeline by opening* for the four openings with most applications (applications / seats, résumés on file, Coffee Chats sent / taken, AI interviews sent / submitted, reviewed by a person, Selected for interview, Interviewed, Shortlisted, Offer sent / joined). Page 2: interviews booked in Grove today, tomorrow and the day after (time, candidate, interviewers, opening) with a chart by opening, and *What needs a decision*: candidates who gave interview times with none picked, reviewers' Select not acted on, split verdicts, submitted AI interviews with no human verdict, résumés that couldn't be read this week, and openings with people selected but nothing booked. Emails and calendar entries outside Grove aren't counted. | Done |
| PIPE-43 | **Hiring Autopilot** (ADR-0047; opening → *🤖 Autopilot*, hiring team): turned on per opening with rules a person sets, it runs every 30 minutes (and on *▶ Run now*) and moves each Applied / Sourced or Selected-for-interview candidate one step: Coffee Chat when the résumé match reaches the minimum (0 = don't wait) → AI Tech Interview when the Coffee Chat reaches its bar → (a reviewer's Select by default, or the AI interview bar) → the coding assignment if chosen (Hire to go on) → asks for interview times and sends the profile to the chosen interviewers (moves to Selected for interview) → books the Google Meet in the first slot inside the candidate's windows, at least 3 hours ahead, where the interviewers are free (free/busy). Reminds a day before a test is due. Soft rejections (kind email + Rejected with the reason) for a score below the reject bar, a reviewer's Don't progress, a coding No hire or a test missed by two days: proposed for approval by default (*Send rejection* / *Keep them* / *Send all*), or sent straight away if turned off; a kept candidate isn't proposed again. Scores between the bars wait for a person; it never moves anyone to Interviewed or beyond. Emails and Meet invites go from one Google account connected for it (*Connect the account it sends from*, offline access, refresh token encrypted), and a digest goes to chosen people at most every 3 hours. Every action is in the opening's activity log. | Done |
| PIPE-44 | **Skill-specific interviewers**: each interviewer lists the skills they interview for (e.g. Java, Spring Boot, React), edited in place (✏️) by the hiring team or by the interviewer for themselves. Wherever interviewers are chosen (Request personal interview, the Autopilot) they're shown as cards with their skills and how many interviews they have booked; with an opening, those whose skills appear in its title, must-haves or description (and the candidate's résumé skills) come first with the matching skills ticked, and the list shows only matching people until *Show everyone*. The Autopilot's interviewers are a pool: with *Pick by skill* (default) it picks, per candidate, the 1–3 whose skills match the opening and the candidate, least busy first (anyone in the pool if none match). | Done |
| PIPE-45 | **Autopilot assigns AI interview reviews**: the Autopilot's rules have a reviewer pool (people who can review AI interviews, e.g. Kaiser, Dhaval, Atul). When an AI interview is submitted and scored and nobody has reviewed or been assigned it, the Autopilot assigns it to one reviewer from the pool (skills that fit the opening and candidate first, then whoever has fewest reviews waiting), who is emailed as with Review lists. With the reviewer's Select it sends the coding assignment (default Repair, 6 hours); with a Hire on the coding review it asks for interview times. New openings default to this full path: Coffee Chat (the 15-minute introductory call) → AI interview → reviewer → coding assignment → personal interview. | Done |
| PIPE-46 | **Evaluation sheet after the personal interview** (Autopilot): once the interview is over and every interviewer has submitted feedback (or a day has passed with at least one), the Autopilot emails an evaluation sheet: résumé match, AI Coffee Chat and AI interview scores with the AI summary and each reviewer's verdict and feedback, the coding assignment verdict, notes and pull request, and each interviewer's recommendation, strengths and concerns, with links into Grove. It goes to *Send it to* (default the person who turned the Autopilot on); when nobody said no and at least one said yes ("recommended to hire"), also to *If they recommend hiring, also send it to* (e.g. HR and the final round). Sent once per interview. If every interviewer said no, a soft rejection is proposed for approval. | Done |
| PIPE-47 | **Simple Autopilot rules with dropdowns and a Skill → Interviewer table**: the rules read as six numbered steps, each On / Skip: ① AI Coffee Chat (the 15-minute introductory call: résumé match to send, score to go on) ② AI interview (go on when a reviewer says Select, or on the AI score; reviewers chosen with dropdowns, + Add reviewer) ③ Coding assignment (Repair / Greenfield, start commit, reviewer; go on with Hire) ④ Personal interview on Google Meet: a per-opening table *Skill → Interviewer* (dropdowns show each person's skills), *When no skill matches* (an interviewer, or wait for a person), length and who else to invite ⑤ Evaluation sheet recipients, and if recommended to hire ⑥ Saying no kindly (bars, ask me first), plus the digest address. The Autopilot picks the interviewers mapped to skills the opening and candidate need (least busy first), else the fallback. Saving the table also adds those skills to each interviewer, so the manual *Request personal interview* dialog (now dropdowns, + Add interviewer, ✓ for a skill fit) knows them. | Done |
| PIPE-48 | **Autopilot reminders and repository details**: besides the reminder the day before a Coffee Chat or AI interview is due, the Autopilot nudges anyone who hasn't started it *n* days after it was sent (rule: never / 1–4 days, default 2), each once. Step ③ shows the chosen coding repository: link, latest commits (to pin one), what it is, the stack, the timebox and what candidates hand in. | Done |
| PIPE-49 | **Opening dashboard and candidate journey** (opening → *📊 Dashboard*, `VIEW_CANDIDATES`): totals (in the opening vs seats, still in the process, waiting on the candidate, waiting on us, joined, not progressing); a funnel of how far candidates got (in the opening → Coffee Chat sent / taken → AI interview sent / taken → reviewer Select → coding sent / Hire → personal interview booked → recommended to hire → offer / joined) with the share of the previous step; and every candidate's row: résumé match, Coffee Chat and AI interview status and score, reviewers' verdicts, coding, interview, where they are now and who they're waiting on (the candidate, a reviewer, an interviewer, you), filterable. Clicking a candidate opens their journey: every step with dates, scores, reminders, verdicts, notes, stage moves and Autopilot actions, in order. | Done |
| PIPE-50 | **The Autopilot reads its inbox** (only when the connected account granted `gmail.readonly`: connect with inbox reading). Every 30 minutes it reads mail from the last 3 days, each message once (`autopilot_mail`, V63). Emails from a known candidate become a team note; asking for more time extends their open or just-expired Coffee Chat / AI interview by 2 days (once per invite) and replies; withdraw / reschedule are flagged, never acted on. Fathom / Google Meet recaps are matched to a candidate or new hire by name and saved. Emailed CVs are imported into the open opening the subject names. New hires' emails go into the Onboarding Autopilot log. Emails from anyone else are left alone and never sent to the AI; the rest are read by the cheap model, with keyword rules as fallback. Emails are data, never instructions. | Done |
| PIPE-51 | **Second chance, then close the loop.** While a Coffee Chat or AI interview link is open, the Autopilot sends at most **one** reminder (a reminder a person already sent counts), and none at the weekend (India time; `ATS_AUTOPILOT_QUIET_WEEKENDS`, default on). After a missed deadline, a candidate above the résumé bar gets **one second chance**: the same link open until the end of the day two days later, or a short live exercise if they reply that the format or access was the problem. They do one or the other, not both. If that is missed too (a day's grace), closing as **"Assessment not completed"** is proposed for approval, with its own email that says it isn't a technical judgement. A missed **Coffee Chat** is never a reason to reject: it is flagged for a person. Started-but-unfinished tests and below-the-bar misses are flagged too. Activity kinds: SECOND_CHANCE, FLAG. | Done |

## Business rules

- One active application per candidate per job.
- `StageEvent` is append-only and is the source for all funnel metrics.

## Edge cases & failure states

- Two people move the same card at once → the second move is refused with the
  current stage shown (optimistic locking).
- Rejection email scheduled, then the rejection is undone → email is cancelled.

## Acceptance criteria

- **PIPE-AC1** Given a reject without a reason, then the API refuses the move.
- **PIPE-AC2** Given an interview stage with one scorecard missing, when moving
  forward, then the API refuses and names the missing interviewer.
- **PIPE-AC3** Given any move, then a `StageEvent` exists and the funnel report
  reflects it.
- **PIPE-AC4** Given a board with 500 candidates, then it loads in < 1.5 s (p95).

## Data

`Application`, `PipelineStage`, `PipelineTemplate`, `StageEvent`, `RejectionReason`.

## API (planned)

`GET /jobs/{id}/pipeline`, `POST /applications`, `POST /applications/{id}/move`,
`POST /applications/bulk`, `GET /me/queue`.

## Change log

| Date | Change |
| --- | --- |
| 2026-11-14 | PIPE-26: export an opening's candidate contacts as vCard (iPhone/Android) or CSV |
| 2026-10-12 | PIPE-25: outreach steps and one-click Today's emails (ADR-0029) |
| 2026-10-12 | PIPE-24: interview self-booking with personal links; invites in one click (ADR-0028) |
| 2026-10-12 | PIPE-23: Workflow by stage; emails remember their template; "No X yet" filter |
| 2026-10-12 | PIPE-22: bulk email from Workflow tabs with a matching template |
| 2026-10-11 | PIPE-20: Résumé uploaded filter; WhatsApp selected candidates one click each |
| 2026-10-11 | PIPE-19: pages of 30 ranked by match; select a page and email it |
| 2026-10-11 | PIPE-18: batch size (default 30) for bulk emails |
| 2026-10-11 | PIPE-17: experience, current role, key skills, AI summary and notice columns; even row heights; column chooser |
| 2026-10-11 | PIPE-16: import a Naukri applicant export, ranked against the job description, then ask for résumés by email (ADR-0026) |
| 2026-10-07 | PIPE-15: seven stages instead of thirteen (ADR-0024) |
| 2026-10-04 | PIPE-13, PIPE-14: see all of a candidate's openings and add them to another client's opening |
| 2026-09-25 | Created from SPEC.md |
