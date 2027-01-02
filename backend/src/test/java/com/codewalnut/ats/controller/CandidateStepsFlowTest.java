package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** PIPE-54, PIPE-55, INT-52: a candidate's steps, the list of everyone, and the 15 min call made by a person. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class CandidateStepsFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final RequestPostProcessor HR = user("people@codewalnut.test");
    private static final RequestPostProcessor FINANCE = user("approver@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired
    private AssessmentInviteRepository inviteRepository;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private String job;
    private String app;

    @BeforeEach
    void candidate() throws Exception {
        job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Steps " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        app = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"Asha Steps " + tag + "\",\"email\":\"asha.s."
                + tag + "@gmail.com\",\"stage\":\"SOURCED\"}"), "$.id");
    }

    private ResultActions call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request.with(who).with(csrf()));
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(who, request, body).andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String refused(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body, int status) throws Exception {
        return call(who, request, body).andExpect(status().is(status)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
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

    private String journey(RequestPostProcessor who) throws Exception {
        return ok(who, get("/api/v1/applications/" + app + "/journey"), null);
    }

    private static List<String> states(String journey) {
        return JsonPath.read(journey, "$.steps[*].state");
    }

    /** INT-52, INT-60: a person's call is the first round they meet somebody in, not the in person interview; a step nobody did shows as skipped. */
    @Test
    void aPersonsCallComesAfterTheTestsAndLaterRoundsFollow() throws Exception {
        String start = journey(RECRUITER);
        assertThat((List<String>) JsonPath.read(start, "$.steps[*].key"))
                .containsExactly("AI_INTERVIEW", "CODING", "CALL", "IN_PERSON", "HR", "OFFER", "ONBOARDING");
        assertThat(states(start)).containsOnly("NEXT");

        String call = held("SCREENING");
        assertThat(states(journey(RECRUITER))).startsWith("NEXT", "NEXT", "NOW", "NEXT");
        answer(call, "YES");
        String called = journey(RECRUITER);
        assertThat(states(called)).startsWith("NEXT", "NEXT", "DONE", "NEXT");
        assertThat((String) JsonPath.read(called, "$.steps[2].result")).isEqualTo("Accepted");
        assertThat((String) JsonPath.read(called, "$.steps[2].links[0].href")).isEqualTo("/interviews/" + call + "/feedback");
        assertThat((String) JsonPath.read(called, "$.step")).isEqualTo("15 min call · Accepted");
        String dash = ok(RECRUITER, get("/api/v1/jobs/" + job + "/dashboard"), null);
        assertThat((List<Integer>) JsonPath.read(dash, "$.funnel[?(@.key=='chatDone')].count")).containsExactly(1);
        assertThat((List<Integer>) JsonPath.read(dash, "$.funnel[?(@.key=='interview')].count")).containsExactly(0);
        // A call alone is not enough for the HR round (INT-51).
        assertThat((List<?>) JsonPath.read(ok(HR, get("/api/v1/interviews/hr-to-book"), null), "$[?(@.applicationId=='" + app + "')]")).isEmpty();

        // INT-53: the call leaves the stage alone; the in person interview moves it on.
        assertThat((String) JsonPath.read(called, "$.stage")).isEqualTo("Applied / Sourced");
        held("IN_PERSON");
        String booked = journey(RECRUITER);
        assertThat(states(booked)).containsExactly("SKIPPED", "SKIPPED", "DONE", "NOW", "NEXT", "NEXT", "NEXT");
        assertThat((String) JsonPath.read(booked, "$.stage")).isEqualTo("Selected for interview");
    }

    /** INT-52: the Autopilot sends no Coffee Chat to someone a person is calling, and follows that person's answer. */
    @Test
    void theAutopilotWaitsForThePersonWhoCalls() throws Exception {
        ok(RECRUITER, put("/api/v1/jobs/" + job + "/autopilot"), """
                {"enabled":true,"resumeMin":0,"chatMin":70,"interviewMin":70,"rejectBelow":40,"coffeeChat":true,"aiInterview":false,
                 "needReviewer":false,"reviewers":[],"codingTemplate":null,"codingRevision":"main","codingReviewer":null,
                 "interviewers":["hiring.manager@codewalnut.test"],"schedulerEmail":null,"interviewMinutes":30,"interviewersPerInterview":1,
                 "pickBySkill":false,"remindAfterDays":2,"rejectEnabled":true,"rejectAsk":true,"notifyEmails":["recruiter@codewalnut.test"]}""");
        String call = held("SCREENING");
        String run = "/api/v1/jobs/" + job + "/autopilot/run";
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post(run), null), "$.done")).isZero();
        assertThat((List<?>) JsonPath.read(ok(RECRUITER, get("/api/v1/applications/" + app + "/tests"), null), "$")).isEmpty();
        answer(call, "NO");
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post(run), null), "$.proposed")).isEqualTo(1);
    }

    /** PIPE-40, INT-52: asking for the times of a call doesn't select the candidate for the interview. */
    @Test
    void askingForACallKeepsTheStage() throws Exception {
        String ask = "{\"applicationIds\":[\"" + app + "\"],\"interviewerEmails\":[\"interviewer@codewalnut.test\"],\"schedulerEmail\":null,"
                + "\"durationMinutes\":15,\"subject\":\"Call\",\"message\":\"\",\"round\":\"SCREENING\"}";
        ok(RECRUITER, post("/api/v1/interview-requests"), ask);
        String one = ok(RECRUITER, get("/api/v1/applications/" + app), null);
        assertThat((String) JsonPath.read(one, "$.stage")).isEqualTo("SOURCED");
        assertThat((String) JsonPath.read(journey(RECRUITER), "$.steps[2].result")).isEqualTo("Asked for times");
    }

    /** PIPE-54, PIPE-55: the hiring team only; the list says where everyone is, and notes are in the history. */
    @Test
    void theHiringTeamSeesThePageAndTheList() throws Exception {
        ok(RECRUITER, post("/api/v1/applications/" + app + "/notes"), "{\"text\":\"Free from January\"}");
        assertThat((List<String>) JsonPath.read(journey(HM), "$.events[*].detail")).contains("Free from January");
        String list = ok(HM, get("/api/v1/candidates").param("q", "Asha Steps " + tag), null);
        assertThat((Integer) JsonPath.read(list, "$.total")).isEqualTo(1);
        assertThat((String) JsonPath.read(list, "$.rows[0].applicationId")).isEqualTo(app);
        assertThat((String) JsonPath.read(list, "$.rows[0].happening")).isEqualTo("Step 1 - Résumé check: no résumé read yet");
        assertThat((String) JsonPath.read(list, "$.rows[0].waitingOn")).isEqualTo("Us");
        for (RequestPostProcessor other : List.of(INTERVIEWER, HR, FINANCE)) {
            for (String path : List.of("/api/v1/applications/" + app, "/api/v1/applications/" + app + "/journey", "/api/v1/candidates")) {
                call(other, get(path), null).andExpect(status().isForbidden());
            }
        }
    }

    /** The step this candidate is ready for on the Interviews page; "waiting" when nobody on the team can start one. */
    private String readyFor() throws Exception {
        List<String> next = JsonPath.read(ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job).param("q", "Asha Steps " + tag), null), "$.rows[*].next");
        assertThat(next).hasSize(1);
        return next.get(0) == null ? "waiting" : next.get(0);
    }

    @Test
    void theInterviewsPageStartsEachStepInTurn() throws Exception { // INT-54
        assertThat(readyFor()).isEqualTo("AI_INTERVIEW");
        String flow = ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job), null);
        assertThat((String) JsonPath.read(flow, "$.need")).isEqualTo("RESUME");
        assertThat((Integer) JsonPath.read(flow, "$.counts.RESUME")).isEqualTo(1);
        assertThat(flow).doesNotContain("asha.s."); // no contact details in the list

        assertThat(at()).isEqualTo("RESUME"); // INT-60: nothing was sent to them yet

        String talk = held("SCREENING");
        assertThat(readyFor()).isEqualTo("AI_INTERVIEW"); // a call before its turn holds nobody up
        assertThat(at()).isEqualTo("AI_INTERVIEW");
        for (String test : List.of("AI_INTERVIEW", "CODING")) {
            ok(RECRUITER, put("/api/v1/applications/" + app + "/steps/" + test), "{\"status\":\"SKIPPED\"}");
        }
        assertThat(readyFor()).isEqualTo("waiting"); // the interviewer's feedback comes first
        assertThat(at()).isEqualTo("CALL"); // INT-56: still at the call, not gone from every list
        answer(talk, "YES");
        assertThat(readyFor()).isEqualTo("IN_PERSON");
        assertThat(at()).isEqualTo("IN_PERSON");

        String inPerson = held("IN_PERSON");
        assertThat(readyFor()).isEqualTo("waiting");
        assertThat(at()).isEqualTo("IN_PERSON");
        answer(inPerson, "YES");
        assertThat(readyFor()).isEqualTo("HR");
        assertThat(at()).isEqualTo("HR");
        flow = ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job), null);
        assertThat((String) JsonPath.read(flow, "$.need")).isEqualTo("HR"); // closest to an offer first
        assertThat(finished()).isEqualTo(java.util.Map.of("RESUME", 1, "CALL", 1, "AI_INTERVIEW", 0, "CODING", 0, "IN_PERSON", 1, "HR", 0, "OFFER", 0));
        answer(inPerson, "NO");
        assertThat(readyFor()).isEqualTo("waiting"); // someone decides
        assertThat(at()).isEqualTo("IN_PERSON");

        // People who can't see candidates can't see this list either; an unknown step is refused.
        for (RequestPostProcessor other : List.of(INTERVIEWER, HR, FINANCE)) {
            refused(other, get("/api/v1/hiring-flow"), null, 403);
            refused(other, get("/api/v1/hiring-flow/openings"), null, 403);
            refused(other, get("/api/v1/jobs/" + job + "/hiring-steps"), null, 403);
        }
        refused(RECRUITER, get("/api/v1/hiring-flow").param("need", "LUNCH"), null, 400);
        refused(RECRUITER, get("/api/v1/jobs/" + java.util.UUID.randomUUID() + "/hiring-steps"), null, 404);
    }

    /** INT-56: the one step this candidate is at, which every page has to agree on: the list, the opening and its card. */
    private String at() throws Exception {
        String one = JsonPath.read(ok(HM, get("/api/v1/jobs/" + job + "/hiring-steps"), null), "$['" + app + "']");
        String flow = ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job).param("need", one), null);
        assertThat((List<String>) JsonPath.read(flow, "$.rows[*].applicationId")).containsExactly(app);
        assertThat((Integer) JsonPath.read(flow, "$.counts." + one)).isEqualTo(1);
        assertThat(((java.util.Map<String, Integer>) JsonPath.read(flow, "$.counts")).values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(1);
        assertThat((java.util.Map<String, Integer>) JsonPath.read(ok(RECRUITER, get("/api/v1/hiring-flow/openings"), null), "$['" + job + "']"))
                .isEqualTo(java.util.Map.of(one, 1));
        return one;
    }

    /** INT-59: how many finished each step, this candidate being the only one in the opening. */
    private java.util.Map<String, Integer> finished() throws Exception {
        return JsonPath.read(ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job), null), "$.ladder.finished");
    }

    /** INT-59: the ladder counts what took place, keeps people who left, and the goal is who joined. */
    @Test
    void theLadderCountsWhoFinishedEachStepAndWhoJoined() throws Exception {
        assertThat(finished().values()).containsOnly(0);
        String call = held("SCREENING");
        assertThat(finished()).containsEntry("CALL", 1); // it took place, whatever the answer will be
        ok(INTERVIEWER, put("/api/v1/interviews/" + call + "/feedback"), "{\"attendance\":\"CANDIDATE_NO_SHOW\"}");
        assertThat(finished()).containsEntry("CALL", 0);
        ok(RECRUITER, put("/api/v1/applications/" + app + "/steps/CODING"), "{\"status\":\"NOT_PASSED\",\"note\":\"No tests\"}");
        String out = ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job), null);
        assertThat((Integer) JsonPath.read(out, "$.counts.CODING")).isZero();
        assertThat(finished()).containsEntry("CODING", 1);
        assertThat((Integer) JsonPath.read(out, "$.ladder.joined")).isZero();

        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"JOINED\",\"note\":\"First day\"}");
        String in = ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job), null);
        assertThat((Integer) JsonPath.read(in, "$.ladder.joined")).isEqualTo(1);
        assertThat(finished()).containsEntry("OFFER", 1);
    }

    /** INT-66: off the ladder, with the reason, and back on it. */
    @Test
    void whoDoesNotMakeTheCutIsInTheTalentPool() throws Exception {
        assertThat((Integer) JsonPath.read(flow("POOL"), "$.pool")).isZero();
        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"ON_HOLD\",\"note\":\"Scout: Coding score 57, below 70\"}");
        String pool = flow("POOL");
        assertThat((Integer) JsonPath.read(pool, "$.pool")).isEqualTo(1);
        assertThat(((java.util.Map<String, Integer>) JsonPath.read(pool, "$.counts")).values()).as("nobody is on the ladder").containsOnly(0);
        assertThat((List<String>) JsonPath.read(pool, "$.rows[*].applicationId")).containsExactly(app);
        assertThat((String) JsonPath.read(pool, "$.rows[0].step")).isEqualTo("Coding score 57, below 70");
        assertThat((String) JsonPath.read(pool, "$.rows[0].since")).isNotBlank();
        assertThat((Object) JsonPath.read(pool, "$.rows[0].next")).isNull();
        assertThat((String) JsonPath.read(pool, "$.need")).isEqualTo("POOL");
        assertThat((String) JsonPath.read(pool, "$.rule")).contains("Nobody here is rejected");
        refused(INTERVIEWER, get("/api/v1/hiring-flow").param("need", "POOL"), null, 403);

        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"SOURCED\",\"note\":\"Back on the ladder\"}");
        assertThat((Integer) JsonPath.read(flow("POOL"), "$.pool")).isZero();
        assertThat(at()).isEqualTo("RESUME");
    }

    /** INT-59: who took the AI interview stays counted when it is sent to them again. */
    @Test
    void anAiInterviewSentAgainStillCountsAsTaken() throws Exception {
        for (String kind : List.of("coffee-chats", "tech-interviews")) {
            String step = kind.startsWith("coffee") ? "CALL" : "AI_INTERVIEW";
            String send = "{\"applicationIds\":[\"" + app + "\"],\"dueDays\":2,\"sendEmail\":false}";
            String sent = ok(RECRUITER, post("/api/v1/ai-interviews/" + kind), send);
            assertThat(finished()).containsEntry(step, 0);
            AssessmentInvite invite = inviteRepository.findById(UUID.fromString(JsonPath.read(sent, "$.sent[0]"))).orElseThrow();
            invite.setStatus(AssessmentInvite.Status.SUBMITTED);
            invite.setSubmittedAt(Instant.now());
            inviteRepository.save(invite);
            assertThat(finished()).containsEntry(step, 1);
            assertThat((List<?>) JsonPath.read(ok(RECRUITER, post("/api/v1/ai-interviews/" + kind), send), "$.sent")).hasSize(1);
            assertThat(finished()).containsEntry(step, 1);
        }
        assertThat((List<Integer>) JsonPath.read(ok(RECRUITER, get("/api/v1/jobs/" + job + "/dashboard"), null), "$.funnel[?(@.key=='aiDone')].count"))
                .containsExactly(1);
    }

    /** INT-56: every page agrees, and only an interview that didn't take place lets them go back to the assignment. */
    @Test
    void aMissedInterviewLeavesThemAtTheAssignmentTheyHave() throws Exception {
        ok(RECRUITER, put("/api/v1/applications/" + app + "/steps/AI_INTERVIEW"), "{\"status\":\"PASSED\"}");
        ok(RECRUITER, post("/api/v1/take-homes"), """
                {"applicationIds":["%s"],"template":"GREENFIELD","revision":"main","effortHours":6,"dueDays":5,"email":false}""".formatted(app));
        assertThat(at()).isEqualTo("CODING");

        String interview = held("IN_PERSON");
        assertThat(at()).isEqualTo("IN_PERSON"); // it may have taken place: the interviewer says so
        ok(INTERVIEWER, put("/api/v1/interviews/" + interview + "/feedback"), "{\"attendance\":\"CANDIDATE_NO_SHOW\"}");
        assertThat(at()).isEqualTo("CODING");
        assertThat(readyFor()).isEqualTo("waiting"); // for the candidate: nothing for the team to start
        assertThat(ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job).param("need", "CODING"), null))
                .contains("Coding assignment · Sent").contains("\"waitingOn\":\"Candidate\"");

        answer(interview, "NO"); // corrected: it did take place
        assertThat(at()).isEqualTo("IN_PERSON");
        ok(INTERVIEWER, put("/api/v1/interviews/" + interview + "/feedback"), "{\"attendance\":\"CANDIDATE_NO_SHOW\"}");
        held("HR");
        assertThat(at()).isEqualTo("HR"); // a later step counts first
    }

    /** INT-60: each step says what passes it, how long somebody has been there, and who is there too long. */
    @Test
    void eachStepHasATimeLimit() throws Exception {
        String fresh = flow("RESUME");
        assertThat((String) JsonPath.read(fresh, "$.rule")).contains("75% or more", "At most 7 days");
        assertThat((Integer) JsonPath.read(fresh, "$.late")).isZero();
        assertThat((Boolean) JsonPath.read(fresh, "$.rows[0].late")).isFalse();
        jdbc.update("UPDATE application SET created_at = created_at - INTERVAL 8 DAY WHERE id = UUID_TO_BIN(?)", app);
        String old = flow("RESUME");
        assertThat((Integer) JsonPath.read(old, "$.late")).isEqualTo(1);
        assertThat((Boolean) JsonPath.read(old, "$.rows[0].late")).isTrue();
        assertThat((String) JsonPath.read(old, "$.rows[0].since")).isNotBlank();

        // A test they have: their own deadline counts.
        ok(RECRUITER, put("/api/v1/applications/" + app + "/steps/AI_INTERVIEW"), "{\"status\":\"PASSED\"}");
        ok(RECRUITER, post("/api/v1/take-homes"), """
                {"applicationIds":["%s"],"template":"GREENFIELD","revision":"main","effortHours":6,"dueDays":5,"email":false}""".formatted(app));
        String writing = flow("CODING");
        assertThat((String) JsonPath.read(writing, "$.rule")).contains("70 or more passes", "At most 3 days");
        assertThat((Integer) JsonPath.read(writing, "$.late")).isZero();
        jdbc.update("UPDATE take_home SET due_at = UTC_TIMESTAMP(6) - INTERVAL 1 HOUR WHERE application_id = UUID_TO_BIN(?)", app);
        assertThat((Integer) JsonPath.read(flow("CODING"), "$.late")).isEqualTo(1);

        String found = ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job).param("q", tag), null);
        assertThat((Object) JsonPath.read(found, "$.rule")).isNull(); // a search is over every step
        assertThat((Integer) JsonPath.read(found, "$.late")).isZero();
    }

    private String flow(String step) throws Exception {
        return ok(RECRUITER, get("/api/v1/hiring-flow").param("jobId", job).param("need", step), null);
    }

    @Test
    void someoneOutIsAtNoStepAndAnOfferIsTheLastOne() throws Exception { // INT-56
        ok(RECRUITER, put("/api/v1/applications/" + app + "/steps/HR"), "{\"status\":\"PASSED\"}");
        assertThat(at()).isEqualTo("OFFER");
        ok(RECRUITER, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/applications/" + app + "/stage"),
                "{\"stage\":\"REJECTED\",\"note\":\"Not a fit\"}");
        assertThat((java.util.Map<String, String>) JsonPath.read(ok(RECRUITER, get("/api/v1/jobs/" + job + "/hiring-steps"), null), "$")).isEmpty();
    }

    @Test
    void someonePickedForAnInterviewIsReadyToBook() throws Exception { // INT-54
        ok(RECRUITER, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/applications/" + app + "/stage"),
                "{\"stage\":\"SELECTED_FOR_INTERVIEW\"}");
        assertThat(readyFor()).isEqualTo("IN_PERSON");
        ok(RECRUITER, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/applications/" + app + "/stage"),
                "{\"stage\":\"REJECTED\",\"note\":\"Not a fit\"}");
        assertThat(readyFor()).isEqualTo("waiting");
    }
}
