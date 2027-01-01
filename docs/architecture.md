# Architecture

Nothing is built yet; this is the target shape. Stack choice and
alternatives are recorded in `docs/adr/0001-initial-architecture.md`.

## Repo overview

```
agentic-ats-codewalnut/
  backend/   Spring Boot 3 (Java 21) API + server-rendered careers pages
  frontend/  React + TypeScript (Vite) app for staff and candidate portal
    src/api/          HTTP client (session + CSRF) and typed endpoint wrappers
    src/auth/         AuthContext: loads GET /me, sign-in state
    src/components/   AppShell (server-driven navigation) + ui/ design system
    src/pages/        one component per screen
    src/styles/       design tokens (light/dark) and globals
  docs/      spec, feature requirements, architecture, ADRs
```

Sign-in: the SPA calls `GET /api/v1/auth/session` to learn whether the
visitor is signed out, staff or a candidate, then loads `GET /api/v1/me`
(staff) or `GET /api/v1/candidate/me`. Google sign-in is a full-page redirect
to `/oauth2/authorization/google`, handled by Spring Security;
`SignInService` routes staff-domain emails to a provisioned `AppUser` and
every other verified Google account to a `CandidateAccount`, then creates a
server-side session (HTTP-only `SESSION` cookie) carrying `ROLE_STAFF` or
`ROLE_CANDIDATE`. Sessions are kept in MySQL (Spring Session JDBC, `SPRING_SESSION*` tables, V32), so a
deploy or restart doesn't sign anyone out; session attributes must be `Serializable`. CSRF uses the
`XSRF-TOKEN` cookie echoed as `X-XSRF-TOKEN`.

Interviews: a recruiter connects their own Google Calendar through a second
OAuth client registration (`google-calendar`, scope `calendar.events`,
callback `/oauth2/callback/google-calendar`); the token stays in their
session. `client/GoogleCalendarClient` creates the event with a Meet link and
`sendUpdates=all`, so Google emails the invite (ADR-0005). The dev and demo
profiles use `FakeCalendarClient`.

Messages: per-application conversations (`message` table, append-only) on
two channels, `CANDIDATE` (staff ↔ candidate) and `TEAM` (internal). Staff can
also email a candidate message through `client/GmailClient` (scope
`gmail.send`, same Google connection as the calendar, ADR-0006); dev and demo
use `FakeMailClient`.

Workflow view (ADR-0022): `WorkflowService` builds one row per application from
`application_event`, `message`, `assessment_invite`, `interview`,
`interview_feedback`, `client_share` and `document_request` (batched by
application ids), works out the last contact, unanswered candidate messages and
a rule-based next step, and merges events and messages into a per-candidate
timeline. Calls outside the app are `CONTACT_LOGGED` events.

Scout, the AI agent (ADR-0021, ADR-0061; "Ask" in the code): `AskService` exposes read-only tools (openings, candidates,
one candidate in full, opening profiles, interviews, tests, recent activity) that
call `TrackerService`, `InterviewService`, `InterviewFeedbackService`,
`AssessmentInviteService` and `ResumeIntelligenceService` as the asking user, so
permissions are the screens' own. `client/ClaudeAskClient` runs the tool-use loop
(Anthropic Java SDK, cached system prompt with `resources/assistant/ats-guide.md`,
up to 10 rounds); dev and demo use `RuleBasedAskClient`. Chats are stored per
user in `ask_conversation` (V22), questions and answers only. Actions (ADR-0023):
the `propose_actions` tool goes to `AskActionService`, which validates and stores
proposals with the answer; `POST /ask/conversations/{id}/actions/{actionId}` runs
one through the normal service as the clicking user. Every lookup's result goes
through `PayWords`, so pay never reaches the model (ASK-10). An action runs in a
transaction of its own, so a failed one leaves only its reason on the card.
`ScoutInChat` answers in the team chat about a candidate (ASK-13): a `message`
by `SCOUT` with the id of the asker's own conversation, which holds the cards.

