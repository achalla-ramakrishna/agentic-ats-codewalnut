package com.codewalnut.ats.bank;

import java.util.List;

/**
 * ASMT-58: what the score sheet of a coding assignment holds: the areas and their points (100 in all), and the acceptance criteria
 * of the starter repository, by their own numbers. Both assignments use the same five areas, so their scores can be read side by side.
 */
public final class CodeReviewGuide {

    private CodeReviewGuide() {}

    public record Area(String key, String label, int points, String looksAt) {}

    public record Criterion(String id, String label) {}

    private static final Area BACKEND = new Area("BACKEND", "Backend engineering", 20,
            "structure, security, validation, error handling, database queries and indexes, configuration, readable code");
    private static final Area FRONTEND = new Area("FRONTEND", "Frontend engineering", 15,
            "state and effects, debounce, stale responses, paging, loading, empty and error states, accessibility, sessions");
    private static final Area TESTING = new Area("TESTING", "Testing and verification", 20,
            "meaningful unit, HTTP, real-database and browser tests, isolation, assertions that would catch a defect, evidence of runs");
    private static final Area DELIVERY = new Area("DELIVERY", "Performance, decisions and AI", 15,
            "real benchmark and explain results, decisions and limits written down, honest work log of AI use with verified examples, commits");

    public static List<Area> areas(String template) {
        return List.of("REPAIR".equals(template)
                ? new Area("FUNCTIONAL", "Tickets fixed", 30, "each ticket's root cause found and fixed as the specification asks, nothing else broken")
                : new Area("FUNCTIONAL", "Functional correctness", 30, "behaviour the specification asks for, its edge cases included"),
                BACKEND, FRONTEND, TESTING, DELIVERY);
    }

    public static List<Criterion> criteria(String template) {
        return "REPAIR".equals(template)
                ? List.of(new Criterion("CW-01", "Invalid sign-in accepted"), new Criterion("CW-02", "Unauthorised visibility changes"),
                        new Criterion("CW-03", "Hidden products leak"), new Criterion("CW-04", "Literal name search"),
                        new Criterion("CW-05", "Category mismatches"), new Criterion("CW-06", "Paging and input bounds"),
                        new Criterion("CW-07", "Stable order"), new Criterion("CW-08", "Search does not scale"),
                        new Criterion("CW-09", "Typing and filtering"), new Criterion("CW-10", "Regression tests"))
                : List.of(new Criterion("A1", "Sign-in and tokens"), new Criterion("A2", "Roles, hide and unhide"),
                        new Criterion("A3", "Normalise, active, sort"), new Criterion("A4", "Literal prefix"),
                        new Criterion("A5", "Category"), new Criterion("A6", "Paging and total"),
                        new Criterion("A7", "Invalid or empty input"), new Criterion("A8", "Database work and speed"),
                        new Criterion("A9", "Search page"), new Criterion("A10", "Admin page and failures"));
    }
}
