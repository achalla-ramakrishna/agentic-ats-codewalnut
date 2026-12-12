# ADR-0034: One platform, many companies, one database

- **Status**: accepted
- **Date**: 2026-12-12
- **Relates to**: ADR-0002 (supersedes decision 1, "single-tenant"), ADR-0032, ADR-0033, ADR-0035,
  docs/features/platform.md (PLAT)

## Context

Hiring and onboarding are modules of one product. CodeWalnut is its first customer; other companies will follow.
Their data, users and roles must stay theirs, adding a company must be a setup step rather than a deployment,
and nobody at CodeWalnut should notice the change.

## Decision

- **One database for all companies, every row tagged with its company.** A `company` table; every company-owned
  table has `company_id` (`CompanyOwned` base class, Hibernate `@TenantId`). Hibernate adds the current company to
  every query and stamps it on every insert. A load by id of another company's row is refused in `@PostLoad` and
  answered as "not found", so a record's existence isn't revealed.
- **The current company comes from the HTTP session.** `CurrentUserService` chooses it from the person's
  memberships (the one they last used) and the company switcher changes it. A platform admin in no company works
  in `NONE` and sees no company data.
- **Requests without a company** (public job pages, booking links, the candidate and client portals) belong to
  the **home company** (`ats.platform.home-company-id`, CodeWalnut) until those pages carry their own company.
- **Background work runs unscoped (`ROOT`)** and acts for the company that owns the record it works on
  (`CompanyScope.runAsOwnerOf`). Saving a row without a company fails in tests (`ats.platform.strict-background`)
  and falls back to the home company, with a warning, in production.
- **Platform tables are not company-owned:** `company` (its modules and Google domains) and `app_user` (one Google
  identity across the platform). Memberships (`company_member`) are company-owned.
- **Platform admins** (`app_user.platform_admin`) run the platform: companies, their modules, domains and status,
  through the platform console. It is not a company role; company admins never get it.
- **CodeWalnut is migrated in place** (V34): one company with a fixed id, Hire and Onboard switched on, every
  existing row and user moved into it with the roles they hold; today's admins become platform admins.
- **Unique names and emails become unique per company** (client name, candidate email, built-in question key).
  Sign-in identities (staff, candidate accounts, client contacts) stay unique across the platform.

## Alternatives considered

- **A database or schema per company.** Rejected for now: one migration path, one connection pool and cross-company
  platform reporting are simpler, and the volumes are small. The `company_id` column keeps a later move of a large
  customer to its own database open.
- **Filtering in every repository method by hand.** Rejected: one forgotten `where` leaks data. Hibernate's tenant
  support filters every query, including joins and relations.

## Consequences

- Every new table that holds a company's data extends `CompanyOwned`; every new background job says which company
  it acts for. AGENTS.md records both.
- Public pages, portals and integrations that are single today (one WhatsApp number, one Gmail sender, one careers
  page) belong to the home company. Giving another company its own careers page, portal and integrations is the
  next step for companies that buy Hire.
- Each company with Hire gets its own question bank, loaded with the built-in questions when the module is switched
  on.
