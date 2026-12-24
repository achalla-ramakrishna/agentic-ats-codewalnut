package com.codewalnut.ats.security;

/**
 * Coarse, role-derived permissions. Row-level rules (own jobs, own clients, assigned
 * interviews) are layered on top by {@link AccessPolicy} as each module arrives.
 */
public enum Capability {
    VIEW_DASHBOARD,
    VIEW_JOBS,
    MANAGE_JOBS,
    VIEW_CANDIDATES,
    /** Message and email candidates; take part in team chat. */
    MESSAGE_CANDIDATES,
    /** See and upload government ID documents (Aadhaar, PAN). */
    VIEW_ID_DOCUMENTS,
    /** Choose what a client sees about a candidate. */
    SHARE_WITH_CLIENTS,
    VIEW_CLIENTS,
    MANAGE_CLIENTS,
    VIEW_INTERVIEWS,
    /** Reviewer: check completed AI interviews and coding pull requests, without meeting the candidate (AINT-21, ASMT-54). */
    REVIEW_AI_INTERVIEWS,
    /** Book and hold HR rounds for candidates the interviewers accepted, without seeing the candidate list (INT-51). */
    RUN_HR_ROUNDS,
    /** HR: write, send and close offers, and see their pay (OFR-10, OFR-14). */
    MANAGE_OFFERS,
    /** Finance: approve every offer or send it back; sees the pay in it (OFR-11, OFR-14). */
    APPROVE_OFFERS,
    VIEW_REPORTS,
    MANAGE_USERS,
    VIEW_AUDIT_LOG,
    /** Candidate summaries when feedback comes in or a key stage is reached (admins only). */
    VIEW_ADMIN_UPDATES,
    /** Onboarding: templates, packets and assigning their tasks (ONB-01…ONB-07). */
    MANAGE_ONBOARDING,
    /** Onboarding: see and work the tasks assigned to you; only holders can be assigned tasks (ONB-08). */
    WORK_ONBOARDING_TASKS,
    /**
     * Onboarding approvals as the super admin: set task types' approval rules, approve any task, sign a packet off
     * for Day 1 (ONB-18, ONB-20, ONB-22). Company admins only.
     */
    SIGN_OFF_ONBOARDING,
    /**
     * Onboarding mentor (ONB-35): can be named a new hire's mentor and then runs their induction: schedules the
     * sessions, uploads materials, reviews quizzes and exercises. Sees their new hires under "My new hires".
     */
    MENTOR_NEW_HIRES,
    /** The platform itself: companies, their modules and domains. Platform admins only, never a company role (ADR-0034). */
    MANAGE_PLATFORM
}
