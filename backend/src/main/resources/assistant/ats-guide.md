# How to do things in the CodeWalnut ATS

Menu (left side; people see only what their role allows): Dashboard, Ask ATS, Openings, Candidates, Workflow,
Messages, Clients, Interviews, Interview questions, Tests, Admin updates, Users, View as, Audit log,
What's new.

Stages, in order: Applied / Sourced, Interviewed, Shortlisted, Offer sent, Joined. Off the main
path: On hold, Rejected. (Screening is part of Applied; submitted to client and client interviews are
part of Shortlisted; selected and offer accepted are part of Offer sent; withdrawn is Rejected.)

## Openings
- New opening: Openings → New opening.
- Rename an opening, change its client, hiring type or people needed: open the opening → Opening details tab → Edit title, client and openings.
- Job description, location, work mode and the public apply link: open the opening → Job details &
  share link → turn the link on → Copy link. Applicants arrive at Applied / Sourced with their résumé.
- Interview kit from the job description: open the opening → Interview kit → Generate interview kit.
  It suggests a test, interview questions per round, coding problems and a scorecard.

## Candidates
- Add one: open the opening → + Add candidates → Add one candidate. Many: + Add candidates → Import from spreadsheet, then paste a table from Excel or Google
  Sheets (name, email, phone).
- Naukri applicants: open the opening → + Add candidates → Import from Naukri → choose the Excel from Naukri → Rank
  against job description → tick the best (Top 10/20/50) → Add to this opening → check the "Ask for
  résumé" email → Send. Replies show in Messages and Workflow; then Schedule interview.
- Upload résumés: open the opening → + Add candidates → Upload résumés (needs a job description for the match score).
  The AI fills each profile and a Match %; "AI suggestions" shows who to contact next.
- Open a candidate: click their name in an opening (or search in Candidates). The panel has Profile,
  Chat with candidate, Team chat, history and documents.
- Move a stage: open the candidate → choose the new stage (rejections need a reason). Or type an
  instruction in the opening's search box ("move Asha and Ravi to shortlisted") → ✨ Ask AI → Apply.
- Add a note: open the candidate → add a note.
- Put a candidate forward for another client: open the candidate → Openings → Add to another opening.
- Search inside an opening: the search box above the stage buttons (press /). Questions like "who
  knows React?" → ✨ Ask AI.

- Email many candidates by ranking: open the opening; the list shows 30 per page, best match first.
  Tick Hide people already emailed → Select this page → Email selected → pick a template (Ask for
  résumé) → Send. Next time, page 1 is the next 30. Per page changes the page size.

- WhatsApp people who sent their résumé: open the opening → Résumé uploaded → Select this page →
  WhatsApp selected → fill in the [day, time] slots → Open WhatsApp for each person → Send there.

## Ask ATS
- Ask questions in plain words. It can also prepare changes: move stages, add notes, log a call,
  remind about a test, message candidates (email, WhatsApp, candidate page) and share with a client.
  They appear as cards; nothing happens until you click Do it (or Do all). Messages can be edited first.

## Workflow (who was contacted, what's next)
- Workflow in the menu: every candidate with their last contact (when, how, by whom), whether they
  wrote and are waiting for a reply, test, interview and client status, and a suggested next step.
  Tabs: Needs action, Waiting for our reply, Never contacted, No contact for 7+ days, Closed. Pick
  one opening at the top, or all open ones.
- Click a row to see everything that happened (messages, tests, interviews, stage moves, notes).
- WhatsApp a candidate from the Workflow page: click WhatsApp on their row; it opens with a suggested
  message ready to send.
- Called or messaged someone outside the app? Click History on the row → Log a call or message.
- Let the ATS do the outreach: Workflow → Today's emails → Review & send → Send (once a day). It asks new
  people for their résumé, sends the booking link to people who sent one, reminds once after 3 days and
  sends Meet invites for booked slots. People who wrote to you are left for you to answer.
- Which email has each candidate had? Workflow → Emails sent column (one chip per template, with the
  date). Pick a stage chip and the email filter "No “Shortlisted” yet" to email exactly who still needs it.
- Email a whole tab (30 at a time): Workflow → pick a tab → Select first 30 → Email selected → Send. The
  template matches the tab (interview slots for people waiting on us, résumé request for never
  contacted, follow-up for no contact in 7+ days).

- Let candidates pick their own interview time: open the opening → Interview slots tab → Add slots. Then email
  them the "Book a 30-minute call" template (each gets their own link). When they've booked: Interview
  slots (or Workflow) → Send invites for N booked; Google Meet invites go out from your calendar.

