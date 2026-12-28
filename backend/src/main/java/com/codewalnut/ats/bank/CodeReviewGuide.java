package com.codewalnut.ats.bank;

import java.util.List;
import java.util.stream.IntStream;

/**
 * ASMT-58, ASMT-59: CodeWalnut's scoring standard for coding assignments: five areas that add up to 100, each made of sub-points with
 * their own weight, and the acceptance criteria of the starter repository by their own numbers. Changing a weight or what a sub-point
 * looks at is a new standard: change {@link #STANDARD} with it, as scores are only compared within one.
 */
public final class CodeReviewGuide {

    /** Printed on every sheet. Sheets from before the sub-points have none. */
    public static final String STANDARD = "December 2026";

    private CodeReviewGuide() {}

    /** key: how the AI and the app name it; its points are those of its parts. */
    public record Area(String key, String label, List<Part> parts) {
        public int points() {
            return parts.stream().mapToInt(Part::points).sum();
        }
    }

    /** id: the number on the sheet, e.g. 1.4. */
    public record Part(String id, String label, int points, String looksAt) {}

    public record Criterion(String id, String label) {}

    private record Weight(String label, int points, String looksAt) {}

    private static Area area(int number, String key, String label, Weight... parts) {
        return new Area(key, label, IntStream.range(0, parts.length)
                .mapToObj(i -> new Part(number + "." + (i + 1), parts[i].label(), parts[i].points(), parts[i].looksAt())).toList());
    }

    private static final Area REQUIREMENTS = area(1, "REQUIREMENTS", "Requirements and correctness",
            new Weight("Literal prefix and normalisation", 8, "case and whitespace normalisation; special characters taken literally, no unintended regex or "
                    + "substring match: A+B finds names that start with A+B"),
            new Weight("Active and category filters", 6, "only active results, exact category, combinations, valid categories"),
            new Weight("Input validation", 6, "defaults, empty search, invalid page, size and category, upper limits, the right error responses"),
            new Weight("Ordering, paging and total", 7, "a stable order with a tie-breaker (nameKey, then _id), paging in the database, the right total and last "
                    + "page: a page of equal names neither skips nor repeats a record"),
            new Weight("API response contract", 3, "the agreed fields, types, status codes and response shape"));

    private static final Area TICKETS = new Area("REQUIREMENTS", "Tickets fixed",
            IntStream.range(0, tickets().size()).mapToObj(i -> new Part("1." + (i + 1), tickets().get(i).id() + " " + tickets().get(i).label(), 3,
                    "the ticket's root cause found and fixed as the specification asks, and nothing else broken by it")).toList());

    private static final Area BACKEND = area(2, "BACKEND", "Backend engineering and code quality",
            new Weight("Architecture and separation", 5, "clear work for controller, service, repository and DTO; dependency injection"),
            new Weight("Database query implementation", 5, "the database does the filters, order, count and limited page; nothing fetches every record to filter in memory"),
            new Weight("Clean, maintainable code", 4, "naming, small methods with one job, constants, little repetition, decisions that can be read"),
            new Weight("Validation, exceptions and logging", 4, "input checked at the edge, failures handled and never swallowed, fitting log levels, nothing sensitive in "
                    + "logs: catching every exception and returning an empty list hides a production failure"),
            new Weight("Security and configuration", 2, "safe handling of input, no credentials in the repository, sensible local configuration"));

    private static final Area FRONTEND = area(3, "FRONTEND", "Frontend engineering and usability",
            new Weight("Search, filters and pagination", 6, "correct requests, debounce or the like, back to the first page when the search or a filter changes, limits and "
                    + "navigation handled"),
            new Weight("State and failure handling", 4, "correct loading, empty and error states; a slow answer for 'a' never replaces the one for 'apple'"),
            new Weight("Usability and accessibility", 3, "labels, keyboard use, feedback, a readable layout on small screens"),
            new Weight("Maintainability", 2, "clear components, one owner for each piece of state, API calls in one place, no needless rendering"));

    private static final Area TESTING = area(4, "TESTING", "Testing and verification",
            new Weight("Unit tests", 5, "rules and validation, edge cases, assertions that mean something"),
            new Weight("API and database integration tests", 6, "real database and query behaviour, the HTTP contract, fixed test data; other tests that prove the same count too"),
            new Weight("Frontend tests", 3, "interactions, filters, paging and error states"),
            new Weight("End-to-end and regression tests", 4, "browser, API and database together or proof that fits the scope; a regression test for a critical failure or edge case"),
            new Weight("Reproducibility and evidence of runs", 2, "clean setup, commands that can be run, tests that don't depend on each other, output of a run seen or linked"));

    private static final Area DELIVERY = area(5, "DELIVERY", "Performance, decisions and AI engineering",
            new Weight("Index design and execution plans", 5, "indexes that match the filters and the order; where feasible, explain output with keys and documents examined and no "
                    + "avoidable blocking sort"),
            new Weight("Measured performance", 4, "a workload that can be repeated, the size of the data, the spread of response times such as p95, count against page cost, "
                    + "bottlenecks; no claims without support"),
            new Weight("Specification, decisions and trade-offs", 3, "requirements traced to code; design choices, alternatives, limits and assumptions written down"),
            new Weight("Agentic practice and human verification", 3, "an honest account of AI use, having used none included; context, guardrails, what was accepted or corrected, "
                    + "checks of their own. Using no AI costs nothing"));

    public static List<Area> areas(String template) {
        return List.of("REPAIR".equals(template) ? TICKETS : REQUIREMENTS, BACKEND, FRONTEND, TESTING, DELIVERY);
    }

    public static List<Criterion> criteria(String template) {
        return "REPAIR".equals(template) ? tickets()
                : List.of(new Criterion("A1", "Sign-in and tokens"), new Criterion("A2", "Roles, hide and unhide"),
                        new Criterion("A3", "Normalise, active, sort"), new Criterion("A4", "Literal prefix"),
                        new Criterion("A5", "Category"), new Criterion("A6", "Paging and total"),
                        new Criterion("A7", "Invalid or empty input"), new Criterion("A8", "Database work and speed"),
                        new Criterion("A9", "Search page"), new Criterion("A10", "Admin page and failures"));
    }

    private static List<Criterion> tickets() {
        return List.of(new Criterion("CW-01", "Invalid sign-in accepted"), new Criterion("CW-02", "Unauthorised visibility changes"),
                new Criterion("CW-03", "Hidden products leak"), new Criterion("CW-04", "Literal name search"),
                new Criterion("CW-05", "Category mismatches"), new Criterion("CW-06", "Paging and input bounds"),
                new Criterion("CW-07", "Stable order"), new Criterion("CW-08", "Search does not scale"),
                new Criterion("CW-09", "Typing and filtering"), new Criterion("CW-10", "Regression tests"));
    }
}
