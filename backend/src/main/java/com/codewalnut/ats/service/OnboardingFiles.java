package com.codewalnut.ats.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.util.StringUtils;

/**
 * The files on an onboarding task (ONB-19), stored as JSON on the task: forms and policies from the template
 * (REFERENCE), and proof of the work added when doing it (EVIDENCE). The bytes are in {@code onboarding_file}.
 */
public final class OnboardingFiles {

    public enum Kind { REFERENCE, EVIDENCE }

    public record Ref(UUID id, String name, String contentType, long size, Kind kind, String addedBy, Instant addedAt) {}

    static final int MAX_FILES = 20;

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private OnboardingFiles() {}

    public static List<Ref> parse(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            return new ArrayList<>(JSON.readValue(json, new TypeReference<List<Ref>>() {}));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable onboarding files", e);
        }
    }

    public static String write(List<Ref> files) {
        if (files == null || files.isEmpty()) {
            return null;
        }
        if (files.size() > MAX_FILES) {
            throw new IllegalArgumentException("files: at most " + MAX_FILES + " files on one task");
        }
        try {
            return JSON.writeValueAsString(files);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Only the template's files: what a new packet's task starts with. */
    public static String references(String json) {
        return write(parse(json).stream().filter(f -> f.kind() == Kind.REFERENCE).toList());
    }

    public static boolean contains(String json, UUID fileId) {
        return parse(json).stream().anyMatch(f -> f.id().equals(fileId));
    }
}