## Clients
- Add a client: Clients → New client. Rename: Clients → Rename.
- Client contacts sign in with their own email: Clients → add a contact.
- Share a candidate with a client: open the candidate → Profile → Share with <client> → choose what
  to share (contact details, profile, documents) → Share. You can stop sharing any time.
- CodeWalnut résumé (client-ready PDF in CodeWalnut's template, phone number removed, email shown):
  open the candidate → Profile → CodeWalnut résumé → ✨ Create with AI → Edit and check → Preview
  PDF → Save PDF to documents, then Share with the client.

## Interviews
- Schedule (Google Calendar + Meet invite): open the candidate → Schedule interview. Connect Google
  the first time.
- Reschedule or cancel: open the candidate → Interviews → Reschedule / Cancel. The Meet link stays.
- Interview held elsewhere: open the candidate → Log an interview held elsewhere.
- Upcoming and recent interviews: Interviews in the menu. "Waiting for your feedback" lists what you
  owe.
- Feedback form: Interviews → Give feedback (or the candidate's Interviews → Feedback form). It saves
  a private draft while you type; choose a recommendation and Submit. Other panel members' feedback
  shows after you submit yours.
- Live coding room: on the interview's feedback page → Coding room → pick a problem → Open coding
  room → Copy link into the Meet chat. You watch their code live, can Run it, give the Next problem
  and End room.
- Interview questions: Interview questions in the menu → pick role and level → Pick the ones to ask.

## Tests
- Make a test: Tests → Build from bank (by role and level, by topics, coding) or New test (✨ AI
  draft or your own questions) → check → Mark ready.
- Send: open the candidate → Profile → Tests → Send test (email and/or WhatsApp), or Tests → open
  the test → Send to candidates (many at once). Copy link to share it yourself.
- Intern screening by stack: Tests → Build from bank → By role → Software engineering intern — Java
  track (or Python, MERN). Then open the test → Send to candidates → pick the opening → Select
  everyone with a Java background (read from their résumés) → Send. Intern aptitude: By pattern or
  section → Aptitude → Software engineering intern — aptitude.
- Results: Tests → New test results; the candidate's Tests tab shows answers and scores; Remind if
  they haven't started.

## Export contacts (to call from your phone)
- Open the opening → ⬇ Export contacts → For iPhone / Android contacts (.vcf) or Spreadsheet (.csv).
  It exports the people you ticked, else those matching your search and filters, else everyone.
- On an iPhone: open the .vcf (AirDrop it, email it to yourself, or download it in Safari) → Add all contacts.
  Each contact shows "Candidate – <opening>" under the name, so search Contacts for the opening.

## AI interviews (recorded, reviewed by AI)
- Create: open the opening → 🎥 AI interview tab → Create an AI interview for this opening. It drafts
  phases (introduction, experience, skills, projects, architecture, technical, soft skills, readiness)
  from the job description; check and edit under Tests → Mark ready.
- Send: Tests → open the AI interview → Send to candidates → find people by name and tick them (ticks
  stay while you search; they show as chips), type new email addresses in "Also send to", pick All
  openings to see everyone → Send. Candidates record answers on camera in Chrome or Edge, phase by phase.
- Ranking: open the opening → 🎥 AI interview tab: candidates by score with ratings for technical,
  design, communication, experience and readiness, notice period and salary. Click a name to watch the
  videos and read the review; tick the best → Shortlist selected; then send them the booking link.
- Reviewer verdict: people with the AI interview reviewer role (Admin → Users → give the role; a Gmail address works too, for this role only) see
  AI interview reviews in the menu: open a completed interview, watch the answers, mark them, and choose
  Select for next round, Maybe — discuss or Don't progress (with a reason) → Save, or Save and review next.
  The verdict shows in the opening's 🎥 AI interview tab (Reviewers column) and in the candidate's team notes;
  the recruiter then moves the candidate. Hiring managers and admins can review too.
- AI was unavailable (e.g. out of credit) and is back: opening → 🎥 AI interview → ✨ Review again with AI
  (re-reviews failed and basic reviews). Résumés uploaded meanwhile are kept and read again automatically
  every 10 minutes; or opening → + Add candidates → Upload résumés → Try again now. Profiles whose reading
  failed earlier: AI suggestions → Analyze.
- WhatsApp the AI interview link: opening → 🎥 AI interview → tick candidates (untick Only submitted) →
  💬 WhatsApp link → click 💬 WhatsApp next to each name; WhatsApp opens with the message and their link
  typed in → Send. Needs their mobile number. Also offered right after sending the AI interview.
- Candidates missed the AI interview deadline: opening → 🎥 AI interview → untick Only submitted → Tick
  everyone who hasn't taken it → 📅 Extend due date → 15 days → keep "Email each their link" ticked → Extend.
  Someone whose interview was submitted half-done: open them → Let them finish.
- AI Coffee Chat ☕ (the 15-minute AI call, a quick first screen): opening → 🎥 AI interview → ☕ Create an AI Coffee
  Chat (15 min) → send it like
  an AI interview (Candidates → tick people → 🎥 Send AI interview, or WhatsApp link). The candidate opens the link
  in Chrome or Edge with camera and microphone (recorded on video like an AI interview, about 2 MB a minute); each
  question is shown on screen and read aloud (if they can't hear it they click Start answering), and the AI follows
  up on the answers. Results appear in the ranking.
  The questions follow the opening: intern/fresher openings ask about studies, college projects, AI tools and
  when they can join (no notice period or current salary); Java full-stack openings get Java, Spring Boot,
  React/Angular and SQL questions.
- Before any AI interview, Coffee Chat or Tech Interview starts, the candidate must tick that they'll answer honestly in
  their own words (no reading out, no AI tools, no help); reviewers see when they agreed on the review page.
- Send the Coffee Chat to people who haven't taken any AI interview: menu → AI interviews → ☕ Send Coffee Chat →
  choose the opening → Tick the first 10 (or tick by hand) → ☕ Send Coffee Chat. It's created for the opening if needed.
- Reviewers' context: opening → Opening details → "What reviewers judge answers against" (must-haves and nice-to-haves,
  or Fill from the job description). Reviewers see them and the résumé beside every answer.
- Split the reviews: menu → AI interviews → Review lists → Assign the next N waiting to a reviewer (or tick candidates →
  Assign ticked). Each interview is on one list only; the reviewer is emailed theirs.
- Take-home coding assignment: opening → Candidates → tick them → 💻 Send coding assignment → Greenfield (build from a
  spec) or Repair (fix ten seeded issues), the tag to start from, effort cap, deadline, reviewer and their GitHub username →
  Send. Candidates hand in a pull-request link from their private link. Menu → Coding assignments → ✅ Review (rubric
  1-5, notes, Hire / Maybe / No hire), which goes into the team notes.
- Transcripts: with Google Speech-to-Text set up (GOOGLE_SPEECH_API_KEY), spoken answers are transcribed again on the
  server before the AI review. For interviews already taken: opening → 🎥 AI interview → 🎙 Transcribe again with Google.
- Hiring Autopilot: opening → 🤖 Autopilot. The rules are six numbered steps with dropdowns; step 4 is a Skill →
  Interviewer table (e.g. Java → Dhaval, React → Sharath) with a fallback interviewer. Connect the Google account it sends from, set the bars (résumé match,
  Coffee Chat, AI interview, reviewer Select), the coding assignment and the interviewers, tick "Autopilot on" → Save
  rules. Every 30 minutes it sends the next step, books the Google Meet in a free slot, reminds, and proposes soft
  rejections for approval (Send rejection / Keep them / Send all). It never moves anyone past Selected for interview.
  Under "Wait for a reviewer", tick the AI interview reviewers (e.g. Kaiser, Dhaval, Atul): each submitted interview
  is assigned to one of them automatically. After the personal interview it emails an evaluation sheet to "Send it to",
  and when the interviewers recommend hiring, also to "If they recommend hiring, also send it to" (e.g. HR, final round).
- Interviewers by skill: wherever you pick interviewers, ✏️ next to a name sets their skills (Java, React…). Matching
  interviewers come first; the Autopilot picks the matching, least busy one per candidate ("Pick by skill").
- Opening dashboard: opening → 📊 Dashboard: the funnel (how far candidates got), who is waiting on whom, each
  candidate's step; click a name for their journey (every step with dates and scores).
- Daily hiring brief: menu → Hiring brief. Numbers, rates, pipeline per opening, interviews in the next three days and what
  needs a decision, from Grove's records. 🖨 Print / save as PDF to share it.
- Personal interview with the team: opening → Candidates → tick them → 🤝 Request personal interview → tick the
  interviewers, choose who schedules it (optional), an email template and the length → Send. Each candidate gets a link to
  give 2-3 time windows; the interviewers get the profiles; the candidates move to Selected for interview. Then menu →
  Interview requests → when a candidate has given times, pick one inside a window → Schedule Google Meet (invites everyone).
  Remind / Copy candidate's link / Cancel are there too.
- Imagineer in Tech (IIT MTech) internship: an opening with "Imagineer" in the title (or MTech + IIT in the JD) gets its
  own four high-bar AI interview sets and a hand-written two-hour hands-on exercise (dependable LLM extraction).
- Hands-on coding assignment: opening → 💻 Hands-on → Draft from the job description (edit it) → tick the interviewers →
  Email them to approve. They approve or ask for changes on the page in the email. On the call: choose the candidate →
  Create their link → share it; the candidate shares their screen, builds it with any AI tool and hands in their repo;
  then Score (rubric 1-5, notes, verdict), which goes into the team notes.
- From Coffee Chat to Google Meet: menu → AI interviews → Type: ☕ AI Coffee Chats only → Tick everyone scoring 70+
  → 🧠 Send AI Tech Interview (a 25-minute technical voice call). When they've taken it, Type: 🧠 AI Tech Interviews
  only → tick the best → ✅ Shortlist for Google Meet (moves them to Shortlisted). The funnel shows each step's count.
- See everyone who has taken an AI interview or AI call, across openings: menu → AI interviews. Filters for
  opening, type and date; summary numbers, score bands, reviewers' verdicts and ratings by area; click a name to
  hear the answers, read the transcripts and the AI's review.
- Share a candidate's AI interview with the team: opening → 🎥 AI interview → 🔗 Share next to the name (or on
  the review page) → Copy link, 💬 WhatsApp or ✉️ Email. Teammates sign in to open it; people without access can
  be added under Users as AI interview reviewers.
- Room for more AI interviews: any opening → 🎥 AI interview → Free space: pick the days (e.g. 7) → Free …
  → OK. Deletes videos of interviews finished before then in all openings; shortlisted candidates' videos are
  kept unless "include shortlisted" is ticked. Transcripts, scores and reviews stay.
- Free space from old tests and AI interviews: Tests → Status: Archived → Tick all shown → Clean up N
  ticked → OK (or open one → 🗑 Delete for good). It deletes them with every candidate's answers, scores,
  videos, reviews and verdicts; candidates stay. Only archived tests can be deleted this way.
- Delete a candidate's AI interview (e.g. a test run, or to start over): opening → 🎥 AI interview → tick
  them in the ranking (untick Only submitted to see everyone) → 🗑 Delete AI interview → OK. Answers,
  videos, review and verdicts go for good; the candidate stays and can be sent a new one.
- Intern openings (front end / Java, freshers) get four campus-style sets: 🎥 AI interview → Question set
  → Preview questions → Create (or All four sets). 90 minutes; projects, JS/React/Java basics, two coding
  problems, a small design question, AI tools, availability and stipend.
- Match scores: résumés are scored against the opening's description; add or edit it (Opening details)
  and everyone is scored again automatically.
- Senior Java openings get a hand-written set (Java 17, Spring Boot, MongoDB, Redis caching, JWT,
  testing and CI, airline booking): production scenarios, a code review and code-reading questions;
  under each answer, "Look for" shows what a strong answer covers.
- Send it to chosen people straight from the opening: Candidates tab → tick people (or Select this page)
  → 🎥 Send AI interview in the bar at the bottom → pick the set and days → Send. Without Gmail,
  untick Email and copy the links it lists. Someone not in the list? Type their email in "Also send to"
  (one per line); they're added to the opening and sent the interview.
- Ask first: select candidates → Email selected → template "AI interview: will you take it? (reply
  YES)" → Send. Send the interview (Tests → Send to candidates) to those who reply YES.