Candidates (ADR-0058): `CandidateSearchService` finds people and `Happening` puts
where they are in one line, both from the records `OpeningDashboardService` loads
for the hiring steps. `HiringProcess` holds the order, pass marks and time limits of
the one hiring process (ADR-0062), and `ScoutPlan` what Scout does next with each
candidate where it runs it; `AutopilotEngine` does it. `CandidateShareService` makes the PDFs (`CandidateSheets`)
and emails them to colleagues; a shared answer is a copy in `shared_answer` (V78).
`DayProgressService` makes the table of the day; `UpdateWords` has the words and colours of a status, for the table and the emails (PIPE-69).
`DailyUpdateService` makes the daily updates by email from it (PIPE-68, ADR-0060): readers in
`update_recipient`, what was written and sent in `daily_update`, and a candidate's agency in `candidate.agency_id` (V79).
`JoiningService` keeps what a person said about joining us in `joining_facts` (V80, CAND-13), and decides who sees the pay in it.
The candidate's own answers before the call are on `interview_request` (V82, CAND-14); only `JoiningService` reads them.
`BestFirst` is the order of PIPE-75: match, projects, joining. `AtAGlance` puts together what each row of the table says about somebody: steps with scores, why they suit, what to know, when they can join (PIPE-74).

AI assistant (ADR-0009): `AssistantService` sends the opening's candidate
names and stages plus the recruiter's instruction to Claude through
`client/ClaudeAssistantClient` (official Anthropic Java SDK, structured
output), validates the proposed actions and returns them for review; the
UI applies them through the normal stage and note endpoints.

Résumé intelligence (ADR-0010): `ResumeIntelligenceService` stores bulk
uploads as `resume_intake` rows and hands them to `AiWorkQueue` (a small
thread pool, run after commit; inline in tests). `ResumeProcessor` does the
short database steps (match or add the person, attach the résumé, save the
`candidate_insight`) around the slow `client/ClaudeResumeAnalyzer` call
(PDF as a document block, .docx as text, structured `ResumeInsight`). A
`ResumeAddedEvent` from job-link, recruiter and candidate uploads triggers a
reading after commit. Match % and suggestions are computed in the service;
the assistant receives compact profiles from the readings to answer
questions. Dev and demo use the offline `KeywordResumeAnalyzer`.

Tests (ADR-0011): `AssessmentService` manages the library and asks
`client/ClaudeAssessmentDrafter` for question drafts (dev/demo:
`SampleAssessmentDrafter`). `AssessmentInviteService` sends a test through
`MessageService.post` (chat + optional email/WhatsApp), serves questions to
the candidate without answers, enforces the timer and scores on submit or
when an overdue invite is next read. A scored invite stays a "new result"
(`reviewed_at` null) until a test manager opens its answers or marks it seen;
scoring also writes a note to the candidate's team chat.

Question bank (ADR-0014): `bank/AptitudeBank` generates the built-in
aptitude questions with `bank/Svg` pictures; `QuestionBankService` loads them
at start-up, serves the bank, drafts more through `AssessmentDrafter` (held
for review) and builds papers by copying questions into a draft assessment.
Technical banks (ADR-0015): `bank/TechBank` parses the hand-written
`resources/bank/tech/*.txt` files (Java, Python, JavaScript, React, Angular,
SQL, CS fundamentals, System design, Node.js, QA automation, DevOps, Data
analytics, Web/APIs & tools) into the same seeds; `bank/Roles` turns a role and level into a
cross-area paper, banded FUNDAMENTALS / PRACTICAL / ADVANCED, with
keys hashed from content so edited questions replace old ones on load.
Intern track tests (ADR-0025): `Roles.seIntern` builds the Java, Python and
MERN intern papers; `service/TechBackground` reads a candidate's stack from
their résumé reading for `GET /jobs/{id}/backgrounds`, used by Send to
candidates to pre-select the matching people.

Naukri imports (ADR-0026): `naukri/SpreadsheetReader` reads the first sheet of
an .xlsx (zip + XML, through the central directory) or a .csv; `naukri/NaukriSheet`
maps headings to `NaukriProfile` (job-related columns only); `NaukriImportService`
scores every row with `naukri/RuleRanker` and, when `client/ProfileRanker` is
Claude, re-scores them with the AI in parallel batches. Nothing is stored until
`POST /jobs/{id}/naukri/import` adds the chosen rows through `TrackerService`.

