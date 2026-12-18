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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * PIPE-43: the hiring Autopilot moves candidates forward on its own: Coffee Chat, interview times and the Meet, soft
 * rejections after approval. Fake people, fake mail and calendar.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AutopilotFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MailClient mailClient;

    @Autowired
    private com.codewalnut.ats.repository.AssessmentInviteRepository inviteRepository;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);

    private ResultActions call(MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request.with(csrf()));
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(request.with(who), body).andExpect(status().is2xxSuccessful()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private void scoreChat(String app, int score) throws Exception {
        String tests = ok(RECRUITER, get("/api/v1/applications/" + app + "/tests"), null);
        String inviteId = JsonPath.read(tests, "$[0].id");
        var row = inviteRepository.findById(UUID.fromString(inviteId)).orElseThrow();
        row.setStatus(com.codewalnut.ats.domain.AssessmentInvite.Status.SUBMITTED);
        row.setSubmittedAt(java.time.Instant.now());
        row.setEvaluation(com.codewalnut.ats.domain.AssessmentInvite.Evaluation.DONE);
        row.setAiScore(score);
        inviteRepository.save(row);
    }

    @Test
    void movesCandidatesForwardBooksTheMeetAndSendsSoftRejectionsAfterApproval() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"),
                "{\"title\":\"Java Developer " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String asha = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Asha Auto\",\"email\":\"asha.a." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        String ravi = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Ravi Auto\",\"email\":\"ravi.a." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        String rules = """
                {"enabled":%s,"resumeMin":0,"chatMin":70,"interviewMin":70,"rejectBelow":40,"coffeeChat":true,"aiInterview":false,
                 "needReviewer":false,"codingTemplate":null,"codingRevision":"main","codingReviewer":null,
                 "interviewers":%s,"schedulerEmail":null,"interviewMinutes":30,"interviewersPerInterview":1,"pickBySkill":true,
                 "rejectEnabled":true,"rejectAsk":true,
                 "notifyEmails":["recruiter@codewalnut.test"]}""";

        // Only the hiring team; it needs interviewers before it can go on.
        call(put("/api/v1/jobs/" + job + "/autopilot").with(HM), rules.formatted("true", "[\"hiring.manager@codewalnut.test\"]"))
                .andExpect(status().isForbidden());
        call(put("/api/v1/jobs/" + job + "/autopilot").with(RECRUITER), rules.formatted("true", "[]")).andExpect(status().isBadRequest());
        // PIPE-44: interviewers are skill-specific; the pool has a Java and a React interviewer.
        ok(RECRUITER, put("/api/v1/interviewers/skills"), "{\"email\":\"hiring.manager@codewalnut.test\",\"skills\":[\"Java\",\"Spring Boot\"]}");
        ok(RECRUITER, put("/api/v1/interviewers/skills"), "{\"email\":\"lead@codewalnut.test\",\"skills\":[\"React\",\"Angular\"]}");
        call(put("/api/v1/interviewers/skills").with(user("interviewer@codewalnut.test")),
                "{\"email\":\"lead@codewalnut.test\",\"skills\":[\"Go\"]}").andExpect(status().isForbidden());
        String listed = ok(RECRUITER, get("/api/v1/interviewers?jobId=" + job), null);
        assertThat((String) JsonPath.read(listed, "$[0].email")).isEqualTo("hiring.manager@codewalnut.test");
        assertThat((List<String>) JsonPath.read(listed, "$[0].matches")).containsExactly("Java");
        assertThat((Boolean) JsonPath.read(ok(RECRUITER, put("/api/v1/jobs/" + job + "/autopilot"),
                rules.formatted("true", "[\"lead@codewalnut.test\",\"hiring.manager@codewalnut.test\"]")), "$.rules.enabled")).isTrue();

        // Run 1: both get the Coffee Chat; you get a digest. Running again does nothing new.
        int before = mail.sent().size();
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isEqualTo(2);
        assertThat(mail.sent().subList(before, mail.sent().size())).extracting(MailClient.Email::to)
                .contains("asha.a." + tag + "@gmail.com", "ravi.a." + tag + "@gmail.com", "recruiter@codewalnut.test");
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isZero();

        // Asha scores 85: asked for interview times. Ravi scores 20: a soft rejection is proposed, not sent.
        scoreChat(asha, 85);
        scoreChat(ravi, 20);
        String run2 = ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        assertThat((Integer) JsonPath.read(run2, "$.done")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(run2, "$.proposed")).isEqualTo(1);
        String view = ok(RECRUITER, get("/api/v1/jobs/" + job + "/autopilot"), null);
        assertThat((List<String>) JsonPath.read(view, "$.proposals[*].candidateName")).containsExactly("Ravi Auto");
        assertThat((List<String>) JsonPath.read(view, "$.activity[*].kind")).contains("SEND_COFFEE_CHAT", "REQUEST_INTERVIEW");
        // Only the Java interviewer is asked for this Java opening.
        assertThat((List<String>) JsonPath.read(ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null), "$[0].interviewers[*].email"))
                .containsExactly("hiring.manager@codewalnut.test");

        // Approving sends the soft rejection and moves Ravi to Rejected.
        String proposal = JsonPath.<List<String>>read(view, "$.proposals[*].id").get(0);
        before = mail.sent().size();
        call(post("/api/v1/autopilot/actions/" + proposal + "/approve").with(RECRUITER), null).andExpect(status().isNoContent());
        MailClient.Email soft = mail.sent().get(before);
        assertThat(soft.to()).isEqualTo("ravi.a." + tag + "@gmail.com");
        assertThat(soft.body()).contains("won't be moving forward", "apply again");
        String apps = ok(RECRUITER, get("/api/v1/jobs/" + job + "/applications"), null);
        assertThat((List<String>) JsonPath.read(apps, "$..[?(@.id=='" + ravi + "')].stage")).containsExactly("REJECTED");
        assertThat((List<String>) JsonPath.read(apps, "$..[?(@.id=='" + asha + "')].stage")).containsExactly("SELECTED_FOR_INTERVIEW");

        // Asha gives her times; the Autopilot books the Meet in the first one.
        String link = JsonPath.read(ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null), "$[0].candidateLink");
        String token = link.substring(link.indexOf("interview-window/") + "interview-window/".length());
        String day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2).toString();
        call(post("/api/v1/public/interview-window/" + token), """
                {"windows":[{"date":"%s","from":"10:00","to":"12:00"}]}""".formatted(day)).andExpect(status().isOk());
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isEqualTo(1);
        String req = ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null);
        assertThat((String) JsonPath.read(req, "$[0].status")).isEqualTo("SCHEDULED");
        assertThat((String) JsonPath.read(req, "$[0].scheduledAt")).isNotNull();
    }
}
