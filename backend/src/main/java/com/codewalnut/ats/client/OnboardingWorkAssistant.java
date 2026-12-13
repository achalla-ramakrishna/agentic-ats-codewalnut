package com.codewalnut.ats.client;

import java.util.List;

/**
 * The AI behind onboarding work (ADR-0040): checks a finished task against what "done" means (ONB-20), and drafts
 * tasks from a sentence (ONB-24). Claude when an API key is set; otherwise simple word matching.
 */
public interface OnboardingWorkAssistant {

    /** What was handed in for a task: the owner's note, the new hire's answers ("label: value") and files. */
    record Evidence(String note, List<String> answers, List<NewHireAssistant.Upload> files) {}

    record Check(String check, boolean passed, String reason) {}

    record CheckResult(List<Check> checks, String verdict) {}

    record TypeOption(String id, String name, String kind) {}

    record PersonOption(String id, String name) {}

    /** A drafted task; ids are from the options given, or null. */
    record Draft(String title, String description, String typeId, String assigneeId, Integer dueOffsetDays,
            String doneMeans) {}

    /** What a readiness plan is for (ONB-28); focus holds {@link ReadinessLibrary#AREAS} (empty = all). */
    record PlanBrief(String client, String project, String role, String techStack, String clientSite, String notes,
            List<String> focus) {}

    /** One planned task; typeId is from the options given, or null. */
    record PlannedTask(String step, String title, String description, String typeId, boolean newHire,
            Integer dueOffsetDays, String doneMeans, List<String> subtasks) {}

    /** A multiple-choice question for an induction session (ONB-31); {@code answer} is the index of the right option. */
    record QuizQuestion(String question, List<String> options, int answer) {}

    boolean usesAi();

    /** One result per line of {@code doneMeans}, in order. */
    CheckResult check(String title, String description, List<String> doneMeans, Evidence evidence);

    List<Draft> draft(String text, List<TypeOption> types, List<PersonOption> people, String facts);

    /**
     * A readiness plan for one client and project: steps, tasks and sub-tasks (ONB-28).
     *
     * @param knowledge what the company already knows: handbook articles and earlier hires' tasks for the client
     */
    List<PlannedTask> plan(PlanBrief brief, List<TypeOption> types, List<String> knowledge);

    /**
     * Drafts a short quiz for an induction session (ONB-31) from what it covers; a trainer edits it before use.
     *
     * @param source the session's description, its recording summary or transcript, and its materials' names
     */
    List<QuizQuestion> quiz(String title, String source);

    /** Sums up a session recording's transcript (ONB-30) in a few lines the next hire can skim. */
    String summarise(String title, String transcript);
}
