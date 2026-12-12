package com.codewalnut.ats.domain;

/** How much approval a finished onboarding task needs (ONB-20, ADR-0040). */
public enum OnboardingApprovalLevel {
    /** Done is done. */
    NONE("No approval"),
    /** Approved by itself when every AI check passes; a person can undo it within 24 hours. */
    AI_CHECKED("AI-checked"),
    /** A person approves, after seeing the AI's checks. */
    HUMAN("A person approves");

    private final String label;

    OnboardingApprovalLevel(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