- Different papers for different candidates: on a senior Java opening, 🎥 AI interview → Question set
  → Set A, B, C, D or All four sets → Create. Mark each ready under Tests and send the one you want.
- A candidate couldn't finish (videos failed, time ran out): open the candidate → Tests → Let them
  finish → minutes. Their saved answers stay; send them the same link (Copy link).
- Space for videos: the AI interview tab shows how much is free and about how many more interviews fit.
  To free space, click "Free …: delete rejected candidates' videos" (transcripts and reviews stay).
- The score is advice: the AI never moves or rejects anyone.

## Messages
- Email or WhatsApp a candidate: open the candidate → Chat with candidate → write or pick a
  template → tick Email and/or WhatsApp → Send.
- Team chat about a candidate: open the candidate → Team chat.
- Messages in the menu shows conversations waiting for a reply.

## Background verification
- Open the candidate → Profile → Background verification → Request from candidate → tick the
  documents. The candidate uploads them on their candidate page. Aadhaar and PAN are visible only to
  Admins, Recruiters and Account Managers.

## Admin
- Users and roles: Users (Admins only). Add the person's @codewalnut.com email and roles; they sign
  in with Google. If Google sign-in is refused, the login page says which email was refused and why.
- Admin updates: summaries of submitted feedback and key stage changes (shortlisted, selected, offer
  accepted, joined).
- View as: see the app as a role, a client contact or a candidate (read-only).
- Audit log: who did what and when.
