package com.codewalnut.ats.domain;

/** A suspended company's members cannot sign in to it (ADR-0034). */
public enum CompanyStatus {
    ACTIVE,
    SUSPENDED
}
