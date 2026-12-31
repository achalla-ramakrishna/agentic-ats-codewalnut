# Candidates

| | |
| --- | --- |
| **ID prefix** | CAND |
| **Status** | Ready |
| **Chunk** | 2 (talent pool v1) |
| **Owner** | TBD |
| **Related** | [pipeline.md](pipeline.md), [ai-assistance.md](ai-assistance.md), [privacy-and-retention.md](privacy-and-retention.md) |
| **Last updated** | 2026-09-25 |

## Summary

One profile per person, reused across every job they apply to or are sourced
for. The profile holds contact details, CVs, links, experience and expectations,
and shows their full history across jobs and clients.

## Users

| Role | Uses this feature to |
| --- | --- |
| Recruiter | Add/source candidates, keep profiles current, search |
| Hiring Manager / Account Manager | Review candidates on their jobs |
| Interviewer | See the profile of candidates they interview (no contact details) |

## User stories

- **CAND-S1** As a Recruiter, I want to upload a CV and have the fields filled in
  so that adding a sourced candidate takes under a minute.
- **CAND-S2** As a Recruiter, I want to be warned when a candidate already exists
  so that we don't have two profiles for one person.
- **CAND-S3** As a Recruiter, I want to search past candidates by skill and
  experience so that I can fill new roles from people we already know.

## Requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| CAND-01 | Profile: name, email, phone, location, current company/title, total experience, skills, links (LinkedIn, GitHub, portfolio), current CTC, expected CTC, notice period, source, tags, owner recruiter. | MVP |
| CAND-02 | Multiple CV versions per candidate; latest is default; each application records which version was used. | MVP |
| CAND-03 | CV parsing (PDF/DOCX) pre-fills profile fields; every parsed field is editable and marked as parsed until confirmed. | MVP |
| CAND-04 | Duplicate detection on create, apply and import: exact email or phone match, or fuzzy name + current company match. Shows the existing profile and offers merge. | MVP |
| CAND-05 | Merge: combine two profiles, keeping all applications, documents and history; audited. | MVP |
| CAND-06 | Activity timeline on the profile: applications, stage moves, emails, interviews, submissions, notes — across all jobs. | MVP |
| CAND-07 | Private notes with @mentions of staff. | MVP |
| CAND-08 | Manually add a sourced candidate to one or more jobs. | MVP |
| CAND-09 | Search by name, email, skills and CV text (full-text), with filters for experience, location, notice period, tags. | MVP |
| CAND-10 | Contact details and CTC are hidden from roles not allowed to see them (e.g. Interviewers). | MVP |
| CAND-11 | Talent pool: candidates who opted in stay searchable after rejection; saved searches; bulk re-engagement email. | v1 |
| CAND-12 | Bulk import from spreadsheet (see [admin-and-settings.md](admin-and-settings.md)). | MVP |
| CAND-13 | **Will they join?** A highlighted box at the top of a candidate's page (`GET` / `PUT /applications/{id}/joining`; `joining_facts`, V80): can join from, notice period, current salary, expected salary, other offers, and good to know. It is kept for the person, whichever opening they are in. The hiring team writes it down (`MANAGE_JOBS`) in their own words. A part nobody wrote down shows what the candidate said elsewhere, and where and when: in the HR round (INT-51), else in their own form before the call (CAND-14), else in an AI interview (AINT-05), else in their job portal profile (PIPE-16); else it says *Not known yet*. Both salaries, and amounts in the other texts, are for people who hire or work with offers (`MANAGE_JOBS`, `MANAGE_OFFERS`, `APPROVE_OFFERS`); others who see candidates get the rest without them, and interviewers, reviewers, clients and agencies get none of it. It isn't in the Candidates list, a shared PDF, the daily updates or what Ask ATS reads. Saving it, and each time salaries are shown, is audited, without the amounts. | Done |
| CAND-14 | **The candidate answers before the call.** The page where they give their free times (PIPE-40; no sign-in) also asks: from which day they can join, their notice period, their salary now (optional), the salary they expect, other offers, and why they want to change and where they want to work (optional). `POST /public/interview-window/{token}/joining` keeps it on the request (`interview_request.joining_json`, V82). Each person is asked once, for whichever round comes first, and still after the time is booked. The email and its reminder say so. The answers show in *Will they join?* (CAND-13) with where and when they were said, and follow its rules: what the hiring team writes down counts first, and salaries are for the people who hire. They never come back to the page, to the interviewers or into the audit log, which says only that they were given. | Done |

## Business rules

- Email is unique per candidate; phone numbers are normalised to E.164.
- Viewing CTC is audited.

## Edge cases & failure states

- Parsing fails or is low-confidence → CV stored, fields left for manual entry,
  profile flagged "check details".
- Virus found in upload → file rejected and not stored.
- Merge conflict on a field → the Recruiter picks which value wins.

## Acceptance criteria

- **CAND-AC1** Given an application whose email matches an existing candidate,
  then no second profile is created and the application attaches to the
  existing one.
- **CAND-AC2** Given a phone match with a different email, then the Recruiter is
  shown a merge prompt.
- **CAND-AC3** Given an Interviewer opens an assigned candidate, then email,
  phone and CTC are not in the response.
- **CAND-AC4** Given a search for "React" with ≥ 100k candidates, then results
  return in < 500 ms (p95).

## Data

`Candidate`, `Document` (CVs, parsed JSON), `CandidateNote`.

## API (planned)

`GET/POST /candidates`, `GET/PATCH /candidates/{id}`,
`POST /candidates/{id}/documents`, `POST /candidates/{id}/merge`,
`GET /candidates/search`.

## Open questions

- [ ] Existing candidate data to migrate, and how many records?

## Change log

| Date | Change |
| --- | --- |
| 2026-09-25 | Created from SPEC.md |
| 2026-12-30 | CAND-13: "Will they join?" on a candidate's page |
| 2026-12-31 | CAND-14: candidates say when they can join and what they expect on the page where they give their free times |
