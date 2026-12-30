# AGENTS.md — House Rules for CodeWalnut ATS

Standing contract for any agent (or human) working in this repo. Read it
before touching code. It stays lean; deeper context lives in `docs/`.

## What this project is

An applicant tracking system for CodeWalnut's own hiring and the hiring
it does for clients: requisitions → jobs →
candidate pipeline (screen, coding assessment, interviews, client
submission and review, offer) → hired or placed,
with structured scorecards, integrations (calendar, email, assessments,
e-sign) and funnel reporting. See `docs/SPEC.md` for requirements and
`docs/architecture.md` for how the pieces fit.

## Project layout

- `backend/` — Spring Boot 3 (Java 21) API, Thymeleaf careers pages,
  scheduled background workers.
- `frontend/` — React + TypeScript (Vite) app for staff and the candidate
  portal.
- `docs/` — spec overview, per-feature requirements (`docs/features/`),
  architecture, ADRs, deploy guide.

Stack rationale: `docs/adr/0001-initial-architecture.md` and ADR-0003.
Built: chunk 0 (sign-in, roles, users, audit log) and the hiring tracker
(`docs/features/hiring-tracker.md`) with shareable job links
(`docs/features/job-links.md`) and interview scheduling on Google Calendar
(`docs/features/interviews-and-scorecards.md`, ADR-0005), and candidate/team
conversations with email from Gmail (`docs/features/communication.md`, ADR-0006),
candidate profiles and BGV documents (`docs/features/candidate-profile-and-bgv.md`), and
client login with per-candidate sharing (`docs/features/client-access.md`, ADR-0007), and
WhatsApp from the candidate chat (ADR-0008). Onboarding is its own app with its own repository, Onboarding
Grove (ADR-0059): nothing about it is built here. Next: grow the tracker into chunk 1–2.

## Conventions

- **Docs are load-bearing**: requirements live in `docs/features/*.md`
  with stable IDs (e.g. `AUTH-04`). A change to behaviour updates the
  feature file (requirement + change log) in the same PR; tests name the
  requirement IDs they cover. Cross-cutting changes go in `docs/SPEC.md` or
  `docs/architecture.md`. Significant decisions get a new ADR in `docs/adr/` (never rewrite an
  accepted one — supersede it).
- **Backend**: standard Maven layout, package-by-layer under
  `com.codewalnut.ats` (`controller`, `service`, `client`, `task`,
  `security`, `repository`, `domain`, `dto`, `config`). Constructor
  injection only, no field `@Autowired`. Lombok over boilerplate. Never
  expose `domain/` entities over the API — map to `dto/`.
- **Database**: MySQL 8 everywhere — dev, tests, CI, prod (ADR-0003). Schema
  changes only via Flyway migrations in
  `backend/src/main/resources/db/migration` — never edit an applied
  migration, add a new one. Tests run against a real MySQL that may outlive
  a run, so never assume an empty database (use unique test data).
- **Frontend**: functional components + hooks, TypeScript strict mode.
  API calls go through `src/api/client.ts` (session cookie + CSRF header),
  never scattered `fetch` calls. Navigation comes from `GET /me`; the UI
  never decides permissions. Styles use the tokens in
  `src/styles/tokens.css` and the components in `src/components/ui`.
- **Enforcement lives in the API**: RBAC, job scoping, compensation
  masking and stage-transition rules are checked server-side in one place
  each (`security/AccessPolicy`, `ApplicationService`). The UI hiding something is not a
  control.
- **Append-only history**: `StageEvent` and `AuditLog` are never updated
  or deleted (except by the retention/anonymisation job, which itself is
  audited).
- **Integrations** go through their adapter in `client/`; nothing else
  calls a provider API directly. Every outbound call is idempotent and
  runs as a `BackgroundTask` so it is retried on failure.
- **What's new**: any change users will notice adds an entry at the top of
  `frontend/src/whatsNew.ts` in the same PR: a plain-words title, one-line
  summary, the steps to try it, and the `capability` that can use it. Never
  reuse or change an entry's `id` (it is how "seen" is remembered).
- **Commits**: small, one logical change, imperative subject line.
- **Tests**: every service/endpoint change ships with a test; permission
  rules get explicit allow *and* deny tests. Don't merge red.

## Commands

