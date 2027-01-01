package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.MailClient;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** ASMT-56: coding assignments sent and handed in by email, recorded with their own dates. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class RecordedCodingFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final String RECORD = "/api/v1/take-homes/recorded";
    private static final String PR = "https://github.com/example/search/pull/1";
    private static final String REPO = "https://github.com/example/search";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MailClient mailClient;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private String job;

    @BeforeEach
    void opening() throws Exception {
        job = JsonPath.read(ok(post("/api/v1/jobs"), "{\"title\":\"Recorded " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
    }

    private String call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body, int expected) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var result = mockMvc.perform(request.with(who).with(csrf()));
        return (expected == 200 ? result.andExpect(status().is2xxSuccessful()) : result.andExpect(status().is(expected)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String ok(MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(RECRUITER, request, body, 200);
    }

    private String candidate(String name) throws Exception {
        return JsonPath.read(ok(post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"" + name + "\",\"email\":\"" + name.toLowerCase()
                + ".rec." + tag + "@gmail.com\",\"stage\":\"SOURCED\"}"), "$.id");
    }

    /** handedIn: days ago; null when nothing came back. */
    private static String sent(String app, int daysAgo, Integer handedIn, String url) {
        Instant now = Instant.now();
        return "{\"applicationId\":\"" + app + "\",\"sentAt\":\"" + now.minus(Duration.ofDays(daysAgo)) + "\"" + (handedIn == null ? ""
                : ",\"handedInAt\":\"" + now.minus(Duration.ofDays(handedIn)) + "\"") + (url == null ? "" : ",\"url\":\"" + url + "\"") + "}";
    }

    private static String record(String... assignments) {
        return "{\"template\":\"GREENFIELD\",\"assignments\":[" + String.join(",", assignments) + "]}";
    }

    private String flow(String need) throws Exception {
        return ok(get("/api/v1/hiring-flow").param("jobId", job).param("need", need), null);
    }

    private static List<String> names(String json, String path) {
        return JsonPath.read(json, path);
    }

    @Test
    void whatWasSentAndHandedInByEmailShowsWithItsOwnDatesAndNobodyIsEmailed() throws Exception {
        String quiet = candidate("Quiet");
        String pull = candidate("Pull");
        String repo = candidate("Repo");
        int mails = ((FakeMailClient) mailClient).sent().size();
        String done = ok(post(RECORD), record(sent(quiet, 9, null, null), sent(pull, 19, 17, PR), sent(repo, 19, 15, REPO)));
        assertThat((Integer) JsonPath.read(done, "$.recorded")).isEqualTo(3);
        assertThat((Integer) JsonPath.read(done, "$.handedIn")).isEqualTo(2);
        assertThat(((FakeMailClient) mailClient).sent()).hasSize(mails);

        // Who never answered is still at the first step; who handed in waits for a review.
        String calls = flow("RESUME");
        assertThat(names(calls, "$.rows[*].name")).containsExactly("Quiet");
        assertThat((Integer) JsonPath.read(calls, "$.coding.sent")).isEqualTo(3);
        assertThat((Integer) JsonPath.read(calls, "$.coding.handedIn")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(calls, "$.coding.toReview")).isEqualTo(2);
        String day = ok(get("/api/v1/home/start-of-day").param("jobId", job), null);
        assertThat(names(day, "$.closest.people[*].name")).containsExactly("Pull", "Repo"); // who waits longest comes first; the last days are in the progress of the day (PIPE-67)
        assertThat((String) JsonPath.read(day, "$.closest.people[0].why[0]")).isEqualTo("Handed in the coding assignment, and nobody is reviewing it");
        assertThat(Duration.between(Instant.parse(JsonPath.read(day, "$.closest.people[0].since")), Instant.now()).toDays()).isEqualTo(17);

        String list = ok(get("/api/v1/take-homes").param("jobId", job), null);
        assertThat(names(list, "$[*].candidateName")).containsExactlyInAnyOrder("Pull", "Repo");
        assertThat(names(list, "$[?(@.candidateName=='Repo')].statusLabel")).containsExactly("Repository handed in · to review");
        assertThat(names(list, "$[*].link")).containsOnlyNulls(); // they were never given one
        String journey = ok(get("/api/v1/applications/" + quiet + "/journey"), null);
        assertThat(names(journey, "$.steps[?(@.key=='CODING')].result")).containsExactly("Sent by email, nothing handed in yet");
        assertThat(names(journey, "$.steps[?(@.key=='CODING')].state")).containsExactly("NEXT");

        // The review opens the next step, as always.
        for (String step : List.of("AI_INTERVIEW", "CALL")) {
            ok(put("/api/v1/applications/" + pull + "/steps/" + step), "{\"status\":\"PASSED\"}");
        }
        String id = names(list, "$[?(@.candidateName=='Pull')].id").getFirst();
        ok(post("/api/v1/take-homes/" + id + "/review"), "{\"verdict\":\"HIRE\",\"reason\":\"Clean and tested\"}");
        assertThat(names(flow("IN_PERSON"), "$.rows[*].name")).containsExactly("Pull");
        assertThat((Integer) JsonPath.read(flow("IN_PERSON"), "$.coding.toReview")).isEqualTo(1);
    }

    @Test
    void recordingAgainOnlyAddsWhatCameBackAndNobodyIsAskedTwice() throws Exception {
        String app = candidate("Again");
        ok(post(RECORD), record(sent(app, 9, null, null)));
        String same = ok(post(RECORD), record(sent(app, 9, null, null)));
        assertThat((Integer) JsonPath.read(same, "$.recorded")).isZero();
        assertThat((String) JsonPath.read(same, "$.skipped[0]")).isEqualTo("Again: recorded already");
        assertThat((Integer) JsonPath.read(ok(post(RECORD), record(sent(app, 9, 1, PR))), "$.handedIn")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(flow("CALL"), "$.coding.sent")).isEqualTo(1);

        int mails = ((FakeMailClient) mailClient).sent().size();
        String again = ok(post("/api/v1/take-homes"), "{\"applicationIds\":[\"" + app + "\"],\"template\":\"GREENFIELD\",\"effortHours\":4,\"dueDays\":5,"
                + "\"email\":true}");
        assertThat((Integer) JsonPath.read(again, "$.sent")).isZero();
        assertThat((String) JsonPath.read(again, "$.skipped[0]")).contains("Again: already handed in a coding assignment on ", "review it first");
        assertThat(((FakeMailClient) mailClient).sent()).hasSize(mails);
    }

    /** They are ahead of the Autopilot's own steps: it must not start them again with a Coffee Chat. */
    @Test
    void theAutopilotLeavesPeopleWhoHandedInByEmailToAPerson() throws Exception {
        ok(post(RECORD), record(sent(candidate("Handed"), 9, 7, PR)));
        String quiet = candidate("Silent");
        ok(post(RECORD), record(sent(quiet, 9, null, null)));
        ok(put("/api/v1/jobs/" + job + "/autopilot"), """
                {"enabled":true,"resumeMin":0,"chatMin":70,"interviewMin":70,"rejectBelow":40,"coffeeChat":true,"aiInterview":false,
                 "needReviewer":false,"reviewers":[],"codingTemplate":"GREENFIELD","codingRevision":"main","codingReviewer":null,
                 "interviewers":["hiring.manager@codewalnut.test"],"schedulerEmail":null,"interviewMinutes":30,"interviewersPerInterview":1,
                 "pickBySkill":false,"remindAfterDays":2,"rejectEnabled":true,"rejectAsk":true,"notifyEmails":[]}""");
        String run = ok(post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        assertThat((Integer) JsonPath.read(run, "$.done")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(run, "$.proposed")).isZero(); // an old email is no missed deadline
        String view = ok(get("/api/v1/jobs/" + job + "/autopilot"), null);
        assertThat(names(view, "$.activity[*].candidateName")).containsExactly("Silent");
    }

    @Test
    void onlyTheHiringTeamRecordsAndOnlyWhatMakesSense() throws Exception {
        String app = candidate("Checked");
        for (String who : List.of("hiring.manager", "interviewer", "people", "approver", "reviewer")) {
            call(user(who + "@codewalnut.test"), post(RECORD), record(sent(app, 3, null, null)), 403);
        }
        call(RECRUITER, post(RECORD), record(sent(app, 3, 1, null)), 400); // handed in without a link
        call(RECRUITER, post(RECORD), record(sent(app, 3, null, PR)), 400);
        call(RECRUITER, post(RECORD), record(sent(app, 3, 5, PR)), 400); // before it was sent
        call(RECRUITER, post(RECORD), record(sent(app, -1, null, null)), 400);
        call(RECRUITER, post(RECORD), record(sent(app, 3, 1, "https://example.com/work")), 400);
        call(RECRUITER, post(RECORD), record(sent(app, 3, null, null), sent(app, 3, null, null)), 400);
        call(RECRUITER, post(RECORD), record(sent(UUID.randomUUID().toString(), 3, null, null)), 404);
        assertThat((Integer) JsonPath.read(flow("CALL"), "$.coding.sent")).isZero();
    }
}
