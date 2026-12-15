package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.MailClient;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import java.util.Map;

/**
 * ASMT-50: the hands-on coding assignment. Drafted from the JD, approved by the interviewers (emailed), shared with a
 * candidate on a call by a private link, handed in, and scored into the team notes. Fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class HandsOnFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor LEAD = user("lead@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final RequestPostProcessor REVIEWER = user("reviewer@codewalnut.test");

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
    void draftedFromTheJdApprovedByInterviewersDoneLiveAndScored() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), """
                {"title":"Java Full Stack Developer %s","hiringType":"INTERNAL","description":"**Must have**\\n- Java 17 and Spring Boot\\n- React\\n- SQL"}"""
                .formatted(tag)), "$.id");
        String app = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Ravi Sample\",\"email\":\"ravi." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");

        // Nothing yet; only the hiring team drafts it; drafted from the JD (template without an AI key).
        call(get("/api/v1/jobs/" + job + "/hands-on").with(RECRUITER), null).andExpect(status().isNoContent());
        call(post("/api/v1/jobs/" + job + "/hands-on/draft").with(INTERVIEWER), null).andExpect(status().isForbidden());
        call(get("/api/v1/jobs/" + job + "/hands-on").with(REVIEWER), null).andExpect(status().isForbidden());
        String drafted = ok(RECRUITER, post("/api/v1/jobs/" + job + "/hands-on/draft"), null);
        String id = JsonPath.read(drafted, "$.id");
        assertThat((String) JsonPath.read(drafted, "$.title")).isEqualTo("Meeting-room booking service");
        assertThat((String) JsonPath.read(drafted, "$.brief")).contains("Java 17 and Spring Boot", "AI tool");
        assertThat((List<String>) JsonPath.read(drafted, "$.requirements")).anyMatch(r -> r.contains("React or Angular"));
        assertThat((List<String>) JsonPath.read(drafted, "$.rubric")).hasSize(6);
        assertThat((String) JsonPath.read(drafted, "$.status")).isEqualTo("DRAFT");

        // Edited, then sent to two interviewers, who are emailed.
        ok(RECRUITER, put("/api/v1/hands-on/" + id), """
                {"title":"Meeting-room booking","brief":"Build the booking core. AI tools allowed.","requirements":"- Book a slot\\n- No double booking",
                 "openQuestions":"Who may cancel?","deliverables":"GitHub repo\\nREADME","minutes":90,
                 "rubric":"Plans before coding\\nOwns the AI's output\\nTests","walkthrough":"Share screen"}""");
        assertThat((List<String>) JsonPath.read(ok(RECRUITER, get("/api/v1/hands-on/interviewers"), null), "$[*].email"))
                .contains("hiring.manager@codewalnut.test", "lead@codewalnut.test", "interviewer@codewalnut.test");
        call(post("/api/v1/hands-on/" + id + "/ask").with(RECRUITER), "{\"emails\":[\"reviewer@codewalnut.test\"]}")
                .andExpect(status().isBadRequest());
        int before = mail.sent().size();
        String asked = ok(RECRUITER, post("/api/v1/hands-on/" + id + "/ask"),
                "{\"emails\":[\"hiring.manager@codewalnut.test\",\"lead@codewalnut.test\"]}");
        assertThat((String) JsonPath.read(asked, "$.message")).startsWith("Emailed");
        assertThat((String) JsonPath.read(asked, "$.assignment.status")).isEqualTo("IN_REVIEW");
        List<MailClient.Email> mails = mail.sent().subList(before, mail.sent().size());
        assertThat(mails).extracting(MailClient.Email::to).containsExactly("hiring.manager@codewalnut.test", "lead@codewalnut.test");
        assertThat(mails.get(0).body()).contains("Meeting-room booking (90 minutes)", "No double booking", "Plans before coding",
                "hands-on/" + id);

        // Only those asked answer; one asks for changes (needs a reason), then both approve.
        call(post("/api/v1/hands-on/" + id + "/review").with(INTERVIEWER), "{\"decision\":\"APPROVED\"}").andExpect(status().isForbidden());
        assertThat((Boolean) JsonPath.read(ok(RECRUITER, get("/api/v1/hands-on/" + id), null), "$.canReview")).isFalse();
        assertThat((Boolean) JsonPath.read(ok(HM, get("/api/v1/hands-on/" + id), null), "$.canReview")).isTrue();
        call(post("/api/v1/hands-on/" + id + "/review").with(LEAD), "{\"decision\":\"CHANGES\"}").andExpect(status().isBadRequest());
        assertThat((String) JsonPath.read(ok(LEAD, post("/api/v1/hands-on/" + id + "/review"),
                "{\"decision\":\"CHANGES\",\"comment\":\"Add a time-zone requirement\"}"), "$.assignment.status"))
                .isEqualTo("CHANGES_REQUESTED");
        assertThat(mail.sent().get(mail.sent().size() - 1).to()).isEqualTo("recruiter@codewalnut.test");
        assertThat((String) JsonPath.read(ok(HM, post("/api/v1/hands-on/" + id + "/review"), "{\"decision\":\"APPROVED\"}"),
                "$.assignment.status")).isEqualTo("CHANGES_REQUESTED");
        String approved = ok(LEAD, post("/api/v1/hands-on/" + id + "/review"), "{\"decision\":\"APPROVED\",\"comment\":\"Good now\"}");
        assertThat((String) JsonPath.read(approved, "$.assignment.status")).isEqualTo("APPROVED");
        assertThat((List<?>) JsonPath.read(approved, "$.assignment.reviews")).hasSize(2);

        // On the call: the interviewer makes the candidate's link (once; asking again gives the same one).
        call(post("/api/v1/hands-on/" + id + "/sessions").with(REVIEWER), "{\"applicationId\":\"" + app + "\"}")
                .andExpect(status().isForbidden());
        String withLink = ok(INTERVIEWER, post("/api/v1/hands-on/" + id + "/sessions"), "{\"applicationId\":\"" + app + "\"}");
        String link = JsonPath.read(withLink, "$.assignment.sessions[0].link");
        String token = JsonPath.read(withLink, "$.assignment.sessions[0].token");
        assertThat(link).endsWith("hands-on/do/" + token);
        ok(INTERVIEWER, post("/api/v1/hands-on/" + id + "/sessions"), "{\"applicationId\":\"" + app + "\"}");
        assertThat((List<?>) JsonPath.read(ok(INTERVIEWER, get("/api/v1/hands-on/" + id), null), "$.sessions")).hasSize(1);

        // The candidate opens it without signing in and hands in their repo.
        String page = mockMvc.perform(get("/api/v1/public/hands-on/" + token)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat((String) JsonPath.read(page, "$.firstName")).isEqualTo("Ravi");
        assertThat((String) JsonPath.read(page, "$.brief")).contains("Build the booking core");
        assertThat(page).doesNotContain("Plans before coding"); // the rubric stays with the interviewers
        mockMvc.perform(get("/api/v1/public/hands-on/not-a-token")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/public/hands-on/" + token + "/submit").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"repoUrl\":\"not a link\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/public/hands-on/" + token + "/submit").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"repoUrl\":\"https://github.com/ravi/booking\",\"notes\":\"Used Claude Code with plan mode\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.submitted").value(true));

        // The interviewer scores it; it lands in the candidate's team notes.
        String scored = ok(INTERVIEWER, put("/api/v1/hands-on/sessions/" + token + "/score"), """
                {"scores":{"Plans before coding":4,"Owns the AI's output":5,"Tests":3,"Not a criterion":5},"notes":"Strong planning","verdict":"HIRE"}""");
        assertThat((Map<String, Integer>) JsonPath.read(scored, "$.assignment.sessions[0].scores")).containsOnlyKeys(
                "Plans before coding", "Owns the AI's output", "Tests");
        assertThat((String) JsonPath.read(scored, "$.assignment.sessions[0].repoUrl")).isEqualTo("https://github.com/ravi/booking");
        String notes = ok(RECRUITER, get("/api/v1/applications/" + app + "/messages?channel=TEAM"), null);
        assertThat(notes).contains("scored the hands-on assignment", "Hire", "Average: 4.0/5", "https://github.com/ravi/booking");
    }
}
