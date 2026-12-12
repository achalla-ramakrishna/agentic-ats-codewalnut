package com.codewalnut.ats.domain;

/** Where one onboarding task stands (ONB-08). DONE and NOT_NEEDED both count as finished. */
public enum OnboardingTaskStatus {
    TODO("To do"),
    IN_PROGRESS("In progress"),
    /** Marked done; waiting for a person to approve it (ONB-20). Not finished. */
    WAITING_APPROVAL("Waiting for approval"),
    DONE("Done"),
    NOT_NEEDED("Not needed");

    private final String label;

    OnboardingTaskStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean finished() {
        return this == DONE || this == NOT_NEEDED;
    }
}
