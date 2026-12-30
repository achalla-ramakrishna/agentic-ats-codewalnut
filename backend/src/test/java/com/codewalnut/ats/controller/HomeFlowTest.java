package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** PIPE-56: Home shows each person the work that waits for them, and nothing of other people's. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class HomeFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor HR = user("people@codewalnut.test");
    private static final RequestPostProcessor FINANCE = user("approver@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    /** Nobody else's test gives this interviewer work, as Home shows the first five of a list. */
    private final String panel = "home." + tag + "@codewalnut.test";
    private final RequestPostProcessor interviewer = user(panel);
    private String job;
    private String app;

    @BeforeEach
    void candidate() throws Exception {
        ok(user("admin@codewalnut.test"), post("/api/v1/users"), "{\"email\":\"" + panel + "\",\"roles\":[\"INTERVIEWER\"]}");
        job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Home " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        app = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"Asha Home " + tag + "\",\"email\":\"asha.h."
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
                + "\"interviewerEmails\":[\"" + panel + "\"],\"round\":\"" + round + "\"}"), "$.id");
    }

    private void answer(String interview, String decision) throws Exception {
        ok(interviewer, put("/api/v1/interviews/" + interview + "/feedback"), "{\"attendance\":\"HELD\",\"ratings\":[{\"competency\":\"Communication\","
                + "\"rating\":3}],\"recommendation\":\"" + decision + "\",\"reason\":\"Clear and keen\"}");
    }

    private List<String> titles(RequestPostProcessor who, String kind) throws Exception {
        return JsonPath.read(ok(who, get("/api/v1/home"), null), "$.groups[?(@.kind=='" + kind + "')].items[?(@.title=='" + name() + "')].title");
    }

    private String name() {
        return "Asha Home " + tag;
    }

    @Test
    void theWorkMovesFromPersonToPerson() throws Exception {
        String interview = held("IN_PERSON");
        assertThat(titles(interviewer, "FEEDBACK")).hasSize(1);
        for (RequestPostProcessor other : List.of(HM, HR, FINANCE)) {
            assertThat(ok(other, get("/api/v1/home"), null)).doesNotContain(name());
        }
        answer(interview, "YES");
        assertThat(titles(interviewer, "FEEDBACK")).isEmpty();
        assertThat(titles(HR, "HR_ROUNDS")).hasSize(1);
        assertThat(ok(FINANCE, get("/api/v1/home"), null)).doesNotContain(name());

        String hr = JsonPath.read(ok(RECRUITER, post("/api/v1/applications/" + app + "/interviews/log"), "{\"startAt\":\""
                + Instant.now().minus(Duration.ofHours(1)) + "\",\"durationMinutes\":30,\"timeZone\":\"Asia/Kolkata\","
                + "\"interviewerEmails\":[\"people@codewalnut.test\"],\"round\":\"HR\"}"), "$.id");
        assertThat(titles(HR, "HR_ROUNDS")).isEmpty();
        assertThat(titles(HR, "FEEDBACK")).hasSize(1);
        ok(HR, put("/api/v1/interviews/" + hr + "/feedback"), "{\"attendance\":\"HELD\",\"ratings\":[{\"competency\":\"Communication\",\"rating\":3}],"
                + "\"recommendation\":\"YES\",\"reason\":\"Agreed on the date\"}");
        assertThat(titles(HR, "OFFERS")).hasSize(1);

        String offer = JsonPath.read(ok(HR, post("/api/v1/applications/" + app + "/offers"), "{\"jobTitle\":\"React Developer\",\"fixedPay\":987654,"
                + "\"variablePay\":0,\"joiningDate\":\"" + java.time.LocalDate.now().plusDays(40) + "\",\"replyBy\":\""
                + java.time.LocalDate.now().plusDays(7) + "\"}"), "$.offer.id");
        ok(HR, post("/api/v1/offers/" + offer + "/submit"), null);
        assertThat(titles(HR, "OFFERS")).isEmpty();
        assertThat(titles(FINANCE, "OFFER_APPROVALS")).hasSize(1);
        assertThat(ok(FINANCE, get("/api/v1/home"), null)).doesNotContain("987654"); // no pay on Home (OFR-14)
    }

    /** ASMT-54: the opening's code reviewer is chosen from people who can review; only the hiring team chooses. */
    @Test
    void theCodeReviewerIsChosenFromPeopleWhoReview() throws Exception {
        List<String> emails = JsonPath.read(ok(RECRUITER, get("/api/v1/take-homes/reviewers"), null), "$[*].email");
        assertThat(emails).contains("reviewer@codewalnut.test", "interviewer@codewalnut.test").doesNotContain("approver@codewalnut.test");
        call(user("reviewer@codewalnut.test"), get("/api/v1/take-homes/reviewers"), null).andExpect(status().isForbidden());
    }

    /** A reviewer who may be outside CodeWalnut has only their reviews (AINT-22), not Home. */
    @Test
    void reviewersHaveNoHome() throws Exception {
        call(user("reviewer@codewalnut.test"), get("/api/v1/home"), null).andExpect(status().isForbidden());
    }
}