Interview self-booking (ADR-0028): `BookingService` keeps an opening's `interview_slot`s and each
application's `booking_link`; the public `/api/v1/public/booking/{token}` endpoints serve the
candidate's page (`pages/BookingPage`) and book atomically; *send invites* calls
`InterviewService.schedule` for each booked slot (Google Calendar + Meet). `WorkflowService` adds the
booking to rows and the *send the invite* next step.

AI interviews (ADR-0030): an `assessment` of category INTERVIEW whose questions carry a phase
(`section`) and may be `VIDEO` (with `max_seconds`) or `WRITTEN`. `AiInterviewService` drafts one for an
opening through `client/InterviewAgent` (`ClaudeInterviewAgent` with a key, `BuiltInInterviewAgent`
otherwise) plus bank multiple choice; stores recordings via `VideoStorage` on disk (`ATS_MEDIA_DIR`, a
Railway volume) with `interview_video` rows (V28), the transcript in the invite's answers; on submit
`AssessmentInviteService` marks the review PENDING and `AiInterviewReviewer` runs the agent after commit
(retried by `AiInterviewSweeper`); `InterviewReviews` stores the review and works out the 0–100 score.
`GET /jobs/{id}/ai-interviews` ranks an opening's candidates. Senior/lead Java openings use the
hand-written set in `bank/InterviewSets`; a question's `explanation` holds what a strong answer covers
and is passed to the review as `<expected>`. People then give a verdict (`AiReviewService`, `ai_interview_verdict`,
V30): the *AI interview reviewer* role (`REVIEW_AI_INTERVIEWS`) sees only `/ai-reviews` — the answers, videos and
review of completed interviews — and its select / hold / don't progress shows in the ranking and the team notes.

Coding questions (ADR-0016): `client/CodeRunner` sends candidate code to a
self-hosted Judge0 (`Judge0CodeRunner`; `DisabledCodeRunner` when
`ATS_CODE_RUNNER_URL` is unset). `CodeRunService` runs samples while a test is
open and grades submitted code after commit (a `CodeGradingRequested` event, a
small worker pool, a one-minute retry sweep in `CodeGradingSweeper`);
`AssessmentInviteService` holds the grading state and final score. Built-in
problems load from `resources/bank/coding/*.yml` (`bank/CodingBank`).

Interview questions (INT-21): `InterviewGuideService` loads
`resources/interview/guide.yml` once and serves it at `GET /api/v1/interview-guide`
to staff with VIEW_INTERVIEWS only.

Interview feedback (ADR-0017): `InterviewFeedbackService` stores one
`interview_feedback` row per interview and author. The panel is the organiser
plus the listed interviewers; panel members see others' feedback only after
giving theirs; staff with VIEW_CANDIDATES see it all; interviewers without it
get "not found" for interviews they weren't on. Endpoints live on
`InterviewController`. For an in person or HR round (ADR-0048) `InterviewPanels`
decides who owes feedback: the interviewers, not whoever arranged it.
`FeedbackAskService` emails them the form's link, from the page or the Autopilot.
`FeedbackAreas` takes what to rate from the opening.

Interviewer's screen (ADR-0049): `InterviewPackService` gathers what earlier
rounds produced for one interview, `InterviewBriefingService` emails its link to
the interviewers when it's booked, `AiReviewAccess` lets them open the AI review
and `SalaryMentions` takes pay out of what they are sent.

Hiring flow (ADR-0050): `OpeningDashboardService` works out each candidate's
steps from the tests, assignments, interviews, feedback and offer on record (it
stores nothing), for the candidate's page, the Candidates list and an opening's
Progress tab. `HrRounds` says who the interviewers accepted, which is all HR
sees. `OfferService` owns the `offer` table (V69): HR writes and sends,
Finance approves; pay is only in `OfferView`. `HomeService` gathers what waits
for one person from those services, so Home never shows more than their pages.
`NavigationService` gives each screen a parent or a place in the menu.

