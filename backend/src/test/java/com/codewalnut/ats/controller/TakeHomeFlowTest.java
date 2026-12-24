package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/** ASMT-52: take-home coding assignments: sent, opened by link, pull request handed in, reviewed. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class TakeHomeFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor LEAD = user("lead@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MailClient mailClient;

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

    @Test
    void sentOpenedHandedInAndReviewed() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"),
                "{\"title\":\"Senior Java " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String ravi = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Ravi Take\",\"email\":\"ravi.t." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        String body = """
                {"applicationIds":["%s"],"template":"REPAIR","revision":"v1.0","effortHours":4,"dueDays":5,
                 "reviewerEmail":"hiring.manager@codewalnut.test","reviewerGithub":"dhaval-cw","email":true}""".formatted(ravi);

        call(post("/api/v1/take-homes").with(HM), body).andExpect(status().isForbidden());
        call(post("/api/v1/take-homes").with(RECRUITER), body.replace("REPAIR", "OTHER")).andExpect(status().isBadRequest());
        int before = mail.sent().size();
        assertThat((String) JsonPath.read(ok(RECRUITER, post("/api/v1/take-homes"), body), "$.message")).contains("Sent", "1 emailed");
        MailClient.Email email = mail.sent().get(before);
        assertThat(email.to()).isEqualTo("ravi.t." + tag + "@gmail.com");
        assertThat(email.body()).contains("no more than 4 hours", "/assignment/");
        // Only one in progress at a time.
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/take-homes"), body), "$.sent")).isZero();

        // The reviewer sees theirs; another interviewer doesn't.
        String list = ok(HM, get("/api/v1/take-homes"), null);
        List<String> ids = JsonPath.read(list, "$[?(@.candidateName=='Ravi Take')].id");
        String id = ids.get(0);
        assertThat((List<?>) JsonPath.read(ok(LEAD, get("/api/v1/take-homes"), null), "$[?(@.id=='" + id + "')]")).isEmpty();
        String link = JsonPath.read(ok(RECRUITER, get("/api/v1/take-homes?jobId=" + job), null), "$[0].link");
        String token = link.substring(link.indexOf("assignment/") + "assignment/".length());

        // The candidate opens the link (no sign-in), sees the steps, and hands in a pull request.
        String page = call(get("/api/v1/public/assignment/" + token), null).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat((String) JsonPath.read(page, "$.revision")).isEqualTo("v1.0");
        assertThat((String) JsonPath.read(page, "$.reviewerGithub")).isEqualTo("dhaval-cw");
        assertThat((String) JsonPath.read(page, "$.status")).isEqualTo("OPENED");
        call(post("/api/v1/take-homes/" + id + "/review").with(HM), "{\"verdict\":\"HIRE\"}").andExpect(status().isBadRequest());
        call(post("/api/v1/public/assignment/" + token), "{\"prUrl\":\"https://example.com/x\"}").andExpect(status().isBadRequest());
        call(post("/api/v1/public/assignment/" + token), "{\"prUrl\":\"https://github.com/ravi/repair/pull/3\",\"notes\":\"Found 8 of 10\"}")
                .andExpect(status().isOk());

        // The reviewer scores it; it goes into the team notes; another interviewer can't.
        call(post("/api/v1/take-homes/" + id + "/review").with(LEAD), "{\"verdict\":\"HIRE\"}").andExpect(status().isForbidden());
        String review = "/api/v1/take-homes/" + id + "/review";
        String area = "Diagnosis: real root causes, not just symptoms";
        // ASMT-55: an unfinished review is its reviewer's only, and changes nothing for the team.
        String draft = ok(HM, post(review), "{\"draft\":true,\"good\":\"Found the pool leak\",\"scores\":{\"" + area + "\":3}}");
        assertThat((String) JsonPath.read(draft, "$.status")).isEqualTo("SUBMITTED");
        assertThat((String) JsonPath.read(draft, "$.draft.good")).isEqualTo("Found the pool leak");
        String forTeam = ok(RECRUITER, get("/api/v1/take-homes?jobId=" + job), null);
        assertThat(forTeam).doesNotContain("Found the pool leak");
        call(post(review).with(RECRUITER), "{\"draft\":true}").andExpect(status().isForbidden());
        // The decision and its reason are both needed.
        assertThat(call(post(review).with(HM), "{\"reason\":\"Good\"}").andExpect(status().isBadRequest()).andReturn().getResponse()
                .getContentAsString()).contains("verdict");
        assertThat(call(post(review).with(HM), "{\"verdict\":\"HIRE\"}").andExpect(status().isBadRequest()).andReturn().getResponse()
                .getContentAsString()).contains("reason");
        assertThat((String) JsonPath.read(ok(HM, get("/api/v1/take-homes/" + id + "/job"), null), "$.title")).startsWith("Senior Java");
        call(get("/api/v1/take-homes/" + id + "/job").with(LEAD), null).andExpect(status().isNotFound());

        String reviewed = ok(HM, post(review), "{\"scores\":{\"" + area + "\":4},\"comments\":{\"" + area + "\":\"Read the logs first\"},"
                + "\"good\":\"Solid fixes\",\"improve\":\"Few tests\",\"ask\":\"Why a new index?\",\"reason\":\"Real root causes\",\"verdict\":\"HIRE\"}");
        assertThat((String) JsonPath.read(reviewed, "$.review.reason")).isEqualTo("Real root causes");
        assertThat((String) JsonPath.read(reviewed, "$.review.ask")).isEqualTo("Why a new index?");
        assertThat((Object) JsonPath.read(reviewed, "$.draft")).isNull();
        call(post(review).with(HM), "{\"draft\":true}").andExpect(status().isConflict());
        assertThat((String) JsonPath.read(reviewed, "$.status")).isEqualTo("REVIEWED");
        assertThat((Integer) JsonPath.read(reviewed, "$.scores['Diagnosis: real root causes, not just symptoms']")).isEqualTo(4);
        String notes = ok(RECRUITER, get("/api/v1/applications/" + ravi + "/messages?channel=TEAM"), null);
        assertThat(notes).contains("reviewed the coding assignment", "Accepted", "pull/3", "Read the logs first",
                "What needs improving: Few tests", "Ask in the interview: Why a new index?");
        assertThat((String) JsonPath.read(call(get("/api/v1/public/assignment/" + token), null).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8), "$.status")).isEqualTo("REVIEWED");
    }
}
