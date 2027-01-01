package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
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

/** ASMT-60: both review lists put the best match first. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class ReviewOrderFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor REVIEWER = user("reviewer@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private String job;
    private String aiInterview;

    @BeforeEach
    void opening() throws Exception {
        job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Order " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform((who == null ? request : request.with(who)).with(csrf())).andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String candidate(String name, Integer fit) throws Exception {
        String app = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"" + name + "\",\"email\":\""
                + name.toLowerCase() + ".order." + tag + "@gmail.com\",\"stage\":\"SOURCED\"}"), "$.id");
        if (fit != null) {
            jdbc.update("INSERT INTO candidate_insight (id, application_id, status, fit_percent, company_id) SELECT UUID_TO_BIN(UUID()), id, 'DONE', ?, "
                    + "company_id FROM application WHERE id = UUID_TO_BIN(?)", fit, app);
        }
        return app;
    }

    private void tookAiInterview(String app, int score) throws Exception {
        if (aiInterview == null) {
            aiInterview = JsonPath.read(ok(RECRUITER, post("/api/v1/ai-interviews"), "{\"jobId\":\"" + job + "\",\"durationMinutes\":60}"),
                    "$.interview.summary.id");
        }
        String sent = ok(RECRUITER, post("/api/v1/ai-interviews/coffee-chats"), "{\"applicationIds\":[\"" + app + "\"],\"dueDays\":2,\"sendEmail\":false}");
        jdbc.update("UPDATE assessment_invite SET assessment_id = UUID_TO_BIN(?), status = 'SUBMITTED', submitted_at = NOW(6), evaluation = 'DONE', "
                + "ai_score = ? WHERE id = UUID_TO_BIN(?)", aiInterview, score, JsonPath.<String>read(sent, "$.sent[0]"));
    }

    private void handsIn(String app, String repository) throws Exception {
        ok(RECRUITER, post("/api/v1/take-homes"), """
                {"applicationIds":["%s"],"template":"GREENFIELD","revision":"main","effortHours":8,"dueDays":5,"email":false}""".formatted(app));
        String link = JsonPath.<List<String>>read(codingList(), "$[?(@.applicationId=='" + app + "')].link").getFirst();
        ok(null, post("/api/v1/public/assignment/" + link.substring(link.indexOf("assignment/") + "assignment/".length())),
                "{\"prUrl\":\"https://github.com/asha/" + repository + "/pull/1\"}");
    }

    private String codingList() throws Exception {
        return ok(RECRUITER, get("/api/v1/take-homes?jobId=" + job), null);
    }

    private void reject(String app) throws Exception {
        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Not this time\"}");
    }

    @Test
    void theAiInterviewListPutsTheBestMatchFirstAndWhoeverIsOutLast() throws Exception {
        String high = candidate("High", 90);
        tookAiInterview(high, 50); // (90 × 40 + 50 × 30) / 70 = 73
        String talker = candidate("Talker", 40);
        tookAiInterview(talker, 80); // (40 × 40 + 80 × 30) / 70 = 57
        String unread = candidate("Unread", null);
        tookAiInterview(unread, 65); // no résumé read: the interview alone
        String out = candidate("Out", 95);
        tookAiInterview(out, 95);
        reject(out);

        String mine = "$.interviews[?(@.jobId=='" + job + "')]";
        String list = ok(REVIEWER, get("/api/v1/ai-reviews"), null);
        assertThat(JsonPath.<List<String>>read(list, mine + ".candidateName")).containsExactly("High", "Unread", "Talker", "Out");
        assertThat(JsonPath.<List<Integer>>read(list, mine + ".match.points")).containsExactly(73, 65, 57, 95);
        assertThat(JsonPath.<List<Integer>>read(list, mine + ".match.jobFit")).containsExactly(90, null, 40, 95);
        assertThat(JsonPath.<List<String>>read(list, mine + ".match.closed")).containsExactly(null, null, null, "Rejected");
        // Somebody's own list stays at the top of it (AINT-39).
        jdbc.update("UPDATE assessment_invite SET assigned_reviewer_email = 'reviewer@codewalnut.test' WHERE application_id = UUID_TO_BIN(?)", talker);
        assertThat(JsonPath.<List<String>>read(ok(REVIEWER, get("/api/v1/ai-reviews"), null), mine + ".candidateName")).first().isEqualTo("Talker");
    }

    @Test
    void codeCountsOnceItIsHandedInAndScored() throws Exception {
        String coder = candidate("Coder", 70);
        handsIn(coder, "order-" + tag);
        String list = codingList();
        String row = "$[?(@.applicationId=='" + coder + "')]";
        int code = JsonPath.<List<Integer>>read(list, row + ".codeReview.score").getFirst();
        int most = JsonPath.<List<Integer>>read(list, row + ".codeReview.most").getFirst();
        int percent = Math.round(100f * code / most);
        assertThat(JsonPath.<List<Integer>>read(list, row + ".match.code")).containsExactly(percent);
        assertThat(JsonPath.<List<Integer>>read(list, row + ".match.aiInterview")).as("not taken, so left out").containsExactly((Integer) null);
        assertThat(JsonPath.<List<Integer>>read(list, row + ".match.points")).containsExactly(Math.round((70 * 40 + percent * 30) / 70f));
    }
}