Keeping up with Google (ADR-0053): `HiringSync` checks the connected account when
someone opens the app and every hour of the working day, and keeps each check in
`hiring_check` (V73). `AutopilotInbox` reads the emails and gives assignments and
hand-ins to `EmailedCoding`, `CalendarInterviews` keeps the calendar's interviews,
and `MeetRecords` says who joined a call. `CandidateMatch` finds whose they are by
email address. They record what happened and leave results to people.

AI code reviews (ADR-0054, ADR-0056): `CodeReviewService` keeps every finished
`code_review` (V75, V77) of a `take_home` as a version, checks what the AI says and
adds up the points of `bank/CodeReviewGuide`; `CodeReviewRunner` does the slow part
after the commit, two at a time, and starts again what a restart interrupted: the
review, then the independent check of its sheet.
`client/GitHubCode` reads a public repository into memory, `client/ClaudeCodeReviewer`
asks for the sheet, `ScoreSheetRenderer` prints it. Dev, demo and tests use made-up
code and an example sheet.

Admin updates (ADR-0018): `InterviewFeedbackService` (first submission) and
`TrackerService.moveStage` (key stages only) call `AdminUpdateService`, which
saves an `admin_update` row in the same transaction and publishes an event. An
after-commit listener, still on the request thread so the actor's Google token
is available, emails the other active admins through `MailClient` and records
the outcome in a new transaction. `GET /api/v1/admin-updates` needs
VIEW_ADMIN_UPDATES (admins only).

One candidate, many openings (PIPE-13, PIPE-14): a `Candidate` owns the profile,
résumés and documents; each `Application` joins it to one `JobOpening` with its
own stage, notes, tests and interviews. `TrackerService.addToOpening` creates a
second application for the same candidate and notes the link on both.

Interview kits (ADR-0019): `InterviewKitService` reads a job's title and
description with keyword rules (skills, must-have vs nice-to-have, years and
seniority words), matches a role from `bank/Roles`, and assembles the kit from
the role test preset, `InterviewGuideService` questions, `CodingBank` problems
and the feedback competencies. The result is stored as JSON in `interview_kit`
(one per job) with a hash of the text it came from, so a changed description
shows as out of date. `InterviewFeedbackService` adds the kit's must-haves to
the feedback form.

Live coding rooms (ADR-0020): `CodingRoomService` keeps one `coding_room` per
interview with a private token, the current problem (a `CodingBank` problem or
one the interviewer typed, as a `CodingSpec`), the candidate's latest code,
the last run and earlier problems. The candidate page saves code with PUT and
runs it through `CodeRunService.runOnSamples` (Judge0); the staff panel polls
the room every two seconds. The candidate endpoints resolve the room by token
and answer 404 unless the signed-in candidate's email is the application's.

View as (ADR-0013): a session attribute makes the `Current*Service`
resolvers return a candidate, client contact or role-limited copy of the
admin; `ViewAsReadOnlyFilter` refuses API writes while it is set.

CodeWalnut résumés (ADR-0012): `CodeWalnutResumeService` asks
`client/ClaudeResumeWriter` (dev/demo: `PlainResumeWriter`) for a
`BrandedResume`, strips phones and links, stores it per application, and
`BrandedResumeRenderer` renders it to PDF (openhtmltopdf, fonts and logo
from `resources/branding/`) or Word; saving stores the PDF as a
`CODEWALNUT_RESUME` document.

WhatsApp (ADR-0008): staff messages to a candidate can also go by WhatsApp —
a `wa.me` click-to-chat link by default, or `client/WhatsAppCloudClient`
(Meta Cloud API) when configured. Replies and receipts come in on
`/webhooks/whatsapp` (HMAC-signed, idempotent) via `WhatsAppInboundService`.

Client access (ADR-0007): `SignInService` routes an active `ClientContact`
to a `CLIENT` session (`CurrentClientService`, `/api/v1/client/**`). Candidate
data reaches a client only through a `ClientShare` (one per application:
contact details, profile and chosen document versions, revocable); the
client portal reads only active shares of the contact's own client.
Background-verification documents (`DocumentKind` Aadhaar, PAN, degree,
photo) live with résumés; government IDs need `VIEW_ID_DOCUMENTS`.

