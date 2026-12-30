package com.codewalnut.ats.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Where Onboarding Grove, the separate app for new hires, is. Packets are handed over to it (ONB-48). */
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
