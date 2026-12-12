package com.codewalnut.ats.dto;

/** module: HIRING, ONBOARDING or ADMIN, so the app can show one section per module (ADR-0033). */
public record NavItem(String key, String label, String path, String module) {}
