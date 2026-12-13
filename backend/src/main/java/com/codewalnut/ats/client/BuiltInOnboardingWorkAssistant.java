package com.codewalnut.ats.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Onboarding work without AI (dev, tests, or no API key). A check passes when most of its words appear in the note,
 * the new hire's answers or the file names; tasks are drafted by splitting the sentence and matching words to types.
 */
public class BuiltInOnboardingWorkAssistant implements OnboardingWorkAssistant {

    private static final Set<String> STOP = Set.of("the", "and", "for", "with", "from", "that", "this", "are", "is",
            "of", "to", "a", "an", "in", "on", "be", "has", "have", "been", "given", "their", "new", "hire", "hires",
            "into", "onto", "its", "it", "or", "by", "as", "at", "set", "up");

    /** Words that point to a kind of task, checked in order. */
    private static final List<Map.Entry<String, List<String>>> KINDS = List.of(
            Map.entry("PAYROLL", List.of("payroll", "salary", "bank", "pf", "provident", "tax", "reimburse")),
            Map.entry("INSURANCE", List.of("insurance", "medical", "health cover")),
            Map.entry("IT_EQUIPMENT", List.of("laptop", "monitor", "desk", "badge", "headset", "phone", "hardware")),
            Map.entry("ACCESS", List.of("vpn", "access", "account", "jira", "github", "gitlab", "slack", "email",
                    "confluence", "sso", "aws", "azure")),
            Map.entry("TRAINING", List.of("training", "course", "induction", "session", "workshop", "learn")),
            Map.entry("PAPERWORK", List.of("nda", "contract", "agreement", "policy", "form", "letter", "document")),
            Map.entry("TEAM", List.of("buddy", "lunch", "welcome", "introduce", "team")),
            Map.entry("CLIENT", List.of("client")));

    private static final Pattern SPLIT = Pattern.compile("\\s*(?:\\n|;|,|\\band also\\b|\\band\\b|\\balso\\b)\\s*",
            Pattern.CASE_INSENSITIVE);

    @Override
    public boolean usesAi() {
        return false;
    }

    @Override
    public CheckResult check(String title, String description, List<String> doneMeans, Evidence evidence) {
        String haystack = String.join(" \n", evidence.note() == null ? "" : evidence.note(),
                String.join(" \n", evidence.answers()),
                evidence.files().stream().map(f -> f.fileName() == null ? "" : f.fileName().replaceAll("[._-]", " "))
                        .collect(Collectors.joining(" \n"))).toLowerCase(Locale.ROOT);
        List<Check> checks = new ArrayList<>();
        for (String line : doneMeans) {
            List<String> words = words(line);
            long found = words.stream().filter(haystack::contains).count();
            boolean passed = !words.isEmpty() && found * 2 >= words.size();
            checks.add(new Check(line, passed, passed
                    ? "Found in what was handed in"
                    : "Nothing handed in mentions this"));
        }
        long passed = checks.stream().filter(Check::passed).count();
        String verdict = checks.isEmpty() ? "No checks are set for this task."
                : passed + " of " + checks.size() + " checks passed (simple word matching, no AI).";
        return new CheckResult(checks, verdict);
    }

    @Override
    public List<Draft> draft(String text, List<TypeOption> types, List<PersonOption> people, String facts) {
        List<Draft> drafts = new ArrayList<>();
        for (String piece : SPLIT.split(text.strip())) {
            String title = piece.replaceFirst("(?i)^(please\\s+)?(add|create|include|set up|arrange)\\s+", "").strip();
            title = title.replaceAll("[.!]+$", "");
            if (title.length() < 3) {
                continue;
            }
            title = Character.toUpperCase(title.charAt(0)) + title.substring(1);
            String lower = title.toLowerCase(Locale.ROOT);
            String kind = KINDS.stream().filter(k -> k.getValue().stream().anyMatch(lower::contains))
                    .map(Map.Entry::getKey).findFirst().orElse("OTHER");
            String typeId = types.stream().filter(t -> t.kind().equals(kind)).map(TypeOption::id).findFirst()
                    .orElse(null);
            drafts.add(new Draft(title.length() > 200 ? title.substring(0, 200) : title, null, typeId, null, null,
                    null));
        }
        return drafts;
    }

    @Override
    public List<PlannedTask> plan(PlanBrief brief, List<TypeOption> types, List<String> knowledge) {
        return ReadinessLibrary.plan(brief, types, knowledge.stream()
                .filter(k -> k.startsWith("Article: "))
                .map(k -> k.substring("Article: ".length()).split("\n", 2)[0].strip())
                .toList());
    }

    static List<String> words(String line) {
        return Arrays.stream(line.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
                .filter(w -> w.length() >= 3 && !STOP.contains(w))
                .distinct()
                .toList();
    }
}
