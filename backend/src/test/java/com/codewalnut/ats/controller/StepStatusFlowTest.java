package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeMailClient;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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

/** PIPE-58: the hiring team says how a step went, and the candidate goes on. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class StepStatusFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final RequestPostProcessor HR = user("people@codewalnut.test");
    private static final RequestPostProcessor FINANCE = user("approver@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private FakeMailClient outbox;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private String job;
    private String app;

    @BeforeEach
    void candidate() throws Exception {
        job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Status " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        app = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"Asha Status " + tag + "\",\"email\":\"asha.st."
                + tag + "@gmail.com\",\"stage\":\"SOURCED\"}"), "$.id");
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

    private static String body(String status, String note) {
        return "{\"status\":\"" + status + "\"" + (note == null ? "" : ",\"note\":\"" + note + "\"") + "}";
    }

    private String url(String step) {
        return "/api/v1/applications/" + app + "/steps/" + step;
    }

    private void mark(String step, String status) throws Exception {
        ok(RECRUITER, put(url(step)), body(status, null));
    }

    private String journey() throws Exception {
        return ok(RECRUITER, get("/api/v1/applications/" + app + "/journey"), null);
    }

    private static List<String> states(String journey) {
        return JsonPath.read(journey, "$.steps[*].state");
    }

    private String readyFor() throws Exception {
        List<String> next = JsonPath.read(ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job).param("q", "Asha Status " + tag), null), "$.rows[*].next");
        assertThat(next).hasSize(1);
        return next.get(0) == null ? "waiting" : next.get(0);
    }

    private String held(String round) throws Exception {
        return JsonPath.read(ok(RECRUITER, post("/api/v1/applications/" + app + "/interviews/log"), "{\"startAt\":\""
                + Instant.now().minus(Duration.ofHours(2)) + "\",\"durationMinutes\":15,\"timeZone\":\"Asia/Kolkata\","
                + "\"interviewerEmails\":[\"interviewer@codewalnut.test\"],\"round\":\"" + round + "\"}"), "$.id");
    }

    private void answer(String interview, String decision) throws Exception {
        ok(INTERVIEWER, put("/api/v1/interviews/" + interview + "/feedback"), "{\"attendance\":\"HELD\",\"ratings\":[{\"competency\":\"Communication\","
                + "\"rating\":3}],\"recommendation\":\"" + decision + "\",\"reason\":\"Clear and keen\"}");
    }

    private List<Map<String, Object>> hrToBook() throws Exception {
        return JsonPath.read(ok(HR, get("/api/v1/interviews/hr-to-book"), null), "$[?(@.applicationId=='" + app + "')]");
    }

    @Test
    void aCallMadeByPhoneIsMarkedPassedAndTheNextStepOpens() throws Exception {
        ok(RECRUITER, put(url("CALL")), body("PASSED", "Spoke by phone, free from January"));
        String j = journey();
        assertThat(states(j)).startsWith("NEXT", "NEXT", "DONE", "NEXT", "NEXT", "NEXT");
        assertThat((String) JsonPath.read(j, "$.steps[2].mark")).isEqualTo("PASSED");
        assertThat((String) JsonPath.read(j, "$.steps[2].who")).isNotBlank();
        assertThat((String) JsonPath.read(j, "$.step")).isEqualTo("15 min call · Passed");
        assertThat((String) JsonPath.read(j, "$.waitingOn")).isEqualTo("You");
        assertThat((String) JsonPath.read(j, "$.stage")).isEqualTo("Applied / Sourced"); // the stage is theirs to change
        assertThat((List<String>) JsonPath.read(j, "$.events[*].detail")).contains("15 min call: Passed\nSpoke by phone, free from January");
        assertThat(readyFor()).isEqualTo("AI_INTERVIEW");
        String dash = ok(RECRUITER, get("/api/v1/jobs/" + job + "/dashboard"), null);
        assertThat((List<Integer>) JsonPath.read(dash, "$.funnel[?(@.key=='chatDone')].count")).containsExactly(1);
        assertThat((List<Integer>) JsonPath.read(dash, "$.funnel[?(@.key=='ai')].count")).containsExactly(0);
    }

    /** Once the team said how it went, no feedback is due any more: not on the step, and not in the opening's progress. */
    @Test
    void aMarkedCallNoLongerAsksForFeedback() throws Exception {
        held("SCREENING");
        assertThat((String) JsonPath.read(journey(), "$.steps[2].result")).isEqualTo("Done · feedback due");
        mark("CALL", "PASSED");
        assertThat((String) JsonPath.read(journey(), "$.steps[2].result")).isNull();
        String dash = ok(RECRUITER, get("/api/v1/jobs/" + job + "/dashboard"), null);
        assertThat(dash).contains("Passed").doesNotContain("feedback due");
        ok(RECRUITER, delete(url("CALL")), null);
        assertThat((String) JsonPath.read(journey(), "$.steps[2].result")).isEqualTo("Done · feedback due");
    }

    @Test
    void theWholeFlowCanBeMarkedStepByStepAndCleared() throws Exception {
        mark("CALL", "PASSED");
        ok(RECRUITER, delete(url("CALL")), null);
        assertThat(readyFor()).isEqualTo("AI_INTERVIEW"); // INT-60: the tests come before the call
        assertThat(states(journey())).containsOnly("NEXT");

        mark("CODING", "SKIPPED"); // decided early: the steps before it are still to come
        assertThat(readyFor()).isEqualTo("AI_INTERVIEW");
        mark("AI_INTERVIEW", "PASSED");
        assertThat(states(journey())).startsWith("DONE", "SKIPPED", "NEXT", "NEXT");
        assertThat(readyFor()).isEqualTo("CALL"); // past the skipped coding assignment
        mark("CALL", "SKIPPED");
        assertThat(readyFor()).isEqualTo("IN_PERSON");
        mark("IN_PERSON", "PASSED");
        assertThat(readyFor()).isEqualTo("HR");
        mark("HR", "PASSED");
        assertThat(readyFor()).isEqualTo("waiting");
        String j = journey();
        assertThat(states(j)).containsExactly("DONE", "SKIPPED", "SKIPPED", "DONE", "DONE", "NEXT", "NEXT");
        assertThat((String) JsonPath.read(j, "$.waitingOn")).isEqualTo("You (make the offer)");
    }

    /** PIPE-70: not passing a step and being rejected are the same, with the same rule: a reason. */
    @Test
    void whoeverDoesNotPassAStepIsRejected() throws Exception {
        assertThat(call(RECRUITER, put(url("CALL")), body("NOT_PASSED", null), 400)).contains("give a reason");
        assertThat(call(RECRUITER, put(url("CALL")), body("NOT_PASSED", "  "), 400)).contains("give a reason");
        assertThat((String) JsonPath.read(journey(), "$.stage")).isEqualTo("Applied / Sourced");
        assertThat((String) JsonPath.read(journey(), "$.steps[2].mark")).isNull();

        int mails = outbox.sent().size();
        ok(RECRUITER, put(url("CALL")), body("NOT_PASSED", "No Java yet"));
        String j = journey();
        assertThat((String) JsonPath.read(j, "$.stage")).isEqualTo("Rejected");
        assertThat((String) JsonPath.read(j, "$.steps[2].mark")).isEqualTo("NOT_PASSED");
        assertThat((List<String>) JsonPath.read(j, "$.events[*].detail")).contains("15 min call: Rejected\nNo Java yet");
        assertThat(outbox.sent()).as("the candidate isn't told").hasSize(mails);

        // Taken back: the step is open again, not still "Rejected".
        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"SOURCED\"}");
        assertThat((String) JsonPath.read(journey(), "$.steps[2].mark")).isNull();
        assertThat(readyFor()).isEqualTo("AI_INTERVIEW");
    }

    @Test
    void aStepStartedAgainFollowsWhatHappensInTheApp() throws Exception {
        mark("AI_INTERVIEW", "PASSED");
        mark("CODING", "PASSED");
        mark("CALL", "PASSED");
        String again = held("SCREENING");
        assertThat(states(journey())).startsWith("DONE", "DONE", "NOW");
        assertThat((String) JsonPath.read(journey(), "$.steps[2].mark")).isNull();
        assertThat(readyFor()).isEqualTo("waiting");
        // Marked while the feedback is still due: no need to wait for it.
        mark("CALL", "PASSED");
        assertThat(readyFor()).isEqualTo("IN_PERSON");
        // The interviewer's own answer is kept next to it.
        answer(again, "NO");
        String j = journey();
        assertThat((String) JsonPath.read(j, "$.steps[2].result")).isEqualTo("Not accepted");
        assertThat((String) JsonPath.read(j, "$.steps[2].mark")).isEqualTo("PASSED");
    }

    /** INT-51, OFR-10: HR takes over from the hiring team's word, and Finance still approves every offer. */
    @Test
    void hrTakesOverFromWhatTheHiringTeamSaid() throws Exception {
        assertThat(hrToBook()).isEmpty();
        mark("IN_PERSON", "PASSED");
        assertThat(hrToBook()).hasSize(1);
        assertThat(hrToBook().get(0).get("interviewId")).isNull();
        ok(RECRUITER, delete(url("IN_PERSON")), null);
        assertThat(hrToBook()).isEmpty();

        String inPerson = held("IN_PERSON");
        answer(inPerson, "YES");
        assertThat(hrToBook()).hasSize(1);
        ok(RECRUITER, put(url("IN_PERSON")), body("NOT_PASSED", "Not for this role")); // the decision is the hiring team's
        assertThat(hrToBook()).isEmpty();
        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"SELECTED_FOR_INTERVIEW\"}");
        mark("IN_PERSON", "PASSED");
        assertThat(hrToBook().get(0).get("interviewId")).isEqualTo(inPerson);

        String offer = "{\"jobTitle\":\"Engineer\",\"fixedPay\":100000,\"variablePay\":0,\"joiningBonus\":0,\"joiningDate\":\""
                + LocalDate.now().plusDays(40) + "\",\"replyBy\":\"" + LocalDate.now().plusDays(10) + "\",\"noteForFinance\":\"\"}";
        call(HR, post("/api/v1/applications/" + app + "/offers"), offer, 400); // no HR round yet
        assertThat(call(RECRUITER, put(url("HR")), body("SKIPPED", null), 400)).contains("can't be skipped");
        mark("HR", "PASSED");
        assertThat(hrToBook()).isEmpty();
        List<Map<String, Object>> toMake = JsonPath.read(ok(HR, get("/api/v1/offers"), null), "$.toMake[?(@.applicationId=='" + app + "')]");
        assertThat(toMake).hasSize(1);
        assertThat(toMake.get(0).get("hrInterviewId")).isNull();
        String made = ok(HR, post("/api/v1/applications/" + app + "/offers"), offer);
        assertThat((String) JsonPath.read(made, "$.offer.status")).isEqualTo("DRAFT");
        // From here the offer leads.
        assertThat(call(RECRUITER, put(url("HR")), body("NOT_PASSED", "Too late"), 409)).contains("already has an offer");
        call(RECRUITER, delete(url("HR")), null, 409);
    }

    @Test
    void onlyTheHiringTeamUpdatesAStepAndNotAfterARejection() throws Exception {
        for (RequestPostProcessor other : List.of(HM, INTERVIEWER, HR, FINANCE)) {
            call(other, put(url("CALL")), body("PASSED", null), 403);
            call(other, delete(url("CALL")), null, 403);
        }
        call(RECRUITER, put(url("LUNCH")), body("PASSED", null), 400);
        call(RECRUITER, put(url("CALL")), body("MAYBE", null), 400);
        call(RECRUITER, put(url("CALL")), "{}", 400);
        call(RECRUITER, put("/api/v1/applications/" + UUID.randomUUID() + "/steps/CALL"), body("PASSED", null), 404);
        assertThat(states(journey())).containsOnly("NEXT");
        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Not a fit\"}");
        assertThat(call(RECRUITER, put(url("CALL")), body("PASSED", null), 409)).contains("rejected");
    }

    /** PIPE-43: the Autopilot goes on from what a person said, and stops when they said no. */
    @Test
    void theAutopilotFollowsThePersonWhoMarkedTheStep() throws Exception {
        ok(RECRUITER, put("/api/v1/jobs/" + job + "/autopilot"), """
                {"enabled":true,"resumeMin":0,"chatMin":70,"interviewMin":70,"rejectBelow":40,"coffeeChat":true,"aiInterview":false,
                 "needReviewer":false,"reviewers":[],"codingTemplate":null,"codingRevision":"main","codingReviewer":null,
                 "interviewers":["hiring.manager@codewalnut.test"],"schedulerEmail":null,"interviewMinutes":30,"interviewersPerInterview":1,
                 "pickBySkill":false,"remindAfterDays":2,"rejectEnabled":true,"rejectAsk":true,"notifyEmails":["recruiter@codewalnut.test"]}""");
        String run = "/api/v1/jobs/" + job + "/autopilot/run";
        ok(RECRUITER, put(url("CALL")), body("NOT_PASSED", "No Java yet"));
        String stopped = ok(RECRUITER, post(run), null);
        assertThat((Integer) JsonPath.read(stopped, "$.done")).isZero();
        assertThat((Integer) JsonPath.read(stopped, "$.proposed")).isZero();
        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"SOURCED\"}");
        mark("CALL", "PASSED");
        ok(RECRUITER, post(run), null);
        // No Coffee Chat for someone who was already called; the next step needs their résumé first (INT-47).
        assertThat((List<?>) JsonPath.read(ok(RECRUITER, get("/api/v1/applications/" + app + "/tests"), null), "$")).isEmpty();
        assertThat((List<String>) JsonPath.read(journey(), "$.events[*].title")).noneMatch(t -> t.contains("Coffee Chat sent"));
    }
}
