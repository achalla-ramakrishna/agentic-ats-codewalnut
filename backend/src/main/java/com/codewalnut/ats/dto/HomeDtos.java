package com.codewalnut.ats.dto;

import java.time.Instant;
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
}
