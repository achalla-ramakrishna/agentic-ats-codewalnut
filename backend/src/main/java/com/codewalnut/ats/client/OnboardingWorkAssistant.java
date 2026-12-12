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

    boolean usesAi();

    /** One result per line of {@code doneMeans}, in order. */
    CheckResult check(String title, String description, List<String> doneMeans, Evidence evidence);

    List<Draft> draft(String text, List<TypeOption> types, List<PersonOption> people, String facts);
}
