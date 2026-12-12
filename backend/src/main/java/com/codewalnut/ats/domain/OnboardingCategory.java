package com.codewalnut.ats.domain;

/** What kind of onboarding work a task is (ONB-03); used to group and filter tasks. */
public enum OnboardingCategory {
    PAPERWORK("Paperwork"),
    PAYROLL("Payroll"),
    INSURANCE("Insurance"),
    IT_EQUIPMENT("Laptop and equipment"),
    ACCESS("Accounts and access"),
    TEAM("Team"),
    TRAINING("Training"),
    CLIENT("Client onboarding"),
    OTHER("Other");

    private final String label;

    OnboardingCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
