# Interviews & scorecards

| | |
| --- | --- |
| **ID prefix** | INT |
| **Status** | In progress (scheduling and feedback shipped) |
| **Chunk** | 4 |
| **Owner** | TBD |
| **Related** | [pipeline.md](pipeline.md), [client-submissions.md](client-submissions.md), [ai-assistance.md](ai-assistance.md) |
| **Last updated** | 2026-12-24 |

## Summary

Schedule interviews against real calendars, let candidates pick slots, and
collect structured, rubric-based feedback that must be in before a decision.

## Users

| Role | Uses this feature to |
| --- | --- |
| Recruiter | Schedule, reschedule, chase feedback |
| Interviewer | See assigned interviews, submit scorecards |
| Hiring Manager | Run the debrief and decide |
| Candidate | Book or reschedule slots |

## User stories

- **INT-S1** As a Recruiter, I want to offer a candidate slots where the whole
  panel is free so that scheduling takes one email, not five.
- **INT-S2** As an Interviewer, I want the candidate profile, the scorecard and
  the video link in one place so that I'm ready in two minutes.
- **INT-S3** As a Hiring Manager, I want all scorecards side by side at the
  debrief so that I decide on evidence.

## Requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| INT-01 | Schedule an interview for an application: stage, duration, panel, type (video / in person / phone); free-busy lookup across the panel's calendars. | MVP |
| INT-02 | Candidate self-booking: send a link with available slots; booking creates calendar invites with a Meet/Teams link. | MVP |
| INT-03 | Reschedule and cancel, from either side, with notifications. | MVP |
| INT-04 | Scorecard template per stage: competencies with 1–4 ratings and guidance, notes, overall recommendation (strong no / no / yes / strong yes). | MVP |
| INT-05 | Interviewers see other panel feedback only after submitting their own. | MVP |
| INT-06 | Feedback reminders at 2 h and 24 h after the interview; overdue feedback flagged to the Recruiter. (Partly built: INT-41.) | MVP |
| INT-07 | Debrief view: all scorecards for the application side by side, with assessment results. | MVP |
| INT-08 | Interviewer sees only candidates they are assigned to, without contact details or CTC. Their email names the candidate's email address (INT-58). | MVP |
| INT-09 | Client interview rounds recorded as client feedback (not internal scorecards), via the client review link or by the Recruiter (see [client-submissions.md](client-submissions.md)). | MVP |
| INT-10 | Panel rotation and interviewer load-balancing. | v1 |
| INT-11 | AI summary of scorecards for the debrief, labelled as AI (see [ai-assistance.md](ai-assistance.md)). | v1 |

### First release: schedule on Google Calendar (shipped 2026-09-29)

A simpler first cut of INT-01 and INT-03, decided in ADR-0005.

