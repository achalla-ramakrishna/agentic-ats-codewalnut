package com.codewalnut.ats.domain;

/** Staff roles. Client reviewers and candidates are external and are not AppUsers. */
public enum Role {
    ADMIN("Admin"),
    RECRUITER("Recruiter"),
    HIRING_MANAGER("Hiring Manager"),
    ACCOUNT_MANAGER("Account Manager"),
    INTERVIEWER("Interviewer"),
    /** Finance: approves every offer before HR sends it (OFR-11). Named APPROVER before offers were built. */
    APPROVER("Finance"),
    /** Checks AI interviews and coding pull requests; never meets the candidate, unlike an interviewer (AINT-21, ASMT-54). */
    AI_INTERVIEW_REVIEWER("Reviewer"),
    /** Holds the HR round and makes the offer; doesn't see the candidate list (INT-51, OFR-10). */
    HR("HR"),
    /** Onboarding Grove's roles. Not given here any more (ADR-0053); kept so accounts that have them still load. */
    ONBOARDING_COORDINATOR("Onboarding coordinator"),
    ONBOARDING_TASK_OWNER("Onboarding task owner"),
    ONBOARDING_MENTOR("Onboarding mentor");

    public static final java.util.Set<Role> RETIRED =
            java.util.Collections.unmodifiableSet(java.util.EnumSet.of(ONBOARDING_COORDINATOR, ONBOARDING_TASK_OWNER, ONBOARDING_MENTOR));

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
