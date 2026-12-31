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
     */
    public record DayPerson(UUID applicationId, String name, String phone, String jobTitle, String status, String tone, List<String> what, String outcome,
            List<String> next, String step, String feedback, String starts, DayNote note) {}

    /** by: their email. */
    public record DayNote(String text, String by, Instant at) {}

    /** total: how many there are; people: the first ones. */
    public record DayPeople(int total, List<DayPerson> people) {}

    /** PIPE-65: today so far, in India time. The numbers count people, except calls and AI interviews, which count each one. */
    public record Progress(LocalDate day, int calls, int aiInterviews, int handedIn, int assignmentsSent, int rejected, DayPeople waiting, DayPeople others) {}
}