## Shape

```
                 ┌──────────────────────────┐
 Recruiters,     │  React SPA (frontend/)    │──┐
 HMs, panel ───▶ │  staff UI + cand. portal  │  │  /api/v1
                 └──────────────────────────┘  │
                                               ▼
 Client reviewers ── review page (magic link) ─┐
                                               │
 Candidates ── careers page (Thymeleaf) ──▶ ┌────────────────────┐    ┌──────────┐
                                            │  Spring Boot app    │──▶│  MySQL    │
 Providers ── /webhooks/{provider} ───────▶ │  (backend/)         │    │  (+ task  │
 (assessment, e-sign, email)                │                     │◀──│  table)   │
                                            │  @Scheduled workers │    └──────────┘
                                            └─────────┬──────────┘
                                                      ▼
                                   Object storage (CVs, offers) · Google Calendar/Gmail
                                   · assessment provider · e-sign · LLM · Slack · HRMS
```

## Module boundaries (backend)

```
com.codewalnut.ats
  controller/   REST endpoints (/api/v1) + Thymeleaf careers controllers.
                No business logic — delegate to service/.
  service/      Business rules, one group per ATS module (below).
  client/       Outbound clients to external providers. Nothing else calls
                a provider API directly.
  task/         Outbox BackgroundTask table + @Scheduled workers (email, reminders,
                parsing, provider calls, retention).
  security/     Spring Security config, Google OAuth2 login, magic links
                (candidates, client reviewers), RBAC policy (AccessPolicy).
  repository/   Spring Data JPA repositories.
  domain/       JPA entities.
  dto/          Request/response shapes — never expose domain/ entities
                over the API.
  config/       Spring configuration (datasource, HTTP clients, CORS, storage).
```

`controller` → `service` → (`client` | `repository` | enqueue a `task`).
`client` and `repository` never call back up into `service`. `domain` has
no dependency on any other package.

| Service group | Owns | Notes |
| --- | --- | --- |
| `ClientService` | Client, ClientContact, per-client templates, commercial terms | |
| `RequisitionService` | Requisition, approvals | |
| `JobService` | Job, PipelineStage, HiringTeam, templates | |
| `CandidateService` | Candidate, Document, dedupe/merge, parsing | |
| `ApplicationService` | Application, StageEvent, stage-move rules | The only place stage transitions are validated |
| `InterviewService` | Interview, Scorecard, scheduling | |
| `AssessmentService` | Assessment, provider adapters | |
| `SubmissionService` | Submission, snapshot, AM approval, duplicate-submission guard, client review links | Only path by which candidate data reaches a client |
| `OfferService` | Offer, OfferApproval, e-sign, client-offer tracking | |
| `PlacementService` | Placement, guarantee period, invoicing export | v1 |
| `MessagingService` | Message, templates, email | |
| `ReportService` | Read-only aggregates over StageEvent etc. | |
| `AuditService` | AuditLog (append-only) | |
| `LlmService` | CV parsing, JD drafting, feedback summaries | Logs every call; never makes a decision |

RBAC, job scoping and client scoping are checked through one
`AccessPolicy` in `security/`, called from services — not re-implemented
per controller. Client Reviewer principals carry a single `client_id` and
may read only `Submission` snapshots for that client; they never load
`Candidate`, internal `Scorecard`s or notes directly (ADR-0002).

## Core data model

UUID primary keys (`BINARY(16)` on MySQL). Semi-structured fields are
MySQL `JSON` columns.

**Companies (ADR-0034, ADR-0035).** One database serves every company on the
platform. `company` (with `company_module` and `company_domain`) and
`app_user` are platform tables; every other table is company-owned: it has
`company_id`, extends `CompanyOwned`, and Hibernate's `@TenantId` limits each
query to the company chosen in the session (`CompanyContext`,
`CompanyTenantResolver`). Roles live on `company_member` /
`company_member_role`; `Members.capabilitiesOf` combines them with the
company's modules.

