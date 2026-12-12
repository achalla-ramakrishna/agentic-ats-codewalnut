package com.codewalnut.ats.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.util.StringUtils;

/** The AI's check of a finished task (ONB-20), stored as JSON on the task. */
public final class OnboardingChecks {

    public record Check(String check, boolean passed, String reason) {}

    /** {@code ai}: false when simple word matching did the checking. */
    public record Result(List<Check> checks, String verdict, boolean ai, Instant checkedAt) {

        public boolean allPassed() {
            return checks.stream().allMatch(Check::passed);
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private OnboardingChecks() {}

    public static Result parse(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return JSON.readValue(json, Result.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable onboarding check", e);
        }
    }

    public static String write(Result result) {
        try {
            return JSON.writeValueAsString(result);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** "Done means" as a list: one check per non-empty line, at most 10. */
    public static List<String> lines(String doneMeans) {
        if (!StringUtils.hasText(doneMeans)) {
            return List.of();
        }
        return Arrays.stream(doneMeans.split("\\R")).map(String::strip).map(l -> l.replaceFirst("^[-*•]\\s*", ""))
                .filter(l -> !l.isEmpty()).limit(10).toList();
    }
}
