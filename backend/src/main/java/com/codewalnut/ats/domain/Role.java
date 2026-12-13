package com.codewalnut.ats.domain;

/** Staff roles. Client reviewers and candidates are external and are not AppUsers. */
public enum Role {
    ADMIN("Admin"),
    RECRUITER("Recruiter"),
    HIRING_MANAGER("Hiring Manager"),
    ACCOUNT_MANAGER("Account Manager"),
    INTERVIEWER("Interviewer"),
    APPROVER("Approver"),
    /** Watches completed AI interviews and says who goes to the next round (AINT-21). */
    AI_INTERVIEW_REVIEWER("AI interview reviewer"),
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
