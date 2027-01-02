package com.codewalnut.ats.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** PIPE-56: what waits for the signed-in person, for their Home page. */
public final class HomeDtos {

    private HomeDtos() {}

    /** link: a page in ATS Grove; action: the words on its button. */
    public record Todo(String title, String detail, String link, String action) {}

    /** total: how many there are; items: the first few. more: the page with all of them. */
    public record Group(String kind, String title, int total, List<Todo> items, String more) {}

    public record Home(List<Group> groups) {}

    /**
     * PIPE-59: someone to take forward today. why: the reasons, most important first; since: when they started to wait. next: the
     * step the hiring team starts now; null when the action is a page to open (link).
     * emailedAt: new people only, when we last emailed them from the app.
     */
    public record Person(UUID applicationId, String name, String phone, UUID jobId, String jobTitle, List<String> why, Instant since,
            String next, String action, String link, Instant emailedAt) {

        public Person because(List<String> reasons) {
            return new Person(applicationId, name, phone, jobId, jobTitle, reasons, since, next, action, link, emailedAt);
        }

        public Person emailed(Instant at) {
            return new Person(applicationId, name, phone, jobId, jobTitle, why, since, next, action, link, at);
        }
    }

    /** total: how many there are; people: the first ones. */
    public record People(int total, List<Person> people) {}

    /** closest: nearest to an offer first; fresh: the best matching résumés nobody called yet; contacted: left out, spoken to lately. */
    public record StartOfDay(People closest, People fresh, int contacted) {}

    /**
     * PIPE-65: someone something happened to today, or lately without an answer yet. what: each thing, in order; outcome: its result in
     * one or two words, null: none yet;
     * next (PIPE-66): what has to happen next and who does it, empty once they are out.
     * step (PIPE-67): the hiring step whose status can change on Home, null: none, as they are out, have joined or have an offer; feedback:
     * the page of the feedback form this person may still fill in, null: none; note: the last one somebody of the team wrote.
     * status and tone (PIPE-69): how they stand, as in the daily update, and its colour; starts: when they can start, null: not known.
     * PIPE-72: actions: what to press for what comes next, the most important first; reject: rejecting them is the other way on; turn: who has
     * to act, US, CANDIDATE, BOOKED, NOBODY or OUT; distance: how far from an offer, the nearest lowest; asked: they wait for an answer to an
     * email; score: the AI's for their code, of 100, null: none; since: when they started to wait;
     * passed (PIPE-73): the hiring steps somebody said they passed; glance (PIPE-74): what a decision about them needs;
     * late (INT-60): they have been at their step longer than it may take.
     */
    public record DayPerson(UUID applicationId, String name, String phone, UUID jobId, String jobTitle, String status, String tone, List<String> what, String outcome,
            List<String> next, String step, String feedback, String starts, DayNote note, List<DayAction> actions, boolean reject, String turn, int distance,
            boolean asked, Integer score, Instant since, List<String> passed, Glance glance, boolean late) {}

    /**
     * PIPE-74: steps: the five hiring steps in order, each with where it stands; background: years, role and place in one line, null: not
     * known; fits: why they suit the opening; risks: what to know before deciding; joins: how soon they can start, null: not known;
     * best (PIPE-75): of 100, by résumé match, projects or code, and how soon they can join: only for the order; resume: null without one.
     */
    public record Glance(List<GlanceStep> steps, String background, List<String> fits, List<String> risks, String joins, int best, ResumeFile resume) {}

    /** PIPE-78: their résumé to open; made: the ATS wrote it from the job portal's details (INT-62). */
    public record ResumeFile(UUID id, boolean made) {}

    /**
     * state: DONE, NOW, NEXT, SKIPPED or FAILED; text: how the step stands, with the score when there is one; link (PIPE-78): everything
     * about it, a page or a file in ATS Grove or the work on GitHub, null: nothing to open yet.
     */
    public record GlanceStep(String step, String state, String text, String link) {
        public GlanceStep(String step, String state, String text) {
            this(step, state, text, null);
        }

        public GlanceStep withLink(String to) {
            return new GlanceStep(step, state, text, to);
        }
    }

    /** label: the words on the button; start: the hiring step whose form it opens, else link: a page in ATS Grove; neither: the step was passed. */
    public record DayAction(String label, String start, String link) {}

    /** by: their email. */
    public record DayNote(String text, String by, Instant at) {}

    /** total: how many there are; people: the first ones. */
    public record DayPeople(int total, List<DayPerson> people) {}

    /**
     * PIPE-65: today so far, in India time. The numbers count people, except calls and AI interviews, which count each one.
     * closest (PIPE-72): everyone else who is on the way to an offer and waits for us, or was asked for free times.
     */
    public record Progress(LocalDate day, int calls, int aiInterviews, int handedIn, int assignmentsSent, int rejected, DayPeople waiting, DayPeople others,
            DayPeople closest) {}
}