| ID | Requirement | Priority |
| --- | --- | --- |
| INT-12 | Admins and Recruiters schedule an interview from the candidate's panel: title (the candidate sees it), date, time, duration (15–480 min), time zone (the browser's), optional interviewer emails (up to 10), and a message to the candidate (prefilled). | Done |
| INT-13 | The interview is created on the scheduler's own Google Calendar with a Google Meet link; Google emails the invitation to the candidate and interviewers. The ATS stores the Meet link, calendar link and event id. | Done |
| INT-14 | Staff connect their Google Calendar with scope `calendar.events` only; sign-in never asks for it and candidates can't start it. The token lives in the session only. Not connected or expired → "Connect Google Calendar", then back to the same candidate. | Done |
| INT-15 | The candidate must have an email; staff can edit a candidate's name, email and phone (emails unique; the audit log records which fields changed, not the values). | Done |
| INT-16 | Google fails or refuses → nothing is saved and a clear error is shown ("Nothing was sent"). | Done |
| INT-17 | Cancel (organiser only, optional internal reason) deletes the event and Google emails everyone. Scheduling and cancelling are added to the application history and the audit log. | Done |
| INT-18 | Interviews page and dashboard list upcoming interviews with Meet links; Interviewers see only interviews they are on and no candidate contact details. | Done |
| INT-19 | Candidates see their own upcoming interviews (title, time, Meet link) in their area; never the panel, organiser or notes. | Done |
| INT-20 | **Reschedule** from the candidate's panel (recruiters and admins), for upcoming or missed interviews: new date, time, duration and interviewers, with an optional reason. A calendar interview is moved in place on the organiser's Google Calendar (only they can move it), so the **Meet link stays the same** and Google emails everyone the new time; a logged interview just changes in the app. Never into the past; not once cancelled. Feedback drafts stay. History shows "Rescheduled from … to …"; audited. | Done |
| INT-21 | **Interview questions** page for staff who interview (VIEW_INTERVIEWS: admin, recruiter, hiring manager, account manager, interviewer): 23 categories and 645 questions, about 30 per category across levels (problem solving, data structures for freshers with Java/Python/JavaScript/C++ questions, live coding, Java, Spring Boot and Hibernate, Python, JavaScript and TypeScript, HTML/CSS and accessibility, React, Angular, Node.js, SQL, system design, microservices and messaging, CS fundamentals, web security, unit testing and code quality, Git and engineering practices, DevOps and cloud, QA automation, data analytics, AI/GenAI, project deep-dive and behaviour). Each has a level (fresher, 1–3 years, 3+ years), what a strong answer covers and the red flags, plus how to run and score the round (1–4 scale). Content lives in `resources/interview/guide.yml`. | Done |
| INT-22 | Filter by role (the role-test roles), level, language, category and search; pick questions for an interview (kept in the browser); hide the answer guides while sharing a screen; print. Linked from the Interviews page. | Done |
| INT-23 | Candidates, client contacts and approvers can't read the questions (the API refuses; there is no link in their navigation). | Done |
| INT-24 | **Feedback form** (ADR-0017), at `/interviews/{id}/feedback`, beside the candidate's details (INT-46). How it went (happened, ended early, candidate didn't join, I couldn't join); rate each area on the 1–4 scale from the interview questions guide with optional evidence (the areas come from the opening, INT-44); strengths, concerns, the questions asked, a decision (INT-45) and notes. A decision and at least one rating are required when the interview took place; a no-show needs only a note. Not for cancelled interviews. One entry per person, editable; submits and edits are audited. | Done |
| INT-25 | Who gives it: the organiser and the listed interviewers, plus recruiters and admins (who may run an interview for someone). Hiring managers and account managers who weren't on the panel read it. The candidate's drawer shows, per interview, "Feedback: n of panel" with the decisions and a link to the form. | Done |
| INT-26 | Independent opinions: a panel member sees the others' feedback only after submitting their own (INT-AC1). | Done |
| INT-27 | "Waiting for your feedback" on the Interviews page: interviews you were on that started, ended in the last 30 days and have no feedback from you. Candidates, client contacts and approvers can never read or write feedback; an interviewer can't open an interview they weren't on. | Done |
| INT-28 | **Interview kit** per opening (ADR-0019), at `/interview-kits/{jobId}`, linked from the opening, the Interviews page and the feedback form. Generated from the job description: the skills it asks for (must-have or nice to have), the level (from years of experience or words like intern, senior, lead) and the closest role test. Recruiters and admins can change the level or role and regenerate; regenerating picks fresh questions. Notes say what was assumed (no description, no years given, no clear role). Rule-based, no AI; it suggests and the panel decides. | Done |
| INT-29 | The kit's contents: (1) the **online test**, the role test at that level, with **Create this test** (a draft to check, then send); (2) a **screening call** with questions from the job's must-haves, work mode, location and availability; (3) a **technical interview** with questions written from the must-haves plus questions from the interview guide for each skill, with strong answers and red flags; (4) **live coding**: a warm-up and a main problem at the level, with the expected approach and what to look for, plus data-structure questions to discuss (a hands-on exercise instead for SQL, DevOps and data-analyst roles); (5) **system design** from mid-level up; (6) a **project deep-dive**; then the **scorecard** and hire bar. Answer guides can be hidden before sharing a screen; the kit prints. | Done |
| INT-30 | When the job description changes after the kit was made, the kit says so and offers to regenerate. | Done |
| INT-31 | Replaced by INT-44: the form no longer adds skills to six standard areas; it asks about the opening's own. | Done |
| INT-32 | Who sees kits: hiring staff (VIEW_CANDIDATES) for any opening; interviewers only for openings where they are on an interview panel. Candidates, client contacts and approvers never. Generating is audited. | Done |
| INT-33 | **Log an interview held elsewhere** (recruiters and admins), from the candidate's panel: a Meet or call set up outside the app, already held or happening now (last 90 days). No calendar event or email; it adds the interview (the logger is organiser, plus listed interviewers) so the panel can give feedback. History notes it as logged. | Done |
| INT-34 | **Recent interviews and feedback** on the Interviews page: every interview that started in the last 30 days (hiring staff see all; interviewers only theirs), with how many have given feedback, whether yours is due, and a **Give feedback** / **View feedback** button. The candidate's panel always shows the feedback link, or says it opens when the interview starts. | Done |
| INT-35 | **Fill the form during the interview**: it's available any time for an interview that isn't cancelled, because interviews happen early or late (if the scheduled time is still ahead, the page says so and suggests cancelling or rescheduling the invite). Until submitted, it saves itself as a **private draft** a couple of seconds after each change (or with Save draft); a draft needs nothing filled in, isn't visible to anyone else, doesn't count as feedback in progress counts or "yours is due", and sends no admin update. While the interview is on, the page says so, with the Meet link and the interview kit. Submitting (recommendation required when it took place) shares it with the panel; a submitted form can be updated but not turned back into a draft. | Done |
| INT-36 | **Live coding room**: on an interview's feedback page, folded into one line until someone clicks *Set up*, the panel (or a recruiter) opens a coding room with a problem: one from the opening's interview kit, any built-in coding problem, or one they type (title, statement, optional sample). The page gives a private link to paste in the Meet chat. Not for cancelled interviews; the candidate needs an email on file. Opening and ending are audited. | Done |
| INT-37 | **The candidate's side**: the link opens a page where the candidate, signed in with the email on their application, sees the problem, picks a language (Java, Python, JavaScript, C++), writes code and runs it on the samples in the Judge0 sandbox (up to 200 runs). Code saves itself about a second after each change. Anyone else, signed in or not, gets "not found". When the interviewer switches problem it appears within a few seconds; once ended the page is read-only. They still share their screen in Meet. | Done |
| INT-38 | **Watching**: the panel sees the candidate's code update every couple of seconds, the language, when it last changed, whether the candidate has the room open, and the last run. They can run the current code on the samples themselves (it doesn't use up the candidate's runs), switch to the next problem (the previous one, its code and result are kept under Earlier problems) and end the room. | Done |
| INT-39 | **Private notes** in the room for the panel, saved as they type. Candidates never see notes, earlier problems or the interviewer's view. Staff who can see the interview but aren't on the panel see the room read-only. | Done |
| INT-40 | **Interview rounds**: an interview can be the **In person interview** (Google Meet, 45 min by default) or the **HR round** (30 min). They follow the 15-minute call, the AI interview and the coding assignment. The hiring team picks the round when they request (PIPE-40), schedule or log an interview; the HR round is suggested once the candidate has had an in person interview. "Other interview" has no round and works as before. In a round, feedback is owed by the **interviewers only**: whoever just arranged it (organiser or scheduler) can read it straight away and isn't counted (with no interviewers listed, the organiser owes it). | Done |
| INT-41 | **Ask for feedback**: once an interview has started, the hiring team clicks **Ask for feedback** (Interviews page or the candidate's panel). Each interviewer who hasn't submitted gets an email from the sender's Gmail with a link that opens the feedback form after they sign in. Refused before it starts, when it's cancelled, or when everyone has answered; people who can't open the form are named instead of emailed. Where the opening's Autopilot is on, it asks by itself when the interview ends, and once more a day later if feedback is still missing. Audited (INTERVIEW_FEEDBACK_ASKED). | Done |
| INT-42 | **Then the HR round**: when every interviewer of the in person interview chose Accepted, the candidate's next step (WF-04) is to set up the HR round, until one is booked; after an Accepted there, HR makes the offer (OFR-10), and the step then says where the offer is. A Rejected, a no-show or missing feedback doesn't suggest it. Nothing is booked or moved by itself. | Done |
| INT-43 | The message written to the interviewers on an interview request is never put on the Google Calendar invite, because the candidate is on it too. | Done |
| INT-44 | **The form follows the JD**: the areas to rate are the opening's must-haves when the team typed them, else the skills its job description names (up to 8, each with the line that asks for it), plus the experience it asks for, problem solving and communication. The HR round has its own: communication, motivation, ownership, experience, location and work mode, notice period. An opening with nothing to go on gets six general areas and the form says why. By rules, no AI. | Done |
| INT-45 | **Accepted or Rejected**: the form needs one of the two, with an optional *I feel strongly about this*. It's the interviewer's view: nothing is sent to the candidate and nobody is moved by it. Stored as before (YES / NO / STRONG_YES / STRONG_NO), so older feedback reads the same way. | Done |
| INT-46 | **One screen for the interviewer** (ADR-0049): `/interviews/{id}/feedback` has *Join Google Meet*, *Open JD* (shown on the page; interviewers can't open openings), the candidate's details and the form. The details: résumé (fit, headline, skills, the file), each AI interview's score, summary, strengths, points to check and reviewer verdicts with *Open AI review* (INT-49), the coding assignment's result, scores, review, pull request and AI score sheet (ASMT-58), and earlier interviews' feedback and recordings; "Not here yet" names what's missing. For the people on that interview and hiring staff only: anyone else, a cancelled interview's interviewer and the candidate get nothing. No phone, email or salary; the résumé file is shown as it is. Opening the résumé is audited. An assignment sent from someone's mailbox that nobody answered yet reads "Sent by email on 5 Jan, nothing handed in yet", not "Not sent" (ASMT-56). | Done |
| INT-47 | **The interviewer is emailed that screen's link; the candidate never is.** Booking (schedule, interview requests, booking links, the Autopilot) emails each interviewer once, from the booker's Gmail: when, the Meet link, one link to the screen and what isn't there yet. The candidate gets only the Google Meet invite, which never mentions it, because both are on it. Rescheduling emails only interviewers who were added. If Gmail isn't connected or an address can't open the screen, the booking stands and the page says who wasn't emailed; *Email the interviewers* sends it again. When booking, the form shows what's missing (résumé, AI interview, coding review); it warns, it doesn't block. The Autopilot doesn't ask for interview times without a résumé: it flags it for a person, and carries on once it's added. Audited (INTERVIEW_PACK_SENT). | Done |
| INT-48 | **Recordings**: an interview keeps a recording link (http or https only) and a transcript. Its interviewers and the hiring team add them on the screen; a Fathom recap the Autopilot matches to a candidate (PIPE-50) fills an empty link on their latest interview of the last 7 days. The next interviewer sees them. An HR round's recording is shown only to hiring staff and HR rounds, since salary is discussed there. Audited (INTERVIEW_RECORDING_SAVED). | Done |
| INT-49 | **Interviewers can open the AI review** of a candidate they're interviewing (`/ai-reviews/{id}`, while the interview isn't cancelled), to read and watch, not to give a verdict. Left out on the server: the expected salary, every answer in the notice period, salary and location part (and their videos), any other answer or sentence that mentions pay, and the reviewers' team notes. | Done |
| INT-50 | **Detailed feedback**: *Give detailed feedback* on the interviewer's screen opens a form (`/interviews/{id}/feedback/details`) that goes through the opening: each must-have and nice-to-have (rate it or choose *Not discussed*), how the candidate explained their coding assignment when there was one, the interview itself, whether the AI interview matches what the interviewer saw, and what HR should check. The short form stays; both save to the same feedback, and the short one keeps what the detailed one recorded. Accepted or Rejected needs its **reason** on both. "What HR should check" is for HR and the hiring team, not the next interviewer. The 15 min call and the HR round have the short form only. | Done |
| INT-51 | **HR takes over** (role **HR**, `RUN_HR_ROUNDS`): once every interviewer of the in person interview accepted a candidate, or the hiring team marked it passed or skipped (PIPE-58), HR sees them under *HR interviews → book the HR round*, books it on Google Meet and records it. HR reads the earlier interviews' feedback for those candidates only, and has no candidate list and no contact details there. The HR round also asks for expected pay, notice period and when they can join, which go to the offer (OFR-10). The hiring team can still book it. | Done |
| INT-52 | **The 15 min call can be made by a person** instead of the AI Coffee Chat; the recruiter chooses per candidate (*Arrange the call*). It's a round of its own (15 min, Google Meet, booked at a time or after asking for the candidate's times), shows as the same step either way, and doesn't move the candidate to Selected for interview. The Autopilot then sends no Coffee Chat, waits for the caller's answer and goes on with an Accepted. | Done |
| INT-53 | **Interviews page in the order it needs someone**: feedback you owe, HR rounds to book, candidates who gave times, coming up, waiting for times, feedback missing, done in the last 30 days. Interview requests are part of it instead of a page of their own. Booking or logging an in person interview or HR round moves someone still at Applied / Sourced to Selected for interview, as asking for times does (PIPE-40). | Done |
| INT-54 | **The Hiring steps page starts every step** (`GET /hiring-flow`, `VIEW_CANDIDATES`; buttons for the hiring team, `MANAGE_JOBS`). It lists who is at each step (INT-56) and opens on the furthest step the team can start for someone. 20 a page, first those whose step can start now, then who waits on someone here, then who waits on the candidate; within those, the call by résumé match, the others by who has waited longest. Each candidate has one button for that step and *All steps* for the whole flow in place; a search finds anyone, with who has to act when it isn't the team. At the coding assignment a line counts the candidates who were sent one (by email too, ASMT-56), who handed one in, and who waits for its review. Ready means, in the order of INT-60: the résumé or the profile fits (AI interview); the AI interview scored 60 or more, or a reviewer said Select (coding); the code scored 70 or more, or its review is Accepted or Maybe (call); the call accepted, or the stage Selected for interview (in person); every interviewer accepted (HR round). After any other result a person decides on the candidate's page. No contact details in the list; nothing is sent until the step's form is sent. | Done |
| INT-55 | **Interviews booked in Google Calendar** (PIPE-60). A meeting in the connected account's calendar with one to three candidates among its guests is kept as an interview: booked, moved, cancelled, and the candidate's *no* to the invitation. The title names the round, else the length (up to 20 minutes is the 15 min call). An in person interview is taken by an interviewer: a colleague with the Interviewer role, or one who isn't a member of the app; what the rest of the team holds alone is the 15 min call, whatever its title or length. That is looked at again at every check, for the ones found earlier too, and someone only the meeting had moved to Selected for interview goes back to where they were. Inductions and other joining meetings are left out, as are past meetings of people who left the process. The interviewers are the colleagues invited: those with the Interviewer role if there are any, whoever arranged it only when alone. An interview recorded by hand within 45 minutes of it is linked, not listed twice. A coming in person interview or HR round moves someone at Applied / Sourced to Selected for interview, as booking here does (INT-53). The calendar is only read; nobody is emailed. **Who joined**: if Google Meet is allowed, each interview says who was in the call and for how long, as Google recorded it (kept 30 days, only for calls the connected account can see). **Results nobody wrote down**: Home lists the interviews that took place without a result, and *Say how it went* on Interviews records it (PIPE-58). An interview isn't waiting any more once the team said how the step went, or the candidate has gone further or left; one found in the calendar then doesn't wait for its interviewer's feedback either. | Done |
| INT-56 | **Hiring steps: one opening, step by step** (the hiring team's name for the Interviews page; HR and interviewers keep *HR interviews* and *My interviews*). Choose an opening, or all open positions, and everything on the page is about it: the steps, coming up, feedback missing, done (folded away). The steps have the same numbers and names everywhere: Step 1 - Résumé check, Step 2 - AI interview, Step 3 - Coding assignment, Step 4 - 15 min call, Step 5 - In person interview, Step 6 - HR round, Step 7 - Offer. Everyone still in the process is at exactly one step: the one the team can start for them now, else the one they are in the middle of; after an accepted HR round, the offer. An in person interview that didn't take place doesn't hold someone who has an assignment to hand in: they are at the coding assignment until it is in, then they wait for a new time. So the numbers of an opening add up to its candidates in the process. The opening's own candidate list (`GET /jobs/{id}/hiring-steps`) filters by these steps instead of by stage, with joined, talent pool, rejected and withdrawn after them; changing the stage there is an optional column, and the résumé filters fold away. The cards on Openings (`GET /hiring-flow/openings`, JOB-13) count them too. | Done |
| INT-57 | **The interviewer's email carries the candidate's work** (the INT-47 email, ADR-0055). Attached: the résumé on file and, once the AI has read the handed in code (ASMT-58), its score sheet as a PDF. In the text: the AI interview's score and summary with its link, the coding pull request's link and verdict, and the AI code review's score and summary. Each interviewer is sent only what they may open on the interview's page, so nothing about pay (INT-46). What isn't there is named under *Not there yet*, e.g. no AI interview, and never blocks a booking; a score sheet that can't be drawn is left out. The booking forms list what will be emailed and what is missing. *Email the interviewers* sends the same, also for interviews booked in Google Calendar (INT-55). The candidate's Google Meet invite and emails mention none of it; someone who can't open the page isn't emailed. | Done |
| INT-58 | **Copies of that email, and the candidate's address** (V76). The INT-57 email names the candidate's email address, so the interviewer can write to them. Whoever books the interview is in Cc, and so is everyone an admin ticked under Users → *Edit* → *Copy them on every email to interviewers* (each member, off by default). Only active staff whose roles let them see candidates: others can't be ticked, and losing such a role ends it. The booking forms and the notice after booking name who is copied. The candidate is never copied. The email reader (PIPE-60) skips the app's own emails, so a copy that arrives in the connected mailbox isn't taken for an application. | Done |
| INT-59 | **The steps as a ladder** on the Hiring steps page, in place of the row of step buttons. The goal, *Joined*, is at the top and Step 1 at the bottom. Each rung says how many are on it now (INT-56) and how many finished it so far: résumés checked (or anything after that started), AI interviews taken, assignments handed in, calls done, interviews held, HR rounds held, offers sent. Finished counts what took place, not how it went, and keeps people who were rejected or went further; a call or interview nobody came to doesn't count, and a step the team marked passed or not passed does. Someone who took the AI interview stays counted when it is sent to them again. It is drawn as a ladder: narrower towards the goal, with a flag at the top and figures standing on the rungs, one for each person, or for up to 2, 5, 10… people when a step is crowded (never more than 60 figures; a line under it says how many people a figure is). The goal shows who joined, of the positions to fill when every opening shown says how many it has. Pressing a rung lists who is on it; choosing an opening gives that opening's ladder. API: `ladder` in `GET /hiring-flow`. | Done |
| INT-60 | **One fixed hiring process** (ADR-0062), the same for every opening, with what a person does after what a candidate can do alone. Résumé check: a match of 50% or more, 7 days. AI interview: 60 or more, 3 days. Coding assignment: 70 or more, 3 days. 15 min call: the hiring team, 2 working days. In person interview: an interviewer's yes, 3 working days. HR round: 2 working days. Offer: after Finance, 2 working days. A score that passes needs nobody's decision; a reviewer's word or a step the team marked (PIPE-58) counts before the score; a low score doesn't stop somebody the team already went on with. Somebody who had their call before the tests keeps it. The steps are in this order everywhere: the ladder, the candidate's page, Home, Candidates, Openings. Under the ladder one line says what passes the chosen step, how long it may take and how many are over it; each row says how long they have been there, in red when that is too long, and Home says *Over the time limit*. For a test the candidate has, their own deadline counts; weekends don't count for what CodeWalnut does; nobody is late while a meeting is coming up. API: `late` and `rule` in `GET /hiring-flow`, `since` and `late` in its rows, `late` in `GET /home/progress`. | Done |
| INT-61 | **Scout runs the process up to the 15 min call** (ADR-0062; `MANAGE_JOBS`; an opening's Settings, *Scout*). Off until somebody of the hiring team turns it on for an opening; before that the card shows the rules and what Scout would do now, with every name, what decides it and how many emails (`GET /jobs/{id}/autopilot/preview`; nothing is done). On, every 30 minutes: it sends the AI interview to whoever fits, one reminder, the coding assignment to who scored 60 or more, one reminder, has the code scored, asks who scored 70 or more for call times and books the call with whoever turned Scout on, 9 AM to 6 PM on working days. It asks once for code that can't be opened. **Nobody is rejected by Scout.** Too low a score, or no answer a day after the deadline to a reminder (INT-65), moves somebody to the talent pool (INT-66), without an email. Who was held for no answer and writes comes back, with two more days for the AI interview; a low score isn't undone by an email. Who has no AI interview yet but code that scored too low goes to the talent pool without one. A person is asked when the two scores disagree, when the AI interview was too low (or its reviewer said no) but a meeting was arranged after it, when none of the times given for a call is still ahead on a working day, when there is no résumé and too little to make one from (INT-62), and when a candidate asked something: Scout waits until they have an answer, and Home shows it, also for somebody in the talent pool. What a person decided stays. Where somebody of the team deals with a candidate, Scout sends no new test and takes nobody off the ladder: while a meeting is booked, for three working days after the team asked for times or wrote to them by hand since their last result, and when a person passed them while they had the test (then it asks). Times given for a call the team asked for are booked by Scout too, with whoever takes that call. Emails go out Monday to Friday, 9 AM to 6 PM India time, 40 in a run and 200 a day at most, whoever is nearest to an offer first; somebody in two openings hears about one. Every action is in the opening's log and on the candidate's history, Home says *Scout today: …* (`GET /autopilot/today`), and whoever turned it on gets the digest. On Home nobody is asked to do what Scout does by itself. It replaces the Autopilot's own rules (PIPE-43) for that opening and withdraws the rejections those had proposed. | Done |
| INT-62 | **ATS Generated résumé.** Somebody from a job portal who sent no résumé isn't held up by it: when their profile fits (INT-60) and says enough (skills, and a role, headline or experience), Scout makes a one-page PDF from it, *ATS Generated - Name.pdf*, and sends the AI interview. It has the name, headline, role, experience, place, notice period and skills the portal gave, no phone, email or pay, and nothing that isn't in the profile; it says at the top and at the foot that CodeWalnut made it and that it isn't the candidate's own. It is a kind of document of its own (`GENERATED_RESUME`): under *Documents* it has its own name, nobody can upload one, the candidate doesn't see it, and it never counts as their résumé: the interviewer's email still says the résumé is missing. It is made once, and not when there is a résumé. Too little in the profile: Scout asks for the résumé instead. | Done |
| INT-63 | **Both tests at once.** Once somebody passes the résumé check (50% match, or a Naukri profile that fits and says enough), Scout sends the AI interview and, on its next run (within half an hour), the coding assignment, so candidates can do either first. Whichever is handed in is scored straight away. Passing still needs both: the 15 min call is asked for at AI interview 60+ and code 70+, and a low score still means the talent pool, never a rejection. The code goes out early only while the AI interview can still be taken (whoever let its deadline pass is reminded first, INT-65), and never to somebody the team has already taken a step with by hand. There is one reminder for each test. | Done |
| INT-64 | **Only a Strong match goes on.** The résumé check passes at a **75%** match (was 50%), for a résumé or a Naukri profile. Fewer but stronger candidates get the two tests. Anyone below goes to the talent pool (INT-66), never told, and anybody in the team can put them back. Home's *new people* list uses the same bar (`StartOfDayService.GOOD_MATCH`). | Done |
| INT-65 | **A reminder before anyone leaves the ladder.** When the AI interview's link ended without being taken, or the coding assignment's deadline passed with nothing handed in, Scout opens what is missing for three more days (until 11:59 PM, India time) and writes once: one email that names everything still open, with the links, also an assignment that was sent from somebody's own mailbox (ASMT-56), which counts like any other from then on. No other test goes out on top of it. Only when nothing comes back a day after the new deadline do they go to the talent pool. Who was reminded by Scout while there was time has had their reminder. Somebody a person picked for an interview that isn't arranged yet, and somebody whose 15 min call has no answer yet, is reminded too, but Scout doesn't move them: a person decides. No reminder to who asked something, was turned down, is in the talent pool or has left, was told a test can be skipped, has a meeting coming up or an in person interview behind them, or was written to by hand in the last three working days. Without the email nothing is opened. Audited (TAKE_HOME_EXTENDED, ASSESSMENT_EXTENDED). | Done |
| INT-66 | **Talent pool.** The ladder only shows who is still moving up. Whoever doesn't make the cut at a step, or doesn't answer a reminder, leaves it for the talent pool: a place of its own at the foot of the ladder, with how many are there. Pressing it lists them, the last one first, with the reason (*Coding score 57, below 70*) and since when; *Put back on the ladder* (hiring team, `MANAGE_JOBS`) returns them to the step they were at, and Scout doesn't take them off again for the same reason. Nobody in it is rejected or told. Scout brings back who writes or hands in after all (INT-61). It is the one name for the status that was called *On hold*, on every page, in the daily update and in the chat with Scout; an opening can still be on hold. API: `pool` and `need=POOL` in `GET /hiring-flow` (`VIEW_CANDIDATES`). | Done |

## Business rules

- Feedback can be edited by its author; every submit and edit is audited (drafts are not)
  (first release: no lock when the stage moves on).
- An interviewer never sees a candidate's phone, email or salary on any page (INT-08); it's enforced on the server. The
  email they get for an interview has the candidate's email address (INT-58) and résumé (INT-57).
- Feedback is a record for people to decide on. It never moves a candidate by
  itself, and no AI writes or scores it.
- Interviewer load limit per week is configurable (v1).

## Edge cases & failure states

- Calendar API down → scheduling shows slots as unavailable and allows manual
  time entry; invites are retried. (First release: the error is shown and
  nothing is saved; the recruiter tries again — INT-16.)
- Panel member declines → Recruiter alerted to replace them.
- Candidate no-show → recorded as an outcome; no scorecard required.

## Acceptance criteria

- **INT-AC4** Given a scheduled interview, then the candidate and each
  interviewer are attendees of a Google Calendar event with a Meet link and
  Google was asked to email them (`sendUpdates=all`).
- **INT-AC5** Given Google fails, then no interview is saved.
- **INT-AC6** Given an Interviewer not on a panel, then that interview is not
  in their list.

- **INT-AC7** Given a panel member gives feedback, then the others on the
  panel see it only after giving theirs; staff who weren't on the panel see it
  all; candidates and client contacts get no access.

- **INT-AC8** Given an in person interview that is over, when the hiring team asks
  for feedback, then only the interviewers who haven't answered are emailed, and
  once they all choose Accepted the next step is the HR round.
- **INT-AC9** Given an interview is booked, then only its interviewers are emailed the
  link to the candidate's details and the form; the candidate's invite and emails
  never contain it, and signed in they get `403`.
- **INT-AC11** Given an interviewer accepted a candidate, then HR sees that candidate and nobody
  else, and finance sees nothing until there is an offer.
- **INT-AC10** Given an interviewer opens the AI review, then no answer, video or
  text about salary is in what the server sends.

Tests: `HrRoundFlowTest`, `CandidateStepsFlowTest`, `InterviewPackFlowTest`, `FeedbackAreasTest`, `SalaryMentionsTest`, `InterviewFlowTest`, `InterviewRequestFlowTest`, `WorkflowRulesTest`, `AutopilotFlowTest`, `InterviewFeedbackFlowTest`, `InterviewKitFlowTest`, `InterviewKitServiceTest`, `CodingRoomFlowTest`, `GoogleCalendarClientTest`,
`GoogleSignInConfiguredTest` (backend); `InterviewsPanel.test.tsx`, `CandidatePack.test.tsx`,
`InterviewFeedbackPage.test.tsx`, `DetailedFeedbackPage.test.tsx`, `InterviewsPage.test.tsx`, `InterviewKitPage.test.tsx`, `CodingRoomPanel.test.tsx`, `CodingRoomPage.test.tsx` (frontend).

- **INT-AC1** Given an interviewer who hasn't submitted, when they open the
  debrief, then peer feedback is hidden. (Done: INT-26.)
- **INT-AC2** Given an Interviewer requests an unassigned candidate, then `403`
  and an audit entry.
- **INT-AC3** Given an interview ended 2 h ago with no scorecard, then the
  interviewer has been reminded.

## Data

Built: `Interview` (V67 adds `interview_round`, also on `interview_request`, `recording_url` and `transcript`), `InterviewFeedback` (table `interview_feedback`, V17: one
row per interview and author email; ratings as JSON; attendance;
recommendation; V69 adds the reason and the detailed form's answers), `CodingRoom` (table `coding_room`, V21: one per interview; private token, current problem, code, last run, earlier problems and notes as JSON). Planned: `InterviewPanelMember`, `ScorecardTemplate`.

## API

Built: `GET /google/status`, `GET /google/connect?returnTo=`,
`GET /interviews` (upcoming), `GET/POST /applications/{id}/interviews`,
`POST /interviews/{id}/cancel`, `POST /interviews/{id}/reschedule`, `PATCH /candidates/{id}`,
`GET /candidate/interviews`, `GET/PUT /interviews/{id}/feedback`,
`POST /interviews/{id}/ask-feedback`,
`GET /interviews/{id}/pack`, `GET /interviews/{id}/pack/resume`, `POST /interviews/{id}/pack/email`,
`PUT /interviews/{id}/recording`, `GET /interview-readiness?applicationIds=&round=`,
`GET /interviews/feedback-due`, `GET /interviews/hr-to-book`, `GET /applications/{id}/interview-feedback`,
`GET/POST /jobs/{id}/interview-kit`, `GET /interviews/recent`,
`POST /applications/{id}/interviews/log`, `GET /coding-problems`,
`GET/POST /interviews/{id}/coding-room`, `POST /interviews/{id}/coding-room/end`,
`PUT /interviews/{id}/coding-room/notes`, `POST /interviews/{id}/coding-room/run`,
candidate: `GET/PUT /candidate/coding/{token}`, `POST /candidate/coding/{token}/run`.

Planned:

`GET/POST /interviews`, `PATCH /interviews/{id}`, `GET /interviews/mine`,
`GET /applications/{id}/debrief`,
public: `GET/POST /book/{token}`.

## Change log

| Date | Change |
| --- | --- |
| 2027-01-02 | INT-66: the talent pool, at the foot of the ladder, for who didn't make the cut; the candidate's status On hold has that name everywhere |
| 2027-01-02 | INT-65: Scout opens a missed test again and sends one reminder before anyone leaves the ladder, also for people somebody moved on by hand |
| 2027-01-02 | INT-63: who let the deadline of the AI interview pass goes on hold; the coding assignment no longer goes to them |
| 2027-01-02 | INT-61: the list before Scout is on names everyone, with the reason; no AI interview for who has code below the pass mark, no coding assignment after a low AI interview because a meeting was arranged, and call times nobody works are left to a person |
| 2027-01-02 | INT-60 to INT-62: one fixed hiring process with pass marks and time limits; Scout runs it up to the 15 min call; an ATS Generated résumé for who sent none (ADR-0062) |
| 2027-01-01 | INT-59: the ladder is drawn with people on its rungs; an AI interview sent again still counts as taken |
| 2027-01-01 | INT-59: the hiring steps are a ladder: who is on each step, who finished it, and who joined |
| 2026-12-31 | INT-55: a meeting the hiring team holds without an interviewer is the 15 min call, not an in person interview; earlier ones are put right |
| 2026-12-29 | INT-56: someone whose in person interview didn't take place is at the coding assignment while they have one to hand in |
| 2026-12-28 | INT-58: the interviewer's email names the candidate's address; whoever books and the people chosen under Users are copied |
| 2026-12-28 | INT-46: an assignment sent by email shows as sent before the work comes in |
| 2026-12-28 | INT-57: the interviewer's email carries the résumé, the AI score sheet, the AI interview's result and the pull request (ADR-0055) |
| 2026-12-28 | INT-56: Interviews is now Hiring steps: choose an opening, numbered steps, the same on every page |
| 2026-12-28 | INT-55: interviews booked in Google Calendar, who joined them, and which still need a result |
| 2026-12-28 | INT-54: the Interviews page says how many coding assignments were sent, handed in and wait for a review |
| 2026-12-26 | INT-51, INT-54: the hiring team can say how a step went (PIPE-58) |
| 2026-12-24 | INT-54: start every step from the Interviews page |
| 2026-12-24 | Detailed feedback with a reason, HR takes over accepted candidates, the 15 min call by a person, one Interviews page (INT-50 to INT-53, ADR-0050) |
| 2026-12-24 | One screen for the interviewer with the Meet link, JD, candidate details and a JD-based Accepted / Rejected form, emailed to them only; recordings; the AI review without salary (INT-44 to INT-49, ADR-0049) |
| 2026-12-24 | In person interview and HR round, asking interviewers for feedback by email, the HR round as the next step; the interviewers' message no longer reaches the candidate's invite (INT-40 to INT-43, ADR-0048) |
| 2026-10-04 | Live coding rooms: the candidate codes and runs in the browser while the panel watches (INT-36 to INT-39, ADR-0020) |
| 2026-10-04 | Feedback no longer waits for the scheduled time; Feedback buttons on upcoming interviews; scheduling defaults to today |
| 2026-10-04 | Reschedule interviews in place, keeping the Meet link (INT-20) |
| 2026-10-04 | Interview questions grown to 645 in 23 categories (new: Spring Boot and Hibernate, HTML/CSS, microservices, security, testing, Git and practices) |
| 2026-10-04 | Feedback form open during the interview, with private auto-saved drafts (INT-35) |
| 2026-10-04 | Recent interviews with Give feedback buttons; log interviews held outside the app (INT-33, INT-34) |
| 2026-10-04 | Interview kits generated from the job description (INT-28 to INT-32, ADR-0019) |
| 2026-10-04 | Feedback form after interviews, independent until you submit, with a "waiting for your feedback" list (INT-24 to INT-27, ADR-0017) |
| 2026-10-04 | Interview questions page for staff, with scoring guide and freshers' data-structures questions (INT-21 to INT-23) |
| 2026-09-25 | Created from SPEC.md |
| 2026-09-29 | "Connect Google Calendar" became "Connect Google (Calendar & Gmail)" (`/google/status`, `/google/connect`), shared with email (ADR-0006) |
| 2026-09-29 | First release: schedule on the organiser's Google Calendar with a Meet link, Google emails the invite (INT-12…INT-19, ADR-0005) |