| Entity | Key fields | Notes |
| --- | --- | --- |
| Client | name, industry, account_manager_id, confidential_default, default_pipeline_template_id, submission_guard_months, status | |
| ClientContact | client_id, name, email, role, can_review | Becomes a Client Reviewer principal via magic link |
| Requisition | hiring_type, client_id (nullable), project, role, level, headcount, budget_min/max, bill_rate, target_date, status, requested_by | hiring_type: internal / client_deployed / direct_placement |
| Job | requisition_id, client_id (nullable), hiring_type, confidential, public_employer_label, title, jd, skills, location, work_mode, status, pipeline_template_id | draft / open / on_hold / closed |
| PipelineStage | job_id, name, position, type, sla_hours | `type` drives automation |
| Candidate | name, email (unique), phone, links, current_ctc, expected_ctc, notice_days, source, tags, consent_at | FULLTEXT on name/skills |
| Application | candidate_id, job_id, stage_id, status, owner_id, applied_at, rejected_reason | active / rejected / withdrawn / hired |
| StageEvent | application_id, from_stage, to_stage, actor_id, reason, at | Append-only |
| Interview | application_id, stage_id, start_at, end_at, meeting_url, status | Panel via join table |
| Scorecard | interview_id, interviewer_id, ratings (JSON), recommendation, notes, submitted_at | |
| Assessment | application_id, provider, external_id, score, max_score, report_url, status | |
| Offer | application_id, ctc_breakdown (JSON), joining_date, expires_at, status, signed_doc_id | |
| OfferApproval | offer_id, approver_id, decision, at | |
| Submission | application_id, client_id, submitted_by, approved_by, snapshot (JSON), cv_document_id, shown_rate (v1), status, client_decision, client_reason, sent_at, decided_at | Immutable snapshot of what the client saw |
| ClientReviewLink | client_contact_id, submission_ids, token_hash, expires_at, revoked_at | Single-client, expiring, revocable |
| ClientFeedback | submission_id, client_contact_id, round, decision, notes, at | Client-side feedback, separate from internal Scorecards |
| Placement | application_id, client_id, start_date, guarantee_end, replacement_of, status | v1 |
| Document | owner_type, owner_id, kind, storage_key, parsed (JSON) | Private bucket; FULLTEXT on parsed text |
| Message | candidate_id, channel, direction, subject, body, thread_id, sent_at | |
| AppUser | email, name, role, google_subject | |
| AuditLog | actor_id, entity, entity_id, action, diff (JSON), at | Append-only |
| BackgroundTask | type, payload (JSON), status, attempts, run_after, idempotency_key | Polled by workers |

## REST surface (`/api/v1`)

- `/clients`, `/clients/{id}/contacts`
- `/requisitions`, `/jobs`, `/jobs/{id}/pipeline`
- `/submissions`, `/submissions/{id}/approve`, `/submissions/{id}/send`
- `/candidates`, `/candidates/{id}/documents`, `/applications`, `/applications/{id}/move`
- `/interviews`, `/scorecards`, `/assessments`, `/offers`, `/offers/{id}/approve`
- `/reports/funnel`, `/reports/time-to-hire`
- `/public/apply` — unauthenticated, rate-limited (careers pages post here)
- `/review/{token}` — client review page + feedback, scoped to the link's client and submissions
- `/webhooks/{provider}` — signature-verified, idempotent

## Integrations

| Integration | Purpose | Phase |
| --- | --- | --- |
| Google Calendar / Microsoft 365 | Free-busy, invites, Meet/Teams links | MVP |
| Gmail / Outlook (or SES / SendGrid) | Outbound + two-way thread sync | MVP |
| Coding-test provider (HackerRank / Codility / HackerEarth) | Invites, scores, reports | MVP |
| E-sign (DocuSign / Zoho Sign / Leegality) | Offer signing | MVP |
| Slack | Notifications | v1 |
| LinkedIn, Naukri, Indeed | Posting + applicant import | v1 |
| HRMS (Keka / Darwinbox / Zoho People) | Hired hand-off | v1 |
