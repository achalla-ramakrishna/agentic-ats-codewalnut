package com.codewalnut.ats.domain;

/** The modules of the platform a company can have switched on (ADR-0035). */
public enum ProductModule {
    HIRE("Hire"),
    ONBOARD("Onboard");

    private final String label;

    ProductModule(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
