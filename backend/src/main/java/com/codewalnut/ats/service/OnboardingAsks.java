package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.DocumentKind;
import com.codewalnut.ats.dto.OnboardingDtos.AskInput;
import com.codewalnut.ats.dto.OnboardingDtos.AskView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.util.StringUtils;

/**
 * What a new-hire task asks for (ONB-11) and the answers, stored as JSON on the task. An ask is typed text, a date,
 * longer text or a document of one kind. ID numbers (Aadhaar, PAN, bank account) are never asked for as text:
 * they stay in the uploaded documents (AGENTS.md).
 */
public final class OnboardingAsks {

    public enum Type { TEXT, LONG_TEXT, DATE, DOCUMENT }

    /** One thing a task asks for. {@code documentKind} is set only for DOCUMENT asks. */
    public record Ask(String key, String label, String hint, Type type, DocumentKind documentKind, boolean required) {}

    static final int MAX_ASKS = 20;
    static final int MAX_ANSWER = 2000;

    /** Labels that would collect an ID number as text; refused so the number stays in a document. */
    private static final List<String> ID_NUMBER_WORDS = List.of("aadhaar number", "aadhar number", "pan number",
            "account number", "a/c number", "acc no", "passport number", "card number");

    private static final ObjectMapper JSON = new ObjectMapper();

    private OnboardingAsks() {}

    public static List<Ask> parse(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return JSON.readValue(json, new TypeReference<List<Ask>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable onboarding asks", e);
        }
    }

    public static String write(List<Ask> asks) {
        if (asks == null || asks.isEmpty()) {
            return null;
        }
        try {
            return JSON.writeValueAsString(asks);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Map<String, String> answers(String json) {
        if (!StringUtils.hasText(json)) {
            return new LinkedHashMap<>();
        }
        try {
            return JSON.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable onboarding answers", e);
        }
    }

    public static String writeAnswers(Map<String, String> answers) {
        if (answers == null || answers.isEmpty()) {
            return null;
        }
        try {
            return JSON.writeValueAsString(answers);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Checks the asks a coordinator wrote and gives each a stable key (kept when one was sent). */
    public static List<Ask> fromInputs(List<AskInput> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return List.of();
        }
        if (inputs.size() > MAX_ASKS) {
            throw new IllegalArgumentException("asks: at most " + MAX_ASKS + " per task");
        }
        List<Ask> result = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (AskInput input : inputs) {
            String label = input.label() == null ? "" : input.label().trim();
            if (label.isEmpty()) {
                throw new IllegalArgumentException("asks: each item needs a label");
            }
            Type type = input.type() == null ? Type.TEXT : input.type();
            String lower = label.toLowerCase(Locale.ROOT);
            if (type != Type.DOCUMENT && ID_NUMBER_WORDS.stream().anyMatch(lower::contains)) {
                throw new IllegalArgumentException("asks: \"" + label
                        + "\" would collect an ID number as text. Ask for the document instead; numbers stay in it.");
            }
            DocumentKind kind = null;
            if (type == Type.DOCUMENT) {
                kind = input.documentKind() == null ? DocumentKind.OTHER : input.documentKind();
                if (!kind.isCandidateUploadable()) {
                    throw new IllegalArgumentException("asks: the new hire can't upload " + kind.getLabel());
                }
            }
            String key = StringUtils.hasText(input.key()) ? input.key().trim() : slug(label);
            String unique = key;
            for (int n = 2; !keys.add(unique); n++) {
                unique = key + "_" + n;
            }
            String hint = StringUtils.hasText(input.hint()) ? input.hint().trim() : null;
            result.add(new Ask(unique, label, hint, type, kind, input.required() == null || input.required()));
        }
        return result;
    }

    public static List<AskView> views(List<Ask> asks) {
        return asks.stream().map(a -> new AskView(a.key(), a.label(), a.hint(), a.type().name(),
                a.documentKind() == null ? null : a.documentKind().name(),
                a.documentKind() == null ? null : a.documentKind().getLabel(), a.required())).toList();
    }

    public static List<AskInput> inputs(List<Ask> asks) {
        return asks.stream().map(a -> new AskInput(a.key(), a.label(), a.hint(), a.type(), a.documentKind(),
                a.required())).toList();
    }

    /** True when every required ask has an answer. */
    public static boolean complete(List<Ask> asks, Map<String, String> answers) {
        return asks.stream().filter(Ask::required).allMatch(a -> StringUtils.hasText(answers.get(a.key())));
    }

    static String slug(String label) {
        String s = label.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (s.isEmpty()) {
            s = "item";
        }
        return s.length() > 40 ? s.substring(0, 40) : s;
    }
}
