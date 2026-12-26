package com.codewalnut.ats.domain;

/** The steps the hiring team runs, in order (PIPE-54). The offer and the onboarding after them have their own rules. */
public enum HiringStep {
    CALL("15 min call"),
    AI_INTERVIEW("AI interview"),
    CODING("Coding assignment"),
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
