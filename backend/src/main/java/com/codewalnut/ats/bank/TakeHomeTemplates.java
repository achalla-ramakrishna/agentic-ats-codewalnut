package com.codewalnut.ats.bank;

import java.util.List;

/**
 * ASMT-52: the take-home coding assignments, each a CodeWalnut starter repository (Java 21, Spring Boot, React, MongoDB,
 * Docker Compose). The repository's README is the full brief; Grove adds the effort cap, the deadline and how to hand
 * in a pull request.
 */
public final class TakeHomeTemplates {

    private TakeHomeTemplates() {}

    /** defaultHours: the effort cap Grove suggests (the repositories say 4–8 hours, with a 6-hour plan). */
    public record Template(String key, String title, String repoUrl, String summary, String brief, List<String> rubric) {
        public int defaultHours() {
            return 6;
        }

        public String stack() {
            return "Java 21, Spring Boot 3.5 (auth and catalog services), React 19 + Vite + Bootstrap 5, MongoDB 7 with 50,007 "
                    + "products, Docker Compose; JUnit 5, Mockito, Playwright";
        }

        public String timebox() {
            return "4–8 hours (the README suggests a 6-hour plan); stop at the timebox and mark what's done";
        }

        /**
         * What the emails that carried this assignment asked for, when that is less than the repository's brief; null when it is the same.
         * An AI review of emailed work goes by this unless someone says otherwise (ASMT-58).
         */
        public String emailedScope() {
            return !"GREENFIELD".equals(key) ? null
                    : "Search only, two to three hours, in a repository of their own without the starter: a small Spring Boot search API and a React "
                            + "search page, with a few tests, a short README with run instructions, and a note on how AI was used and checked. "
                            + "Login, admin features and deployment were not asked for. The linked specification asks for MongoDB.";
        }

        /** What the candidate hands in, from the repository's README. */
        public List<String> handIn() {
            return List.of("A pull request from candidate/solution with small commits",
                    "README with exact run and test commands",
                    "docs/DECISIONS.md, docs/AGENTIC_WORK_LOG.md (3+ verified examples), docs/PERFORMANCE.md (real benchmark)",
                    "GREENFIELD".equals(key) ? "Acceptance coverage map: requirement → test or evidence"
                            : "Issue map: ticket → reproduction → fix → regression test → commit");
        }
    }

    public static final List<Template> ALL = List.of(
            new Template("GREENFIELD", "Greenfield: build from a spec",
                    "https://github.com/CW-Codewalnut/codewalnut-catalog-greenfield",
                    "Build a product-search feature from a scaffold: turning requirements into working, verified software.",
                    "Build the secure, fast product search described in docs/SPEC.md on top of the scaffold (login and search "
                            + "start unimplemented). Work in priority order: correct auth, indexed search, a clean UI, then extras. "
                            + "Fill in docs/DECISIONS.md, docs/AGENTIC_WORK_LOG.md (at least three verified examples), "
                            + "docs/PERFORMANCE.md (real benchmark results) and an acceptance coverage map (requirement → test or "
                            + "evidence). Stop at the timebox and mark what is done, partial and outstanding. Use Claude or any AI "
                            + "tool; we review how well you deliver with it.",
                    List.of("Requirements: spec understood, priorities right (auth, indexed search, UI), honest about what's left",
                            "Working end to end (auth service, catalog search, React UI) with Docker Compose",
                            "Verification: Java unit and API tests, Playwright cases, an acceptance coverage map",
                            "Performance: indexes and pagination, real benchmark results explained in PERFORMANCE.md",
                            "Owns the AI's output: a credible agentic work log; can explain any line",
                            "Communication: README, DECISIONS.md and a clear PR with small commits")),
            new Template("REPAIR", "Repair: fix an existing app",
                    "https://github.com/CW-Codewalnut/codewalnut-catalog-repair",
                    "Diagnose ten seeded issues in an existing app, make targeted fixes and show regression-test evidence.",
                    "Take ownership of an inherited catalog app with ten tickets in docs/ISSUES.md (faulty behaviour, thin tests, "
                            + "slow search). Reproduce, prioritise security and data correctness, make targeted fixes with a "
                            + "regression test each, and don't rewrite what works. Fill in docs/DECISIONS.md, "
                            + "docs/AGENTIC_WORK_LOG.md (at least three verified examples), docs/PERFORMANCE.md (real benchmark "
                            + "results) and an issue map (ticket → reproduction → fix → test → commit). Stop at the timebox and mark "
                            + "what is done, partial and outstanding. Use Claude or any AI tool; we review how well you deliver with it.",
                    List.of("Diagnosis: real root causes, not just symptoms",
                            "Targeted fixes: minimal changes, security and data correctness first",
                            "Regression tests: one per fix (unit, API, Playwright), and they fail without it",
                            "Coverage and performance: tickets fixed, search measured with real benchmark results",
                            "Owns the AI's output: a credible agentic work log; can explain any line",
                            "Communication: issue map, DECISIONS.md and a clear PR with small commits")));

    public static Template of(String key) {
        return ALL.stream().filter(t -> t.key().equalsIgnoreCase(key)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("template: choose GREENFIELD or REPAIR"));
    }
}
