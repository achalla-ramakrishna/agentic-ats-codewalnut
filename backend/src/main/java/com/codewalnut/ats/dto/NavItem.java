package com.codewalnut.ats.dto;

/**
 * module: HIRING, ONBOARDING or ADMIN, so the app can show one section per module (ADR-0033). parent: the key of the
 * screen it is opened from, or null when it is in the menu (ADR-0050).
 */
public record NavItem(String key, String label, String path, String module, String parent) {}
