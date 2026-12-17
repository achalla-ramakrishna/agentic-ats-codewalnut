package com.codewalnut.ats.bank;

import java.util.List;

/**
 * ASMT-52: the take-home coding assignments, each a CodeWalnut starter repository (Java 21, Spring Boot, React, MongoDB,
 * Docker Compose). The repository's README is the full brief; Grove adds the effort cap, the deadline and how to hand
 * in a pull request.
 */
public final class TakeHomeTemplates {

    private TakeHomeTemplates() {}

    public record Template(String key, String title, String repoUrl, String summary, String brief, List<String> rubric) {}

    public static final List<Template> ALL = List.of(
            new Template("GREENFIELD", "Greenfield: build from a spec",
                    "https://github.com/CW-Codewalnut/codewalnut-catalog-greenfield",
                    "Build a product-search feature from a scaffold: turning requirements into working, verified software.",
                    "Build the product-search feature described in the repository's README, on top of the scaffold. Treat the "
                            + "README as the client's spec: state any assumptions, build it end to end, and show how you verified "
                            + "that it works (tests and evidence). You may use Claude or any AI tool; we review how well you "
                            + "deliver with it, so include how you used AI.",
                    List.of("Requirements: understood the spec; assumptions stated; sensible scope",
                            "Working feature end to end (API, UI, data) that runs with Docker Compose",
                            "Verification: meaningful tests and evidence that it works",
                            "Code quality: readable, well-structured, consistent with the scaffold",
                            "Owns the AI's output: reviewed and understood; can explain any line",
                            "Communication: a clear PR description and README notes")),
            new Template("REPAIR", "Repair: fix an existing app",
                    "https://github.com/CW-Codewalnut/codewalnut-catalog-repair",
                    "Diagnose ten seeded issues in an existing app, make targeted fixes and show regression-test evidence.",
                    "The application in this repository has ten seeded issues. Diagnose as many as you can, make targeted fixes "
                            + "(change only what each issue needs), and add a regression test for each fix. In your pull request, "
                            + "list each issue: symptom, root cause, fix and the test that proves it. You may use Claude or any AI "
                            + "tool; we review how well you deliver with it, so include how you used AI.",
                    List.of("Diagnosis: real root causes, not just symptoms",
                            "Targeted fixes: minimal changes, no collateral damage",
                            "Regression tests: one per fix, and they fail without it",
                            "Coverage: how many of the ten issues were found and fixed",
                            "Owns the AI's output: reviewed and understood; can explain any line",
                            "Communication: a clear PR with symptom, cause, fix and test per issue")));

    public static Template of(String key) {
        return ALL.stream().filter(t -> t.key().equalsIgnoreCase(key)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("template: choose GREENFIELD or REPAIR"));
    }
}
