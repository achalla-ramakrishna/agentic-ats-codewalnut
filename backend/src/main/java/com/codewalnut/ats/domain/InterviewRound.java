package com.codewalnut.ats.domain;

/**
 * INT-40: the rounds a person runs, in order: the 15 minute call when a person makes it instead of the AI (INT-52), the in person
 * interview (technical, on Google Meet), whose feedback decides whether the candidate goes on, then the HR round. An interview without a
 * round works as it always has.
 */
public enum InterviewRound {
    SCREENING("15 min call"),
    IN_PERSON("In person interview"),
    HR("HR round");

    private final String label;

    InterviewRound(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
