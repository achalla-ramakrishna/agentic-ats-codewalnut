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
import java.time.temporal.ChronoUnit;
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

/** INT-51: HR takes over once the interviewers accept someone. ASMT-54: reviewers and each opening's code reviewer. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class HrRoundFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final RequestPostProcessor REVIEWER = user("reviewer@codewalnut.test");
    private static final RequestPostProcessor HR = user("people@codewalnut.test");
    private static final String TO_BOOK = "/api/v1/interviews/hr-to-book";

    @Autowired
    private MockMvc mockMvc;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private String job;
    private String app;
    private String inPerson;

    @BeforeEach
    void opening() throws Exception {
        job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"React Developer " + tag
                + "\",\"hiringType\":\"INTERNAL\",\"description\":\"Must have:\\n- React with TypeScript\"}"), "$.id");
        app = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"Asha Round\",\"email\":\"asha.r." + tag
                + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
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

    private String booking(String round, String interviewer) {
        return "{\"startAt\":\"" + Instant.now().plus(Duration.ofDays(1)).truncatedTo(ChronoUnit.MINUTES) + "\",\"durationMinutes\":30,"
                + "\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\"" + interviewer + "\"],\"round\":\"" + round + "\"}";
    }

    private List<String> toBook(RequestPostProcessor who) throws Exception {
        return JsonPath.read(ok(who, get(TO_BOOK), null), "$[*].applicationId");
    }

    /** An in person interview that happened, with the interviewer's decision. */
    private void inPerson(String decision) throws Exception {
        String id = JsonPath.read(ok(RECRUITER, post("/api/v1/applications/" + app + "/interviews/log"),
                "{\"startAt\":\"" + Instant.now().minus(Duration.ofHours(2)) + "\",\"durationMinutes\":45,\"timeZone\":\"Asia/Kolkata\","
                        + "\"interviewerEmails\":[\"interviewer@codewalnut.test\"],\"round\":\"IN_PERSON\"}"), "$.id");
        ok(INTERVIEWER, put("/api/v1/interviews/" + id + "/feedback"), "{\"attendance\":\"HELD\",\"ratings\":[{\"competency\":\"React\",\"rating\":3}],"
                + "\"recommendation\":\"" + decision + "\",\"reason\":\"Checked against the JD\"}");
        inPerson = id;
    }

    @Test
    void hrBooksTheHrRoundOnceTheInterviewersAccept() throws Exception {
        String bookIt = "/api/v1/applications/" + app + "/interviews";
        assertThat(toBook(HR)).doesNotContain(app);
        call(HR, post(bookIt), booking("HR", "people@codewalnut.test")).andExpect(status().isNotFound());

        inPerson("YES");
        String list = ok(HR, get(TO_BOOK), null);
        assertThat(toBook(HR)).contains(app);
        assertThat(toBook(RECRUITER)).contains(app);
        assertThat(list).contains("Asha Round").doesNotContain("asha.r." + tag); // no contact details

        // HR can read why, for the candidates it takes over (INT-50).
        assertThat((String) JsonPath.read(ok(HR, get("/api/v1/interviews/" + inPerson + "/feedback"), null), "$.others[0].reason"))
                .isEqualTo("Checked against the JD");

        // Only the HR round, not another interview.
        call(HR, post(bookIt), booking("IN_PERSON", "people@codewalnut.test")).andExpect(status().isForbidden());
        String id = JsonPath.read(ok(HR, post(bookIt), booking("HR", "people@codewalnut.test")), "$.id");
        assertThat(toBook(HR)).doesNotContain(app);
        assertThat((List<String>) JsonPath.read(ok(HR, get("/api/v1/interviews"), null), "$[*].id")).contains(id);
        ok(HR, get("/api/v1/interviews/" + id + "/pack"), null);
        ok(HR, post("/api/v1/interviews/" + id + "/cancel"), "{\"reason\":\"Moved\"}");
        assertThat(toBook(HR)).contains(app);
    }

    @Test
    void hrSeesNobodyTheInterviewersRejectedAndNoCandidateList() throws Exception {
        inPerson("NO");
        assertThat(toBook(HR)).doesNotContain(app);
        call(HR, get("/api/v1/interviews/" + inPerson + "/feedback"), null).andExpect(status().isNotFound());
        call(HR, get("/api/v1/applications?q=Asha"), null).andExpect(status().isForbidden());
        call(HR, get("/api/v1/jobs/" + job + "/applications"), null).andExpect(status().isForbidden());
        call(INTERVIEWER, get(TO_BOOK), null).andExpect(status().isForbidden());
        call(REVIEWER, get(TO_BOOK), null).andExpect(status().isForbidden());
    }

    @Test
    void theOpeningsCodeReviewerGetsItsCodingAssignments() throws Exception {
        call(RECRUITER, patch("/api/v1/jobs/" + job), "{\"codeReviewerEmail\":\"approver@codewalnut.test\"}").andExpect(status().isBadRequest());
        String saved = ok(RECRUITER, patch("/api/v1/jobs/" + job), "{\"codeReviewerEmail\":\"Reviewer@codewalnut.test\"}");
        assertThat((String) JsonPath.read(saved, "$.codeReviewerEmail")).isEqualTo("reviewer@codewalnut.test");

        String template = JsonPath.read(ok(REVIEWER, get("/api/v1/take-homes/templates"), null), "$[0].key");
        ok(RECRUITER, post("/api/v1/take-homes"), "{\"applicationIds\":[\"" + app + "\"],\"template\":\"" + template
                + "\",\"effortHours\":4,\"dueDays\":3,\"email\":false}");
        List<String> mine = JsonPath.read(ok(REVIEWER, get("/api/v1/take-homes"), null), "$[*].applicationId");
        assertThat(mine).contains(app);
        // Not the interviewer's: they weren't asked to review it.
        assertThat((List<String>) JsonPath.read(ok(INTERVIEWER, get("/api/v1/take-homes"), null), "$[*].applicationId")).doesNotContain(app);

        // Blank takes the reviewer off again.
        assertThat((Object) JsonPath.read(ok(RECRUITER, patch("/api/v1/jobs/" + job), "{\"codeReviewerEmail\":\"\"}"), "$.codeReviewerEmail")).isNull();
    }
}
