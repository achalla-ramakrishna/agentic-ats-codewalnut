# ADR-0035: Modules per company, roles per membership

- **Status**: accepted
- **Date**: 2026-12-12
- **Relates to**: ADR-0034, ADR-0033, docs/features/platform.md (PLAT)

## Context

Companies buy modules (Hire, Onboard, later Learn). A person can belong to more than one company, for example a
CodeWalnut person supporting a client, and hold different roles in each.

## Decision

- **Modules are switched on per company** (`company_module`). Each capability belongs to a module
  (`RolePermissions.moduleOf`): onboarding capabilities to Onboard, the rest of the product to Hire. Users and the
  audit log belong to no module, so every company has them.
- **A person's capabilities in a company** are their roles' capabilities there, limited to the company's modules,
  plus `MANAGE_PLATFORM` for platform admins. `Members.capabilitiesOf` is the one place this is worked out;
  `AccessPolicy` and `/me` both use it.
- **Roles live on the membership** (`company_member`, `company_member_role`), not on the user. `app_user_role` is
  gone; `AppUser.roles` is a transient copy of the current company's roles.
- **Company admins manage their own company's members.** Adding someone who already uses another company adds a
  membership; deactivating someone removes them from this company only.
- **Built-in roles only for now.** Company-defined roles (a named set of capabilities) come later.

## Alternatives considered

- **Roles on the user, the same in every company.** Rejected: a person can be an admin in one company and a task
  owner in another.
- **Modules decided by roles alone.** Rejected: a company that hasn't bought a module must not see it, whatever
  roles an admin hands out.

## Consequences

- The navigation shows only what a person can do in the current company; switching company changes it.
- Code that checks another user's capabilities (onboarding assignees, admin emails) loads them through `Members`,
  which fills in their roles in the current company.
