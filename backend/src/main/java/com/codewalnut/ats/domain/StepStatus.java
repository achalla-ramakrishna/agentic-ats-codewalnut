package com.codewalnut.ats.domain;

/** PIPE-58: how a person says a step went. PASSED and SKIPPED open the next step; NOT_PASSED rejects the candidate (PIPE-70). */
public enum StepStatus {
    PASSED("Passed"),
    NOT_PASSED("Rejected"),
    SKIPPED("Skipped");

    private final String label;

    StepStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean opensNext() {
        return this != NOT_PASSED;
    }
}
