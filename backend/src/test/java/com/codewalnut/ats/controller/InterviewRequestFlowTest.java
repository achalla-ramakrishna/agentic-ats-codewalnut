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

    @Autowired
    private com.codewalnut.ats.client.FakeCalendarClient calendar;

    @Autowired
    private com.codewalnut.ats.repository.InterviewRepository interviewRepository;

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
        // INT-47: the interviewer, and nobody else, is emailed the page with the candidate's details and the feedback form.
        String page2 = "interviews/" + JsonPath.read(scheduled, "$.interviewId") + "/feedback";
        assertThat(mail.sent().stream().filter(m -> m.body().contains(page2))).extracting(MailClient.Email::to)
                .contains("hiring.manager@codewalnut.test").doesNotContain("asha." + tag + "@gmail.com");
        assertThat((String) JsonPath.read(scheduled, "$.notice")).startsWith("Emailed the link");
        assertThat((String) JsonPath.read(call(get("/api/v1/public/interview-window/" + token), null).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8), "$.status")).isEqualTo("SCHEDULED");
        call(post("/api/v1/interview-requests/" + id + "/schedule").with(HM), "{\"startsAt\":\"" + day + "T16:00\"}")
                .andExpect(status().isBadRequest());
        // INT-43: the candidate is on this invite, so it never carries the note written to the interviewers.
        var invite = calendar.created().stream().filter(i -> i.attendees().contains("asha." + tag + "@gmail.com")).findFirst().orElseThrow();
        assertThat(invite.title()).isEqualTo("Personal interview – Java Developer " + tag);
        assertThat(invite.description()).doesNotContain("Please review these profiles", "/interviews/", "/feedback");
    }

    /** Asks for the round's times, gives them as the candidate, books it as the interviewer, and returns the interview's id. */
    private UUID book(String job, String application, String round, String subject) throws Exception {
        ok(RECRUITER, post("/api/v1/interview-requests"), """
                {"applicationIds":["%s"],"interviewerEmails":["hiring.manager@codewalnut.test"],"schedulerEmail":"lead@codewalnut.test",
                 "durationMinutes":45,"subject":"%s","message":"Internal note.","round":"%s"}""".formatted(application, subject, round));
        String open = ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null);
        List<String> links = JsonPath.read(open, "$[?(@.round=='" + round + "')].candidateLink");
        List<String> ids = JsonPath.read(open, "$[?(@.round=='" + round + "')].id");
        String day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2).toString();
        call(post("/api/v1/public/interview-window/" + links.get(0).substring(links.get(0).indexOf("interview-window/") + 17)),
                "{\"windows\":[{\"date\":\"" + day + "\",\"from\":\"10:00\",\"to\":\"12:00\"}]}").andExpect(status().isOk());
        ok(HM, post("/api/v1/interview-requests/" + ids.get(0) + "/schedule"), "{\"startsAt\":\"" + day + "T10:00\"}");
        return interviewRepository.findByApplicationIdOrderByStartAtDesc(UUID.fromString(application)).stream()
                .filter(i -> i.getRound() != null && i.getRound().name().equals(round)).findFirst().orElseThrow().getId();
    }

    private void held(UUID interviewId) {
        var i = interviewRepository.findById(interviewId).orElseThrow();
        i.setStartAt(java.time.Instant.now().minusSeconds(7200));
        i.setEndAt(java.time.Instant.now().minusSeconds(4500));
        interviewRepository.save(i);
    }

    private String nextStep(String job, String application) throws Exception {
        List<String> codes = JsonPath.read(ok(RECRUITER, get("/api/v1/workflow?jobId=" + job), null),
                "$.rows[?(@.applicationId=='" + application + "')].nextStep.code");
        return codes.get(0);
    }

    /** INT-40, INT-41, INT-42: in person interview, its feedback by email link, then the HR round. */
    @Test
    void feedbackIsAskedForAndAYesLeadsToTheHrRound() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"),
                "{\"title\":\"Rounds Java " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String asha = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Asha Rounds\",\"email\":\"asha.r." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        int before = mail.sent().size();
        UUID inPerson = book(job, asha, "IN_PERSON", "In person interview");
        assertThat(mail.sent().get(before).body()).contains("an in person interview with our team", "45 minutes");
        // INT-47: with a round, the scheduler is only on the invite, so only the interviewer gets the page.
        assertThat(mail.sent().stream().filter(m -> m.body().contains("interviews/" + inPerson + "/feedback"))).extracting(MailClient.Email::to)
                .containsExactly("hiring.manager@codewalnut.test");
        String ask = "/api/v1/interviews/" + inPerson + "/ask-feedback";

        // Not before it starts, and only the hiring team.
        call(post(ask).with(RECRUITER), null).andExpect(status().isBadRequest());
        held(inPerson);
        call(post(ask).with(HM), null).andExpect(status().isForbidden());
        String dash = ok(RECRUITER, get("/api/v1/jobs/" + job + "/dashboard"), null);
        assertThat((String) JsonPath.read(dash, "$.rows[0].step")).isEqualTo("In person interview · Done · feedback due");
        assertThat((String) JsonPath.read(dash, "$.rows[0].waitingOn")).isEqualTo("Interviewer");
        assertThat(nextStep(job, asha)).isEqualTo("FEEDBACK");

        // Only the interviewer is asked; the scheduler is on the invite but owes nothing.
        before = mail.sent().size();
        assertThat((String) JsonPath.read(ok(RECRUITER, post(ask), null), "$.message")).startsWith("Asked ");
        List<MailClient.Email> asked = mail.sent().subList(before, mail.sent().size());
        assertThat(asked).extracting(MailClient.Email::to).containsExactly("hiring.manager@codewalnut.test");
        assertThat(asked.get(0).body()).contains("interviews/" + inPerson + "/feedback", "In person interview");
        assertThat((Integer) JsonPath.read(ok(RECRUITER, get("/api/v1/applications/" + asha + "/interview-feedback"), null), "$[0].panelSize")).isEqualTo(1);

        // The interviewer says yes: nobody is left to ask, and the HR round is next.
        String yes = "{\"attendance\":\"HELD\",\"recommendation\":\"YES\",\"reason\":\"Checked against the JD\",\"ratings\":[{\"competency\":\"Problem solving\",\"rating\":4}]}";
        ok(HM, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/interviews/" + inPerson + "/feedback"), yes);
        call(post(ask).with(RECRUITER), null).andExpect(status().isBadRequest());
        assertThat(nextStep(job, asha)).isEqualTo("HR_ROUND");
        assertThat((String) JsonPath.read(ok(RECRUITER, get("/api/v1/jobs/" + job + "/dashboard"), null), "$.rows[0].waitingOn")).isEqualTo("You (book the HR round)");

        // Shortlisting before the HR round doesn't lose it.
        ok(RECRUITER, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/applications/" + asha + "/stage"), "{\"stage\":\"SHORTLISTED\"}");
        assertThat(nextStep(job, asha)).isEqualTo("HR_ROUND");
        UUID hr = book(job, asha, "HR", "HR round");
        dash = ok(RECRUITER, get("/api/v1/jobs/" + job + "/dashboard"), null);
        assertThat((String) JsonPath.read(dash, "$.rows[0].interview")).isEqualTo("Accepted");
        assertThat((String) JsonPath.read(dash, "$.rows[0].step")).startsWith("HR round · On ");
        assertThat((List<Integer>) JsonPath.read(dash, "$.funnel[?(@.key=='hr')].count")).containsExactly(1);
        assertThat(nextStep(job, asha)).isEqualTo("INTERVIEW_SOON");
        held(hr);
        ok(HM, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/interviews/" + hr + "/feedback"), yes);
        assertThat(nextStep(job, asha)).isEqualTo("DECIDE");
        assertThat((String) JsonPath.read(ok(RECRUITER, get("/api/v1/jobs/" + job + "/dashboard"), null), "$.rows[0].waitingOn")).isEqualTo("You (make the offer)");
        String journey = ok(RECRUITER, get("/api/v1/applications/" + asha + "/journey"), null);
        assertThat((List<String>) JsonPath.read(journey, "$.events[*].title")).contains("In person interview booked", "HR round booked");
    }
}
