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

/**
 * PIPE-40: a personal interview request. The profiles go to the interviewers and the scheduler, each candidate is asked
 * for time windows by a private link and moves to "Selected for interview", then an interviewer picks a time inside a
 * window and the Meet is created. Fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class InterviewRequestFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor LEAD = user("lead@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");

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
    void profilesToInterviewersCandidateGivesWindowsInterviewerSchedules() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"),
                "{\"title\":\"Java Developer " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String asha = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Asha Sample\",\"email\":\"asha." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        String noEmail = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Nomail Sample\",\"stage\":\"SCREENING\"}"), "$.id");
        String body = """
                {"applicationIds":["%s","%s"],"interviewerEmails":["hiring.manager@codewalnut.test"],
                 "schedulerEmail":"lead@codewalnut.test","durationMinutes":60,
                 "subject":"Personal interview: Java Developer","message":"Please review these profiles."}""".formatted(asha, noEmail);

        // Only the hiring team sends it.
        call(post("/api/v1/interview-requests").with(HM), body).andExpect(status().isForbidden());
        int before = mail.sent().size();
        String created = ok(RECRUITER, post("/api/v1/interview-requests"), body);
        assertThat((Integer) JsonPath.read(created, "$.created")).isEqualTo(1);
        assertThat((String) JsonPath.read(created, "$.message")).contains("Asked 1 candidate", "Nomail Sample: no email on file");
        List<MailClient.Email> mails = mail.sent().subList(before, mail.sent().size());
        assertThat(mails).extracting(MailClient.Email::to)
                .containsExactly("asha." + tag + "@gmail.com", "hiring.manager@codewalnut.test", "lead@codewalnut.test");
        assertThat(mails.get(0).body()).contains("interview-window/");
        assertThat(mails.get(1).body()).contains("Please review these profiles.", "Asha Sample");

        // Moved to "Selected for interview" in the grid.
        String apps = ok(RECRUITER, get("/api/v1/jobs/" + job + "/applications"), null);
        assertThat((List<String>) JsonPath.read(apps, "$..[?(@.id=='" + asha + "')].stage")).containsExactly("SELECTED_FOR_INTERVIEW");
        assertThat((List<String>) JsonPath.read(apps, "$..[?(@.id=='" + noEmail + "')].stage")).containsExactly("SOURCED");
        // A second request for the same candidate is skipped while this one is open.
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/interview-requests"), body), "$.created")).isZero();

        // The interviewer sees it; someone not on it doesn't.
        String list = ok(HM, get("/api/v1/interview-requests"), null);
        List<String> ids = JsonPath.read(list, "$[?(@.candidateName=='Asha Sample' && @.jobId=='" + job + "')].id");
        String id = ids.get(0);
        assertThat((List<?>) JsonPath.read(ok(INTERVIEWER, get("/api/v1/interview-requests"), null), "$[?(@.id=='" + id + "')]")).isEmpty();
        String link = JsonPath.read(ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null), "$[0].candidateLink");
        String token = link.substring(link.indexOf("interview-window/") + "interview-window/".length());

        // The candidate's link, without signing in: gives two windows.
        String day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2).toString();
        String page = call(get("/api/v1/public/interview-window/" + token), null).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat((String) JsonPath.read(page, "$.firstName")).isEqualTo("Asha");
        call(post("/api/v1/public/interview-window/" + token), """
                {"windows":[{"date":"2020-01-01","from":"10:00","to":"12:00"}]}""").andExpect(status().isBadRequest());
        String given = call(post("/api/v1/public/interview-window/" + token), """
                {"windows":[{"date":"%s","from":"15:00","to":"17:00"},{"date":"%s","from":"10:00","to":"12:00"}],"note":"After 3 pm is best"}"""
                .formatted(day, day)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat((String) JsonPath.read(given, "$.status")).isEqualTo("WINDOWS_GIVEN");
        call(get("/api/v1/public/interview-window/not-a-token"), null).andExpect(status().isNotFound());

        // The interviewer picks a time: outside the windows is refused, inside creates the Meet.
        call(post("/api/v1/interview-requests/" + id + "/schedule").with(HM), "{\"startsAt\":\"" + day + "T13:00\"}")
                .andExpect(status().isBadRequest());
        call(post("/api/v1/interview-requests/" + id + "/schedule").with(INTERVIEWER), "{\"startsAt\":\"" + day + "T15:30\"}")
                .andExpect(status().isForbidden());
        String scheduled = ok(HM, post("/api/v1/interview-requests/" + id + "/schedule"), "{\"startsAt\":\"" + day + "T15:30\"}");
        assertThat((String) JsonPath.read(scheduled, "$.status")).isEqualTo("SCHEDULED");
        assertThat((String) JsonPath.read(scheduled, "$.scheduledAt")).isNotNull();
        assertThat((String) JsonPath.read(call(get("/api/v1/public/interview-window/" + token), null).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8), "$.status")).isEqualTo("SCHEDULED");
        call(post("/api/v1/interview-requests/" + id + "/schedule").with(HM), "{\"startsAt\":\"" + day + "T16:00\"}")
                .andExpect(status().isBadRequest());
    }
}
