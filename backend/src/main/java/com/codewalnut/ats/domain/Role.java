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
    /** Holds the HR round, makes the offer and runs onboarding; doesn't see the candidate list (INT-51, OFR-10). */
    HR("HR"),
    /** HR: creates onboarding packets from templates and assigns their tasks (ONB). */
    ONBOARDING_COORDINATOR("Onboarding coordinator"),
    /** Works the onboarding tasks assigned to them: payroll, insurance, laptops, access (ONB-08). */
    ONBOARDING_TASK_OWNER("Onboarding task owner"),
    /** Guides new hires through the induction: schedules sessions, shares materials, reviews their work (ONB-35). */
    ONBOARDING_MENTOR("Onboarding mentor");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
