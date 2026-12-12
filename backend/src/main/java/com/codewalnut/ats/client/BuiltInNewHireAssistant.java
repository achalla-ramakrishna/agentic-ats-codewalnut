package com.codewalnut.ats.client;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The new-hire helper without an AI (no ANTHROPIC_API_KEY, and in dev and demo): reads "label: value" lines and a
 * few patterns (IFSC, phone, date) from what the new hire writes, guesses a document from its file name, and answers
 * questions with the best-matching handbook article. Never reads ID numbers.
 */
public class BuiltInNewHireAssistant implements NewHireAssistant {

    private static final Pattern IFSC = Pattern.compile("\\b([A-Z]{4}0[A-Z0-9]{6})\\b");
    private static final Pattern PHONE = Pattern.compile("(\\+?91[\\s-]?)?\\b([6-9]\\d{4}[\\s-]?\\d{5})\\b");
    private static final Pattern DATE = Pattern.compile("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})\\b");
    private static final Set<String> STOP = Set.of("the", "a", "an", "is", "are", "do", "does", "i", "my", "me", "to",
            "of", "and", "or", "for", "in", "on", "at", "what", "when", "where", "who", "how", "which", "will", "should",
            "can", "be", "it", "this", "that", "with", "you", "your", "we", "our", "have", "has", "need", "get", "there");

    @Override
    public boolean usesAi() {
        return false;
    }

    @Override
    public String model() {
        return "built-in";
    }

    @Override
    public Reading read(String taskTitle, List<Field> fields, List<DocumentSlot> documents, Upload upload, String text) {
        Map<String, String> values = new LinkedHashMap<>();
        String documentKey = null;
        if (upload != null) {
            documentKey = guessDocument(upload.fileName(), documents);
        }
        if (text != null && !text.isBlank()) {
            for (String line : text.split("\\R")) {
                int colon = line.indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                String label = words(line.substring(0, colon));
                String value = line.substring(colon + 1).trim();
                fields.stream()
                        .filter(f -> !value.isEmpty() && !values.containsKey(f.key()))
                        .filter(f -> words(f.label()).contains(label) || label.contains(words(f.label())))
                        .findFirst()
                        .ifPresent(f -> values.put(f.key(), "DATE".equals(f.type()) ? date(value) : value));
            }
            for (Field f : fields) {
                if (values.containsKey(f.key())) {
                    continue;
                }
                String l = f.label().toLowerCase(Locale.ROOT);
                Matcher m;
                if (l.contains("ifsc") && (m = IFSC.matcher(text.toUpperCase(Locale.ROOT))).find()) {
                    values.put(f.key(), m.group(1));
                } else if ((l.contains("mobile") || l.equals("phone") || l.contains("phone number"))
                        && (m = PHONE.matcher(text)).find()) {
                    values.put(f.key(), m.group(2).replaceAll("[\\s-]", ""));
                } else if ("DATE".equals(f.type()) && (m = DATE.matcher(text)).find()) {
                    values.put(f.key(), date(m.group()));
                }
            }
        }
        String note = values.isEmpty() && documentKey == null
                ? "Nothing to fill in from that. Type each detail as \"label: value\", one per line."
                : null;
        return new Reading(values, documentKey, note);
    }

    @Override
    public Answer answer(String facts, List<Article> articles, List<Turn> history, String question) {
        Set<String> asked = keywords(question);
        Article best = articles.stream()
                .max(Comparator.comparingInt(a -> overlap(asked, keywords(a.title() + " " + a.body()))))
                .filter(a -> overlap(asked, keywords(a.title() + " " + a.body())) >= 2
                        || overlap(asked, keywords(a.title())) >= 1)
                .orElse(null);
        if (best == null) {
            return new Answer("I couldn't find that in the onboarding handbook.", List.of(), false);
        }
        return new Answer("From **" + best.title() + "**:\n\n" + best.body(), List.of(best.id()), true);
    }

    private static String guessDocument(String fileName, List<DocumentSlot> documents) {
        if (fileName == null || documents.isEmpty()) {
            return documents.size() == 1 ? documents.get(0).key() : null;
        }
        Set<String> name = keywords(fileName.replaceAll("\\.[A-Za-z0-9]+$", "").replaceAll("[_.-]", " "));
        return documents.stream()
                .filter(d -> overlap(name, keywords(d.label())) > 0)
                .map(DocumentSlot::key)
                .findFirst()
                .orElse(documents.size() == 1 ? documents.get(0).key() : null);
    }

    private static String date(String value) {
        Matcher m = DATE.matcher(value);
        if (m.find()) {
            try {
                return LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)),
                        Integer.parseInt(m.group(1))).format(DateTimeFormatter.ISO_LOCAL_DATE);
            } catch (RuntimeException e) {
                return value.trim();
            }
        }
        try {
            return LocalDate.parse(value.trim()).toString();
        } catch (DateTimeParseException e) {
            return value.trim();
        }
    }

    private static String words(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    static Set<String> keywords(String s) {
        Set<String> result = new HashSet<>();
        for (String w : Arrays.asList(words(s).split(" "))) {
            if (w.length() > 2 && !STOP.contains(w)) {
                result.add(w.endsWith("s") && w.length() > 4 ? w.substring(0, w.length() - 1) : w);
            }
        }
        return result;
    }

    private static int overlap(Set<String> a, Set<String> b) {
        List<String> common = new ArrayList<>(a);
        common.retainAll(b);
        return common.size();
    }
}