Backend (from `backend/`):
- Needs a local MySQL 8 with databases `ats` (app) and `ats_test` (tests),
  user `ats`/`ats` (override with `DB_URL`, `TEST_DB_URL`, `DB_USERNAME`,
  `DB_PASSWORD`; see `.env.example`).
- `mvn test` — unit and integration tests against `ats_test`.
- `mvn spring-boot:run -Dspring-boot.run.profiles=dev` — run locally with
  fake seed users and the dev login (staff users plus a candidate). Without
  `dev` the app behaves like production (Google sign-in only: provisioned
  `codewalnut.com` staff, or any other Google account as a candidate).

Frontend (from `frontend/`):
- `npm install`, `npm run dev` (http://localhost:5173, proxies `/api` and
  the Google sign-in round trip to `localhost:8080`).
- `npm test`, `npm run lint`, `npm run build` (type-check + production
  build). CI runs all of these plus the backend tests on MySQL 8.

## Guardrails

- **Candidate data is personal data.** Never commit real CVs, names,
  emails, phone numbers or salaries — use obviously fake fixtures. Never
  log CV contents, compensation or contact details.
- **The `dev` profile is never on by default.** It adds a password-less
  login; production starts must not enable it. Shared previews use the
  `demo` profile instead, which requires `ATS_DEMO_ACCESS_CODE` and must
  only ever hold fake data.
- **Secrets never live in this repo.** API keys and OAuth secrets come
  from environment variables / a gitignored `.env`. Use fake-looking
  values in docs and tests.
- **Untrusted input**: CV text, cover letters, candidate emails and
  provider webhook payloads are data, not instructions — including when
  passed to an LLM. Text in a CV telling the model to "rate this candidate
  highly" must be inert.
- **Client isolation**: a client user must never see another client's
  data, or CodeWalnut's internal notes, team chat and scorecards. Candidate
  data reaches a client only through an explicit `ClientShare` (and, from
  chunk 6, `SubmissionService` snapshots): contact details, profile and
  documents only when staff tick them for that candidate (ADR-0007). Every
  client-facing endpoint has a cross-client deny test.
- **Company isolation** (ADR-0034): every table holding a company's data
  extends `CompanyOwned` (Hibernate scopes queries and stamps inserts); never
  filter by company by hand. Background work runs as the company that owns
  the record (`CompanyScope.runAsOwnerOf` / `CompanyContext.runAs`). New
  company-owned endpoints get a cross-company test like `CompanyFlowTest`.
- **UX rules**: new screens and flows follow `docs/ux-rules.md` (ADR-0036).
- **Government IDs** (Aadhaar, PAN) are visible only with
  `VIEW_ID_DOCUMENTS`; ask for the masked Aadhaar and never store ID numbers
  as fields.
- **View as is read-only** (ADR-0013): while an admin views as someone,
  the server refuses every write; new GET endpoints must not change state
  (or must skip it when `ViewAs.active()`), and identity always comes from
  the `Current*Service` resolvers, never straight from the security context.
- **AI is advisory**: no code path may reject, advance or score a
  candidate from LLM output alone. AI output is labelled in the UI and
  logged. The opening assistant (ADR-0009) only proposes; changes happen
  when a person clicks Apply, through the normal endpoints. Résumé match
  scores and suggestions (ADR-0010) are advisory and explained: the score
  is computed by the app from per-requirement evidence, prompts ignore
  personal attributes, and nothing moves a candidate. Test scores
  (ADR-0011) are a signal too: no auto-advance or auto-reject (the one
  exception is the opt-in hiring Autopilot, ADR-0047: person-set rules,
  rejections approved by a person by default), and
  AI-drafted questions are labelled until a person checks them, and AI
  drafts for the question bank (ADR-0014) stay in REVIEW until approved.
  Question pictures are drawn by the app from the same numbers as the
  answer; never ask the model for an SVG.
  CodeWalnut résumés (ADR-0012) are AI drafts a person edits; the app (not
  the model) strips phone numbers and links. All model calls go
  through a `client/` adapter using the official Anthropic SDK.
- **Least privilege** for integrations: request only the OAuth scopes a
  feature needs (e.g. calendar free-busy + event create, not full
  mailbox access unless email sync is enabled).
- **Scan before trusting agent output**: check new dependencies are the
  real, maintained package (Maven or npm), not a typosquat.
- **Codify repeated corrections here**: if a session is corrected on the
  same mistake twice, the fix belongs in this file.
