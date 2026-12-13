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

    /** Starter questions by topic (ONB-31): a trainer edits them; without AI nothing is read from the recording. */
    private static final List<Map.Entry<String, List<QuizQuestion>>> QUIZZES = List.of(
            Map.entry("agentic|claude|agent", List.of(
                    new QuizQuestion("What should a CLAUDE.md file hold?",
                            List.of("The repo's rules, commands and conventions for the agent",
                                    "The team's passwords and API keys", "A copy of every source file"), 0),
                    new QuizQuestion("Before letting an agent change a lot of code, what should you do first?",
                            List.of("Merge straight to main", "Ask it for a plan and review the plan",
                                    "Turn off the tests"), 1),
                    new QuizQuestion("Who is responsible for code an agent wrote in your pull request?",
                            List.of("The agent", "The reviewer", "You, the author"), 2),
                    new QuizQuestion("How do you know an agent's change works?",
                            List.of("It says so", "You run the tests and try it yourself", "The diff is short"), 1))),
            Map.entry("pull request|\\bpr\\b|review", List.of(
                    new QuizQuestion("What makes a pull request easy to review?",
                            List.of("One focused change with a clear description",
                                    "Many unrelated fixes together", "No description, the code speaks"), 0),
                    new QuizQuestion("What belongs in a pull request description?",
                            List.of("Only the ticket number", "What changed, why, and how it was tested",
                                    "The full chat with the agent"), 1),
                    new QuizQuestion("A reviewer asks for a change you disagree with. What do you do?",
                            List.of("Ignore it and merge", "Explain your reasoning in the thread and agree a way forward",
                                    "Close the pull request"), 1),
                    new QuizQuestion("When should the tests and checks pass?",
                            List.of("Before you ask for review", "After merging", "Only at release time"), 0))),
            Map.entry("architecture|design", List.of(
                    new QuizQuestion("Where do you start to understand a new system's architecture?",
                            List.of("The main flows end to end and the diagrams, with your mentor",
                                    "Reading every file alphabetically", "The oldest commits"), 0),
                    new QuizQuestion("Before changing how two services talk to each other, what do you check?",
                            List.of("Nothing", "Who else depends on that interface", "The colour scheme"), 1))),
            Map.entry("domain|client|culture|stakeholder", List.of(
                    new QuizQuestion("Who should you go to first with a question about the client's domain?",
                            List.of("Your mentor or the named domain contact", "The client's CEO",
                                    "Nobody, guess"), 0),
                    new QuizQuestion("Why does knowing the stakeholder map matter on Day 1?",
                            List.of("So you know who decides, who to update and who to ask",
                                    "It doesn't", "To skip stand-ups"), 0))));

    /** The starter questions for a session's topic; empty when the title matches no topic. */
    public static List<QuizQuestion> starterQuiz(String title) {
        String text = (title == null ? "" : title).toLowerCase(Locale.ROOT);
        for (Map.Entry<String, List<QuizQuestion>> e : QUIZZES) {
            if (Pattern.compile(e.getKey()).matcher(text).find()) {
                return e.getValue();
            }
        }
        return List.of();
    }

    @Override
    public List<QuizQuestion> quiz(String title, String source) {
        List<QuizQuestion> starter = starterQuiz(title);
        if (!starter.isEmpty()) {
            return starter;
        }
        return List.of(new QuizQuestion("What was the most important idea in \"" + title + "\"?",
                List.of("(write the right answer here)", "(a wrong answer)", "(another wrong answer)"), 0));
    }

    @Override
    public String summarise(String title, String transcript) {
        if (transcript == null || transcript.isBlank()) {
            return null;
        }
        // Without AI: the first few substantial sentences, so there is something to skim.
        return java.util.Arrays.stream(transcript.replaceAll("\\s+", " ").split("(?<=[.!?])\\s+"))
                .map(String::strip)
                .filter(x -> x.split(" ").length >= 6)
                .limit(5)
                .map(x -> "- " + (x.length() > 240 ? x.substring(0, 240) + "…" : x))
                .collect(Collectors.joining("\n"));
    }
}
