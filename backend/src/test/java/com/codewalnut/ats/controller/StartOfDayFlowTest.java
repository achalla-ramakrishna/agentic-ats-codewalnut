package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** PIPE-59: who the hiring team contacts first today, and why. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class StartOfDayFlowTest {

    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private String job;
    private String aiInterview;

    @BeforeEach
    void opening() throws Exception {
        job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Day " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
    }

    private String call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body, int expected) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var result = mockMvc.perform(request.with(who).with(csrf()));
        return (expected == 200 ? result.andExpect(status().is2xxSuccessful()) : result.andExpect(status().is(expected)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(who, request, body, 200);
    }

    /** Their own: one phone number is one candidate. */
    private String phone(String name) {
        return "9" + String.format("%09d", Math.floorMod((tag + name).hashCode(), 1_000_000_000));
    }

    private String candidate(String name) throws Exception {
        return JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"" + name + "\",\"email\":\""
                + name.toLowerCase() + ".day." + tag + "@gmail.com\",\"phone\":\"" + phone(name) + "\",\"stage\":\"SOURCED\"}"), "$.id");
    }

    private void passed(String app, String step) throws Exception {
        ok(RECRUITER, put("/api/v1/applications/" + app + "/steps/" + step), "{\"status\":\"PASSED\"}");
    }

    private void fit(String app, int percent) {
        jdbc.update("INSERT INTO candidate_insight (id, application_id, status, fit_percent, company_id) SELECT UUID_TO_BIN(UUID()), id, 'DONE', ?, "
                + "company_id FROM application WHERE id = UUID_TO_BIN(?)", percent, app);
    }

    private void profile(String app, int percent) {
        jdbc.update("UPDATE application SET portal_profile = ? WHERE id = UUID_TO_BIN(?)", "{\"source\":\"Naukri\",\"experience\":\"6 Years\","
                + "\"skills\":[],\"noticePeriod\":\"15 Days or less\",\"matchPercent\":" + percent + "}", app);
    }

    private void emailed(String app, int daysAgo, boolean email, String author) {
        jdbc.update("INSERT INTO message (id, application_id, channel, author_type, author_email, body, emailed, created_at, company_id) SELECT "
                + "UUID_TO_BIN(UUID()), id, 'CANDIDATE', ?, 'recruiter@codewalnut.test', 'Hello', ?, ?, company_id FROM application WHERE id = UUID_TO_BIN(?)",
                author, email, java.sql.Timestamp.from(Instant.now().minus(Duration.ofDays(daysAgo))), app);
    }

    /** Took the AI interview that many days ago and got this score; nobody has reviewed it. */
    private void tookAiInterview(String app, int score, int daysAgo, String reviewer) throws Exception {
        if (aiInterview == null) {
            aiInterview = JsonPath.read(ok(RECRUITER, post("/api/v1/ai-interviews"), "{\"jobId\":\"" + job + "\",\"durationMinutes\":60}"),
                    "$.interview.summary.id");
        }
        String sent = ok(RECRUITER, post("/api/v1/ai-interviews/coffee-chats"), "{\"applicationIds\":[\"" + app + "\"],\"dueDays\":2,\"sendEmail\":false}");
        jdbc.update("UPDATE assessment_invite SET assessment_id = UUID_TO_BIN(?), status = 'SUBMITTED', submitted_at = ?, evaluation = 'DONE', ai_score = ?, "
                        + "assigned_reviewer_email = ?, evaluation_json = ? WHERE id = UUID_TO_BIN(?)", aiInterview,
                java.sql.Timestamp.from(Instant.now().minus(Duration.ofDays(daysAgo))), score, reviewer,
                "{\"usesAi\":true,\"model\":\"fake\",\"review\":{\"areas\":[],\"phases\":[],\"summary\":\"\",\"strengths\":[],\"toCheck\":[],"
                        + "\"noticePeriod\":\"30 days\",\"expectedSalary\":\"25 LPA\"}}", JsonPath.<String>read(sent, "$.sent[0]"));
    }

    private String day() throws Exception {
        return ok(RECRUITER, get("/api/v1/home/start-of-day").param("jobId", job), null);
    }

    private static List<String> names(String day, String list) {
        return JsonPath.read(day, "$." + list + ".people[*].name");
    }

    @Test
    void theNearestToAnOfferComeFirstWithTheReasonAndTheNextStep() throws Exception {
        String called = candidate("Called");
        passed(called, "CALL");
        String coded = candidate("Coded");
        passed(coded, "CODING");
        String weak = candidate("Weak");
        tookAiInterview(weak, 41, 11, null);
        String good = candidate("Good");
        tookAiInterview(good, 72, 11, null);
        String better = candidate("Better");
        tookAiInterview(better, 88, 9, "reviewer@codewalnut.test"); // the last days' are in the progress of the day (PIPE-67)
        String met = candidate("Met");
        passed(met, "IN_PERSON");
        String chosen = candidate("Chosen");
        passed(chosen, "AI_INTERVIEW");

        String day = day();
        assertThat(names(day, "closest")).containsExactly("Met", "Coded", "Chosen", "Better", "Good", "Called");
        assertThat((Integer) JsonPath.read(day, "$.closest.total")).isEqualTo(6);
        assertThat((List<String>) JsonPath.read(day, "$.closest.people[*].action")).containsExactly("Book HR round", "Book interview", "Send assignment",
                "See the answers", "See the answers", "Send AI interview");
        assertThat((List<String>) JsonPath.read(day, "$.closest.people[*].next")).containsExactly("HR", "IN_PERSON", "CODING", null, null, "AI_INTERVIEW");
        assertThat((List<String>) JsonPath.read(day, "$.closest.people[0].why")).containsExactly("Passed the in person interview");
        assertThat((List<String>) JsonPath.read(day, "$.closest.people[3].why")).containsExactly(
                "Did well in the AI interview, waiting for reviewer's review", "AI interview 88", "Notice: 30 days");
        assertThat((List<String>) JsonPath.read(day, "$.closest.people[4].why")).first().isEqualTo("Did well in the AI interview, and nobody is reviewing it");
        assertThat((String) JsonPath.read(day, "$.closest.people[4].link")).startsWith("/ai-reviews/");
        assertThat((String) JsonPath.read(day, "$.closest.people[0].phone")).contains(phone("Met"));
        assertThat(day).doesNotContain("25 LPA"); // no pay on Home (OFR-14)
        assertThat(names(day, "fresh")).isEmpty(); // no résumé score: nothing says they fit
    }

    @Test
    void newPeopleAreListedByHowWellTheirResumeFits() throws Exception {
        String fair = candidate("Fair");
        fit(fair, 49);
        String strong = candidate("Strong");
        fit(strong, 91);
        String ok = candidate("Okay");
        fit(ok, 50);
        String day = day();
        assertThat(names(day, "fresh")).containsExactly("Strong", "Okay");
        assertThat((List<String>) JsonPath.read(day, "$.fresh.people[0].why")).containsExactly("Résumé match 91%", "No résumé yet");
        assertThat((String) JsonPath.read(day, "$.fresh.people[0].next")).isEqualTo("CALL");
        assertThat(names(day, "closest")).isEmpty();
    }

    /** Most people come from a job portal without a résumé on file: the portal's profile says how well they fit (PIPE-16). */
    @Test
    void withoutAResumeTheImportedProfileCounts() throws Exception {
        String imported = candidate("Imported");
        profile(imported, 85);
        String both = candidate("Both");
        profile(both, 99);
        fit(both, 60);
        profile(candidate("Poor"), 30);
        String day = day();
        assertThat(names(day, "fresh")).containsExactly("Imported", "Both");
        assertThat((List<String>) JsonPath.read(day, "$.fresh.people[0].why")).containsExactly("Naukri match 85%", "No résumé yet", "6 Years", "Notice: 15 Days or less");
        assertThat((List<String>) JsonPath.read(day, "$.fresh.people[1].why")).first().isEqualTo("Résumé match 60%"); // the résumé says more
    }

    /** PIPE-75: of people who fit about as well, those with good projects come first, then those who can join soon. */
    @Test
    void newPeopleWithGoodProjectsAndAShortNoticeComeFirst() throws Exception {
        String soon = candidate("Soon");
        profile(soon, 80);
        String built = candidate("Built");
        fit(built, 78);
        jdbc.update("UPDATE candidate_insight SET data = ? WHERE application_id = UUID_TO_BIN(?)",
                "{\"projects\":[{\"name\":\"Ordering system\",\"summary\":\"Java with Spring Boot, React and Kafka\"}]}", built);
        jdbc.update("UPDATE job_opening SET description = 'Java, Spring Boot, React and Kafka' WHERE id = (SELECT job_id FROM application WHERE id = UUID_TO_BIN(?))", built);
        String plain = candidate("Plain");
        fit(plain, 82);
        String best = candidate("Best");
        fit(best, 99);
        String day = day();
        assertThat(names(day, "fresh")).containsExactly("Built", "Soon", "Best", "Plain");
        assertThat((List<String>) JsonPath.read(day, "$.fresh.people[0].why")).containsExactly("Résumé match 78%", "Good projects: Ordering system (Spring Boot, React, Kafka, Java)");
    }

    /** Whoever calls them knows we wrote before, also about another opening; the candidate's own messages don't count. */
    @Test
    void newPeopleSayWhenWeLastEmailedThem() throws Exception {
        String here = candidate("Here");
        profile(here, 90);
        emailed(here, 9, true, "STAFF");
        emailed(here, 5, true, "STAFF");
        emailed(here, 3, false, "STAFF"); // written in the app only
        emailed(here, 3, true, "CANDIDATE");
        String elsewhere = candidate("Elsewhere");
        profile(elsewhere, 80);
        String other = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Other " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String second = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + other + "/applications"), "{\"name\":\"Elsewhere\",\"email\":\"elsewhere.day."
                + tag + "@gmail.com\",\"phone\":\"" + phone("Elsewhere") + "\",\"stage\":\"SOURCED\"}"), "$.id");
        emailed(second, 7, true, "STAFF");
        String never = candidate("Never");
        profile(never, 70);

        String day = day();
        assertThat(names(day, "fresh")).containsExactly("Here", "Elsewhere", "Never");
        List<String> at = JsonPath.read(day, "$.fresh.people[*].emailedAt");
        assertThat(Math.round(Duration.between(Instant.parse(at.get(0)), Instant.now()).toHours() / 24.0)).isEqualTo(5);
        assertThat(Math.round(Duration.between(Instant.parse(at.get(1)), Instant.now()).toHours() / 24.0)).isEqualTo(7);
        assertThat(at.get(2)).isNull();
        // A coding assignment sent from someone's own mailbox counts too (ASMT-56).
        ok(RECRUITER, post("/api/v1/take-homes/recorded"), "{\"template\":\"GREENFIELD\",\"assignments\":[{\"applicationId\":\"" + never
                + "\",\"sentAt\":\"" + Instant.now().minus(Duration.ofDays(4)) + "\"}]}");
        at = JsonPath.read(day(), "$.fresh.people[*].emailedAt");
        assertThat(Duration.between(Instant.parse(at.get(2)), Instant.now()).toDays()).isEqualTo(4);
    }

    /** Handed it in that many days ago; the AI gave this score, or couldn't open the code (score null). */
    private String handedIn(String name, Integer score, int daysAgo) throws Exception {
        String app = candidate(name);
        ok(RECRUITER, post("/api/v1/take-homes/recorded"), "{\"template\":\"GREENFIELD\",\"assignments\":[{\"applicationId\":\"" + app + "\",\"sentAt\":\""
                + Instant.now().minus(Duration.ofDays(daysAgo + 2)) + "\",\"handedInAt\":\"" + Instant.now().minus(Duration.ofDays(daysAgo))
                + "\",\"url\":\"https://github.com/example/" + name.toLowerCase() + tag + "/pull/1\"}]}");
        jdbc.update("INSERT INTO code_review (id, take_home_id, status, problem, sheet_json, requested_at, finished_at, version, company_id) SELECT "
                + "UUID_TO_BIN(UUID()), id, ?, ?, ?, NOW(6), ?, 1, company_id FROM take_home WHERE application_id = UUID_TO_BIN(?)", score == null ? "BLOCKED" : "DONE",
                score == null ? "The repository is private" : null, score == null ? null : "{\"score\":" + score + ",\"most\":100,\"scores\":[],\"warnings\":[],\"workUrl\":\"https://github.com/example/x/pull/1\"}",
                score == null ? null : java.sql.Timestamp.from(Instant.now()), app);
        return app;
    }

    /** PIPE-71: the AI's score says whom to speak to; the work isn't "waiting for a review" any more. */
    @Test
    void goodCodeMeansSpeakingToThemBestScoreFirst() throws Exception {
        handedIn("Fair", 62, 12);
        handedIn("Closed", null, 14);
        String good = handedIn("Good", 70, 12);
        String best = handedIn("Best", 91, 9);
        passed(good, "CALL");
        String day = day();
        assertThat(names(day, "closest")).containsExactly("Best", "Good", "Fair", "Closed");
        assertThat((List<String>) JsonPath.read(day, "$.closest.people[*].action")).containsExactly("Arrange the call", "Book interview", "Open the review",
                "Open the review");
        assertThat((List<String>) JsonPath.read(day, "$.closest.people[*].why[0]")).containsExactly(
                "Coding assignment 91/100 from the AI, nobody has spoken to them", "Coding assignment 70/100 from the AI", "Coding assignment 62/100 from the AI",
                "Handed in the coding assignment, but the AI couldn't review it");

        // Once a call is booked nobody has to contact them.
        ok(RECRUITER, post("/api/v1/applications/" + best + "/interviews/log"), "{\"startAt\":\"" + Instant.now().minus(Duration.ofHours(2))
                + "\",\"durationMinutes\":15,\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\"interviewer@codewalnut.test\"],\"round\":\"SCREENING\"}");
        assertThat((List<String>) JsonPath.read(day(), "$.closest.people[?(@.name=='Best')].action")).containsExactly("Book interview");
        jdbc.update("UPDATE interview SET start_at = NOW(6) + INTERVAL 1 DAY, end_at = NOW(6) + INTERVAL 25 HOUR WHERE application_id = UUID_TO_BIN(?)", best);
        assertThat(names(day(), "closest")).containsExactly("Good", "Fair", "Closed");
    }

    @Test
    void someoneSpokenToIsLeftOutForTwoDays() throws Exception {
        String app = candidate("Spoken");
        passed(app, "CALL");
        assertThat(names(day(), "closest")).containsExactly("Spoken");
        ok(RECRUITER, post("/api/v1/applications/" + app + "/contacts"), "{\"how\":\"CALL\",\"note\":\"Calls back on Friday\"}");
        String after = day();
        assertThat(names(after, "closest")).isEmpty();
        assertThat((Integer) JsonPath.read(after, "$.contacted")).isEqualTo(1);
        jdbc.update("UPDATE application_event SET created_at = ? WHERE application_id = UUID_TO_BIN(?) AND type = 'CONTACT_LOGGED'",
                java.sql.Timestamp.from(Instant.now().minus(Duration.ofDays(3))), app);
        assertThat(names(day(), "closest")).containsExactly("Spoken");
    }

    /** Nobody who is out, on hold, about to be turned down, or in an opening that isn't open. */
    @Test
    void peopleWhoAreNotInPlayAreNotListed() throws Exception {
        String held = candidate("Held");
        passed(held, "CALL");
        String out = candidate("Out");
        passed(out, "CALL");
        String failed = candidate("Failed");
        ok(RECRUITER, put("/api/v1/applications/" + failed + "/steps/CALL"), "{\"status\":\"NOT_PASSED\",\"note\":\"No Java yet\"}");
        String proposed = candidate("Proposed");
        passed(proposed, "CALL");
        String stays = candidate("Stays");
        passed(stays, "CALL");
        ok(RECRUITER, patch("/api/v1/applications/" + held + "/stage"), "{\"stage\":\"ON_HOLD\",\"note\":\"Back in March\"}");
        ok(RECRUITER, patch("/api/v1/applications/" + out + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Took another job\"}");
        jdbc.update("INSERT INTO autopilot_action (id, job_id, application_id, kind, status, created_at, company_id) SELECT UUID_TO_BIN(UUID()), job_id, id, "
                + "'REJECT', 'PROPOSED', NOW(6), company_id FROM application WHERE id = UUID_TO_BIN(?)", proposed);
        assertThat(names(day(), "closest")).containsExactly("Stays");
        ok(RECRUITER, patch("/api/v1/jobs/" + job), "{\"status\":\"CLOSED\"}");
        assertThat(names(day(), "closest")).isEmpty();
    }

    /** PIPE-59: what the Autopilot suggested before they handed in their work or passed a step doesn't hide them any more. */
    @Test
    void anOldSuggestionToRejectHidesNobodyWhoWentOn() throws Exception {
        String good = handedIn("Late", 85, 12);
        String nothing = handedIn("Before", 80, 12);
        String spoken = candidate("Called");
        String never = candidate("Never");
        for (String app : List.of(good, nothing, spoken, never)) {
            jdbc.update("INSERT INTO autopilot_action (id, job_id, application_id, kind, status, created_at, company_id) SELECT UUID_TO_BIN(UUID()), job_id, id, "
                    + "'REJECT', 'PROPOSED', ?, company_id FROM application WHERE id = UUID_TO_BIN(?)",
                    java.sql.Timestamp.from(Instant.now().minus(Duration.ofDays(app.equals(nothing) ? 11 : 13))), app);
        }
        assertThat(names(day(), "closest")).containsExactly("Late");
        passed(spoken, "CALL");
        assertThat(names(day(), "closest")).containsExactly("Late", "Called");
    }

    /** The day also starts with who holds which interview: everyone's for the hiring team, their own for other people (PIPE-56). */
    @Test
    void theHiringTeamSeesEveryInterviewOfTheDay() throws Exception {
        String app = candidate("Booked");
        jdbc.update("INSERT INTO interview (id, application_id, title, start_at, end_at, time_zone, interviewer_emails, status, organizer_email, "
                        + "interview_round, created_at, company_id) SELECT UUID_TO_BIN(UUID()), id, ?, ?, ?, 'Asia/Kolkata', 'interviewer@codewalnut.test', 'SCHEDULED', "
                        + "'recruiter@codewalnut.test', 'IN_PERSON', NOW(6), company_id FROM application WHERE id = UUID_TO_BIN(?)", "Interview " + tag,
                java.sql.Timestamp.from(Instant.now().plus(Duration.ofMinutes(5))), java.sql.Timestamp.from(Instant.now().plus(Duration.ofHours(1))), app);
        String team = ok(RECRUITER, get("/api/v1/home"), null);
        assertThat((List<String>) JsonPath.read(team, "$.groups[?(@.kind=='INTERVIEWS')].title")).containsExactly("Interviews today and tomorrow");
        String mine = ok(INTERVIEWER, get("/api/v1/home"), null);
        assertThat((List<String>) JsonPath.read(mine, "$.groups[?(@.kind=='INTERVIEWS')].title")).containsExactly("Your interviews today and tomorrow");
        assertThat(mine).doesNotContain(" · with ");
        jdbc.update("DELETE FROM interview WHERE title = ?", "Interview " + tag);
    }

    /** Only the people who start the steps: not hiring managers, interviewers, HR, Finance or reviewers. */
    @Test
    void onlyTheHiringTeamSeesTheList() throws Exception {
        for (String who : List.of("hiring.manager", "interviewer", "people", "approver", "reviewer")) {
            call(user(who + "@codewalnut.test"), get("/api/v1/home/start-of-day"), null, 403);
        }
        ok(ADMIN, get("/api/v1/home/start-of-day"), null);
        ok(RECRUITER, get("/api/v1/home/start-of-day"), null);
    }
}
