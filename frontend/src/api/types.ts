export type Role =
  | 'ADMIN'
  | 'RECRUITER'
  | 'HIRING_MANAGER'
  | 'ACCOUNT_MANAGER'
  | 'INTERVIEWER'
  | 'APPROVER'
  | 'AI_INTERVIEW_REVIEWER'
  | 'HR'
  | 'ONBOARDING_COORDINATOR'
  | 'ONBOARDING_TASK_OWNER'
  | 'ONBOARDING_MENTOR'

export const ROLE_LABELS: Record<Role, string> = {
  ADMIN: 'Admin',
  RECRUITER: 'Recruiter',
  HIRING_MANAGER: 'Hiring Manager',
  ACCOUNT_MANAGER: 'Account Manager',
  INTERVIEWER: 'Interviewer',
  APPROVER: 'Finance',
  AI_INTERVIEW_REVIEWER: 'Reviewer',
  HR: 'HR',
  ONBOARDING_COORDINATOR: 'Onboarding coordinator',
  ONBOARDING_TASK_OWNER: 'Onboarding task owner',
  ONBOARDING_MENTOR: 'Onboarding mentor',
}

export const ALL_ROLES = Object.keys(ROLE_LABELS) as Role[]

export type NavModule = 'HIRING' | 'ONBOARDING' | 'ADMIN' | 'PLATFORM'

export const NAV_MODULE_LABELS: Record<NavModule, string> = {
  HIRING: 'Hiring',
  ONBOARDING: 'Onboarding',
  ADMIN: 'Admin',
  PLATFORM: 'Platform',
}

export interface NavItem {
  key: string
  label: string
  path: string
  /** Which module the entry belongs to (ADR-0033). */
  module?: NavModule
  /** The screen it is opened from; not in the menu then (ADR-0050). */
  parent?: string | null
}

/** Roles grouped by module, for the Users page. */
export const ROLE_GROUPS: { label: string; roles: Role[] }[] = [
  { label: 'Admin (whole company)', roles: ['ADMIN'] },
  {
    label: 'Hiring',
    roles: ['RECRUITER', 'HIRING_MANAGER', 'ACCOUNT_MANAGER', 'INTERVIEWER', 'AI_INTERVIEW_REVIEWER', 'HR', 'APPROVER'],
  },
  { label: 'Onboarding', roles: ['ONBOARDING_COORDINATOR', 'ONBOARDING_TASK_OWNER', 'ONBOARDING_MENTOR'] },
]

export type ProductModule = 'HIRE' | 'ONBOARD'

export const PRODUCT_MODULE_LABELS: Record<ProductModule, string> = { HIRE: 'Hire', ONBOARD: 'Onboard' }

/** The company a person is working in (ADR-0034). */
export interface CurrentCompany {
  id: string
  name: string
  slug: string
  modules: ProductModule[]
}

export interface CompanyOption {
  id: string
  name: string
}

export interface Me {
  id: string
  email: string
  name: string | null
  roles: Role[]
  capabilities: string[]
  navigation: NavItem[]
  /** Null for a platform admin who belongs to no company. */
  company?: CurrentCompany | null
  /** Companies they can switch to. */
  companies?: CompanyOption[]
}

export interface AuthConfig {
  googleEnabled: boolean
  googleRedirectUri: string | null
  devLoginEnabled: boolean
  accessCodeRequired: boolean
  devUsers: { email: string; label: string }[]
  /** Why this browser's last Google sign-in was refused (shown once). */
  signInRefused?: { email: string | null; reason: 'NOT_PROVISIONED' | 'DEACTIVATED' | 'ACCOUNT_MISMATCH' | 'UNVERIFIED' | 'OTHER' } | null
}

export interface User {
  id: string
  email: string
  name: string | null
  roles: Role[]
  active: boolean
  lastLoginAt: string | null
  createdAt: string
  /** Copied on every email to interviewers (INT-58). */
  interviewCopies?: boolean
}

export interface AuditEntry {
  id: string
  createdAt: string
  actorEmail: string | null
  action: string
  entityType: string | null
  entityId: string | null
  details: string | null
}

export interface Page<T> {
  items: T[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

export type SessionType = 'STAFF' | 'CANDIDATE' | 'CLIENT'

/** Set while an admin views the app as someone else (ADR-0013). */
export interface ViewAsInfo {
  kind: 'CANDIDATE' | 'CLIENT' | 'ROLE'
  label: string
  expiresAt: string
}

export interface Session {
  type: SessionType | null
  viewAs?: ViewAsInfo | null
}

export interface CandidateMe {
  id: string
  email: string
  name: string | null
}
