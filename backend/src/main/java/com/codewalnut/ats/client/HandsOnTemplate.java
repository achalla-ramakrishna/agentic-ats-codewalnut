package com.codewalnut.ats.client;

import com.codewalnut.ats.client.InterviewAgent.HandsOnDraft;
import com.codewalnut.ats.client.InterviewAgent.Job;
import java.util.ArrayList;
import java.util.List;

/**
 * ASMT-50: the built-in hands-on assignment when no AI is set up (or as the AI's starting point): a realistic
 * half-day-sized feature for the role, done live with screen sharing and AI tools allowed, judged on how well the
 * candidate delivers with AI rather than whether they can code without it.
 */
public final class HandsOnTemplate {

    private HandsOnTemplate() {}

    /** How every hands-on assignment is judged: delivering quality work with AI, the way we work with clients. */
    public static final List<String> RUBRIC = List.of(
            "Plans before coding: a short plan or design up front, not straight to prompting",
            "Owns the AI's output: reviews, corrects and understands it; can explain any line",
            "Quality: correct, handles edge cases and errors, readable structure",
            "Tests: meaningful tests that run, not generated filler",
            "Engineering hygiene: small commits, a clear README and PR description, no secrets",
            "Judgment: sensible scope and trade-offs; asks or states assumptions where unclear");

    public static final List<String> WALKTHROUGH = List.of(
            "Ask them to share their screen and their AI tool, and to think out loud",
            "First 10 minutes: they read the brief and write a short plan (in the README or a note); ask what they'd ask the client",
            "While they build: watch how they prompt, and whether they read and question what the AI writes",
            "Midway: ask them to explain a piece of AI-written code and why it's right",
            "Last 15 minutes: they run the tests, show it working, and push; ask what they'd do next with more time",
            "Ask for one small change live (e.g. a new validation rule) to see how they extend their own code");

    public static HandsOnDraft draft(Job job, List<String> mustHaves) {
        CallScript.Profile p = CallScript.Profile.of(job);
        String text = ((job.title() == null ? "" : job.title()) + " " + (job.description() == null ? "" : job.description()))
                .toLowerCase(java.util.Locale.ROOT);
        boolean frontEnd = !p.javaFullStack() && text.matches("(?s).*\\b(front[ -]?end|react|angular|ui)\\b.*")
                && !text.matches("(?s).*\\b(spring|java\\b|backend|back-end|node)\\b.*");
        String stack = mustHaves.isEmpty() ? "" : " Use the role's stack where it fits: " + String.join("; ", mustHaves.stream().limit(4).toList()) + ".";
        int minutes = p.fresher() ? 75 : 90;
        if (frontEnd) {
            return new HandsOnDraft("Flight search results page",
                    "Build the results page of a flight search for a travel client. A mock API returns flights (airline, times, "
                            + "stops, price). Show them so a traveller can quickly find the best option, and make it solid enough "
                            + "to ship." + stack + " You may use Claude or any AI tool; we want to see how you deliver quality with it.",
                    List.of("Load flights from the mock API (a JSON file or a tiny fake server) and show a list",
                            "Sort by price, duration and departure time; filter by number of stops and airline",
                            "Clear loading, empty and error states",
                            "Works on a phone and a laptop; keyboard and screen-reader friendly",
                            "Tests for the sorting and filtering logic and one component test"),
                    List.of("What should happen when two flights have the same price?",
                            "Should filters be kept in the URL so a search can be shared?"),
                    deliverables(), minutes, RUBRIC, WALKTHROUGH);
        }
        if (p.javaFullStack() || text.matches("(?s).*\\b(java|spring|backend|back-end)\\b.*")) {
            List<String> req = new ArrayList<>(List.of(
                    "A REST API (Spring Boot) to list meeting rooms, see a room's free slots for a day, book a slot and cancel a booking",
                    "No double booking, even when two people book the same slot at once",
                    "Validation with clear error responses (bad times, past dates, unknown room)",
                    "A database (H2 or Postgres) with a schema you'd be happy to grow",
                    "Tests for the booking rules and at least one API test"));
            if (p.javaFullStack()) {
                req.add("A small React or Angular page to pick a room and a day, see free slots and book one");
            }
            return new HandsOnDraft("Meeting-room booking service",
                    "Build the core of a meeting-room booking service for a client's office. People pick a room and a time "
                            + "slot and book it; they can cancel their own bookings. Make it correct and solid enough to ship."
                            + stack + " You may use Claude or any AI tool; we want to see how you deliver quality with it.",
                    req,
                    List.of("Should bookings snap to 30-minute slots or allow any start time?",
                            "Who may cancel a booking, and until when?",
                            "How should time zones be handled for an office in one city?"),
                    deliverables(), minutes, RUBRIC, WALKTHROUGH);
        }
        return new HandsOnDraft("Expense splitter",
                "Build a small service that lets a group of friends record shared expenses and see who owes whom, with the "
                        + "fewest payments to settle up. Make it correct and solid enough to ship." + stack
                        + " You may use Claude or any AI tool; we want to see how you deliver quality with it.",
                List.of("Create a group, add people, and record an expense paid by one person and split between some members",
                        "Show each person's balance and a settle-up plan with the fewest payments",
                        "Handle rounding (e.g. ₹100 split three ways) so balances always add up to zero",
                        "Validation with clear errors",
                        "Tests for the balance and settle-up logic"),
                List.of("Should unequal splits (by percentage or shares) be supported?",
                        "How should currencies be handled if a trip spans two countries?"),
                deliverables(), minutes, RUBRIC, WALKTHROUGH);
    }

    private static List<String> deliverables() {
        return List.of("A Git repository (GitHub link) with a history of small commits, not one big commit",
                "A README: how to run it and its tests, your approach, trade-offs and what you'd do next",
                "How you used AI: the key prompts or your session log, and your CLAUDE.md or rules file if you used one",
                "A short PR-style description of the change");
    }
}
