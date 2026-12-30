package com.codewalnut.ats.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Where Onboarding Grove, the separate app for new hires, is (ADR-0053). Old onboarding links here lead there. */
@Component
public class OnboardingApp {

    private final String url;

    public OnboardingApp(@Value("${ats.onboarding-url:}") String url) {
        this.url = url.isBlank() ? null : url.strip().replaceAll("/+$", "");
    }

    /** Without a trailing slash; null when it isn't set. */
    public String url() {
        return url;
    }
}
