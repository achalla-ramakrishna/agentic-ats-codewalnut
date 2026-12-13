package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.OnboardingCategory;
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
 * Steps and sub-tasks of onboarding tasks (ONB-26, ONB-27). A step names the tab a task sits in; steps are shown in
 * the order of their first task. Sub-tasks are a checklist: templates keep their titles, packet tasks also keep who
 * ticked each one and when.
 */
public final class OnboardingSteps {

    public record Subtask(UUID id, String title, boolean done, String doneBy, Instant doneAt) {}

    public static final int MAX_SUBTASKS = 20;
    public static final int MAX_TITLE = 300;
    public static final int MAX_STEP = 60;

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private OnboardingSteps() {}

    /** The task's step, or one that follows from its kind for tasks made before steps. */
    public static String stepOf(String step, OnboardingCategory category) {
        if (StringUtils.hasText(step)) {
            return step.strip();
        }
        return switch (category) {
            case PAPERWORK, PAYROLL, INSURANCE -> "Paperwork";
            case IT_EQUIPMENT, ACCESS -> "Laptop, ID and access";
            case TEAM -> "People";
            case TRAINING -> "Training";
            case CLIENT -> "Client and domain";
            case OTHER -> "Other";
        };
    }

    public static String cleanStep(String step) {
        if (!StringUtils.hasText(step)) {
            return null;
        }
        String s = step.strip().replaceAll("\\s+", " ");
        return s.length() > MAX_STEP ? s.substring(0, MAX_STEP) : s;
    }

    // ---- template sub-tasks: a list of titles

    public static List<String> titles(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            return new ArrayList<>(JSON.readValue(json, new TypeReference<List<String>>() {}));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable sub-tasks", e);
        }
    }

    public static String writeTitles(List<String> titles) {
        List<String> clean = clean(titles);
        return clean.isEmpty() ? null : write(clean);
    }

    // ---- packet sub-tasks: a checklist

    public static List<Subtask> parse(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            return new ArrayList<>(JSON.readValue(json, new TypeReference<List<Subtask>>() {}));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable sub-tasks", e);
        }
    }

    /** A fresh checklist from titles, e.g. when a packet is started from a template. */
    public static String checklist(List<String> titles) {
        List<Subtask> items = clean(titles).stream()
                .map(t -> new Subtask(UUID.randomUUID(), t, false, null, null)).toList();
        return items.isEmpty() ? null : write(items);
    }

    /**
     * Replaces the checklist's titles, keeping what was ticked for titles that stay, so a coordinator can edit
     * the list without losing the new hire's progress.
     */
    public static String retitle(String json, List<String> titles) {
        List<Subtask> old = parse(json);
        List<Subtask> items = new ArrayList<>();
        for (String title : clean(titles)) {
            Subtask kept = old.stream().filter(s -> s.title().equalsIgnoreCase(title)).findFirst().orElse(null);
            items.add(kept != null ? kept : new Subtask(UUID.randomUUID(), title, false, null, null));
        }
        return items.isEmpty() ? null : write(items);
    }

    public static String tick(String json, UUID id, boolean done, String by) {
        List<Subtask> items = parse(json);
        boolean found = false;
        for (int i = 0; i < items.size(); i++) {
            Subtask s = items.get(i);
            if (s.id().equals(id)) {
                items.set(i, new Subtask(s.id(), s.title(), done, done ? by : null, done ? Instant.now() : null));
                found = true;
            }
        }
        if (!found) {
            throw new NotFoundException("Sub-task not found");
        }
        return write(items);
    }

    public static boolean allDone(String json) {
        return parse(json).stream().allMatch(Subtask::done);
    }

    public static boolean anyDone(String json) {
        return parse(json).stream().anyMatch(Subtask::done);
    }

    private static List<String> clean(List<String> titles) {
        if (titles == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String t : titles) {
            if (!StringUtils.hasText(t)) {
                continue;
            }
            String s = t.strip().replaceAll("\\s+", " ");
            if (s.length() > MAX_TITLE) {
                throw new IllegalArgumentException("subtasks: keep each sub-task under " + MAX_TITLE + " characters");
            }
            if (out.stream().noneMatch(s::equalsIgnoreCase)) {
                out.add(s);
            }
        }
        if (out.size() > MAX_SUBTASKS) {
            throw new IllegalArgumentException("subtasks: at most " + MAX_SUBTASKS + " sub-tasks on one task");
        }
        return out;
    }

    private static String write(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
