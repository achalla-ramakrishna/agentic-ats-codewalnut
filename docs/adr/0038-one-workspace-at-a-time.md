# ADR-0038: One workspace at a time: ATS Grove and Onboarding Grove

- **Status**: replaced by ADR-0059
- **Date**: 2026-12-12
- **Relates to**: ADR-0033 (one sign-in for both modules), ADR-0035 (modules per company), ADR-0036 (AI-first UX rules)

## Context

ADR-0033 let one person work in both Hiring and Onboarding and showed both in one sidebar, under section headings.
In use this looked cluttered: a recruiter who is also an onboarding coordinator saw about twenty links from two
different jobs at once. The product owner asked for a clean choice of module after sign-in, with the two never mixed.

## Decision

1. **Two workspaces.** Hiring is shown as **ATS Grove** and Onboarding as **Onboarding Grove**. Admin and Platform
   screens belong to neither.
2. **Choose after sign-in.** Someone who has screens in both sees a full-screen chooser on `/` (no sidebar): one card
   per workspace with what it is for. Someone with only one workspace never sees it.
3. **Only that workspace in the sidebar.** The brand shows the workspace's name; the sidebar lists only its screens,
   then Admin screens under an "Admin" heading. Inside Onboarding Grove, labels drop the word "Onboarding"
   (Dashboard, Packets, My tasks, Templates, Handbook).
4. **Switching.** "Switch to …" sits under the company name. The choice is kept for the browser tab
   (sessionStorage) and cleared on sign-out.
5. **Links win.** Opening a link to a screen of the other workspace (for example a packet link in an email) opens
   that workspace. Admin screens and What's new don't need a choice.
6. **Frontend only.** Permissions are unchanged: the server still decides which screens a person has (`GET /me`),
   and every API call is still checked. The workspace only decides what is shown.

## Consequences

- A person with both workspaces needs one extra click after signing in; in return each screen is about one job.
- A third module later adds a third card and a third value of `Workspace`, with no change to permissions.
- The section headings from ADR-0033 are gone, except "Admin".
