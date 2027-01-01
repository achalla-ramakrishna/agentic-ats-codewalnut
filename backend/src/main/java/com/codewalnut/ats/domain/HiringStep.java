package com.codewalnut.ats.domain;

/** The steps the hiring team runs, in order (PIPE-54, INT-60): both tests come before anybody speaks to a candidate. The offer and the onboarding after them have their own rules. */
public enum HiringStep {
    AI_INTERVIEW("AI interview"),
    CODING("Coding assignment"),
    CALL("15 min call"),
    IN_PERSON("In person interview"),
    HR("HR round");

    private final String label;

    HiringStep(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
