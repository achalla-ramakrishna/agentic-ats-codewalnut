package com.codewalnut.ats.domain;

/** A packet is ACTIVE until every task is finished (COMPLETED) or someone cancels it (ONB-09). */
public enum OnboardingPacketStatus {
    ACTIVE("In progress"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled");

    private final String label;

    OnboardingPacketStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
