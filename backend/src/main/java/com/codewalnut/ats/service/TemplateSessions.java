package com.codewalnut.ats.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.springframework.util.StringUtils;

/**
 * The induction sessions a template sets up (ONB-36): each with what it covers and the materials every new hire gets.
 * Kept on the template's induction task as JSON: [{"title","description","files":[file refs]}].
 */
public final class TemplateSessions {

    public record Session(String title, String description, List<OnboardingFiles.Ref> files) {}

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules()
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private TemplateSessions() {}

    public static List<Session> parse(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            return new ArrayList<>(JSON.readValue(json, new TypeReference<List<Session>>() {}));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public static String write(List<Session> sessions) {
        if (sessions == null || sessions.isEmpty()) {
            return null;
        }
        try {
            return JSON.writeValueAsString(sessions);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Every file the sessions hold, so a template save keeps the ones still listed. */
    public static List<OnboardingFiles.Ref> files(String json) {
        return parse(json).stream().flatMap(s -> s.files() == null ? java.util.stream.Stream.empty() : s.files().stream())
                .toList();
    }
}
