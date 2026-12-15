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

/** PIPE-42: the daily hiring brief, from Grove's own records. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class HiringBriefFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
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
    void showsThePipelineTheNextThreeDaysAndWhatNeedsADecision() throws Exception {
        String title = "Brief Developer " + tag;
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"),
                "{\"title\":\"" + title + "\",\"hiringType\":\"INTERNAL\",\"openings\":3}"), "$.id");
        String asha = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Asha Brief\",\"email\":\"asha.b." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        String ravi = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Ravi Brief\",\"email\":\"ravi.b." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        ok(RECRUITER, post("/api/v1/interview-requests"), """
                {"applicationIds":["%s","%s"],"interviewerEmails":["hiring.manager@codewalnut.test"],"durationMinutes":30,
                 "subject":"Personal interview"}""".formatted(asha, ravi));
        List<String> links = JsonPath.read(ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null), "$[*].candidateLink");
        List<String> names = JsonPath.read(ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null), "$[*].candidateName");
        List<String> ids = JsonPath.read(ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null), "$[*].id");
        String day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1).toString();
        for (String link : links) {
            String token = link.substring(link.indexOf("interview-window/") + "interview-window/".length());
            call(post("/api/v1/public/interview-window/" + token), """
                    {"windows":[{"date":"%s","from":"10:00","to":"12:00"}]}""".formatted(day)).andExpect(status().isOk());
        }
        // Asha is booked for tomorrow; Ravi has given times and is waiting for a pick.
        ok(HM, post("/api/v1/interview-requests/" + ids.get(names.indexOf("Asha Brief")) + "/schedule"), "{\"startsAt\":\"" + day + "T10:00\"}");

        call(get("/api/v1/hiring-brief").with(REVIEWER), null).andExpect(status().isForbidden());
        String brief = ok(RECRUITER, get("/api/v1/hiring-brief"), null);
        assertThat((List<Integer>) JsonPath.read(brief, "$.openings[?(@.title=='" + title + "')].applications")).containsExactly(2);
        assertThat((List<Integer>) JsonPath.read(brief, "$.openings[?(@.title=='" + title + "')].seats")).containsExactly(3);
        assertThat((List<Integer>) JsonPath.read(brief, "$.openings[?(@.title=='" + title + "')].selectedForInterview")).containsExactly(2);
        assertThat((List<String>) JsonPath.read(brief, "$.days[1].interviews[*].candidate")).contains("Asha Brief");
        assertThat((String) JsonPath.read(brief, "$.days[1].label")).startsWith("Tomorrow · ");
        assertThat((List<String>) JsonPath.read(brief, "$.decisions[?(@.kind=='WINDOWS_GIVEN')].detail"))
                .anyMatch(d -> d.contains("Ravi Brief"));
        assertThat((String) JsonPath.read(brief, "$.headline")).contains("selected for interview");
        assertThat(mailClient).isNotNull();
    }
}
