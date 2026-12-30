# Platform: companies, modules, members and roles

| | |
| --- | --- |
| **ID prefix** | PLAT |
| **Status** | In progress (first release) |
| **Chunk** | Platform foundation |
| **Owner** | TBD |
| **Related** | ADR-0034, ADR-0035, ADR-0036, ADR-0059, [auth-and-users.md](auth-and-users.md) |
| **Last updated** | 2026-12-30 |

## Summary

One platform with one module, Hire; onboarding is its own app (ADR-0059). Each customer is a company with its own data, Google domains, members
and roles; platform admins add companies and choose their modules. CodeWalnut is the first company.

## Users

- **Platform admin**: runs the platform (CodeWalnut as the vendor).
- **Company admin** (the Admin role): runs one company's users and roles.
- **Everyone else**: works in the company they chose, with the roles they hold there.

## User stories

- **PLAT-S1** As a platform admin, I want to add a company with its modules and first admin so that it can start
  without a new deployment.
- **PLAT-S2** As a company admin, I want to manage only my company's people and roles.
- **PLAT-S3** As someone who works for two companies, I want to switch between them.

## Requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| PLAT-01 | A platform admin lists companies with their modules, Google domains, active users and status. | MVP |
| PLAT-02 | A platform admin adds a company: name, short name, modules, Google domains and first admin (existing or new user). | MVP |
| PLAT-03 | A platform admin switches a company's modules on or off, edits its domains and suspends or reactivates it. The home company can't be suspended. | MVP |
| PLAT-04 | Every company-owned record is read and written only within its company; another company's record by id answers "not found". | MVP |
| PLAT-05 | A person's capabilities in a company are their roles there, limited to the company's modules. | MVP |
| PLAT-06 | A company admin lists, adds and changes their own company's members and roles; adding an existing user adds a membership. | MVP |
| PLAT-07 | A person in several companies sees a company switcher; the session starts in the company they last used. | MVP |
| PLAT-08 | Staff sign in with Google; an address in any company's Google domains is treated as staff. Only provisioned members (or platform admins) get in. | MVP |
| PLAT-09 | Members of a suspended company can't work in it. | MVP |
| PLAT-10 | Each company with Hire gets its own question bank with the built-in questions. | MVP |
| PLAT-11 | Quick on slow connections: browsers keep the app's built files (`/assets/**`, named by their content; `index.html` and every answer are still never kept), and text (lists, pages, scripts) is compressed; documents and videos are sent as they are. A built file name that isn't there is a 404. | Done |

## Business rules

- Short names are lower-case letters, digits and hyphens, unique on the platform; a Google domain belongs to one company.
- Outside a company's domains, a person can only be added as an AI interview reviewer (AINT-22).
- Every change to a company and every switch is in the company's audit log.

## Edge cases & failure states

- A platform admin in no company sees only the platform console.
- Someone removed from the company they were working in is moved to another of their companies on the next
  request, or signed out if they have none.
- Public pages and portals belong to the home company until they carry their own company (ADR-0034).

## Acceptance criteria

Covered by `CompanyFlowTest`: platform-only access, data and module separation, module switch-off, suspension,
two-company membership and switching.

## Change log

| Date | Change |
| --- | --- |
| 2026-12-30 | PLAT-02, PLAT-03: Hire is the only module; Onboard has no effect here and isn't shown (ADR-0059) |
| 2026-12-25 | PLAT-11: browsers keep the app's files, and answers are compressed |
| 2026-12-12 | First release: companies, modules, memberships, platform console, switcher (PLAT-01…PLAT-10). |
