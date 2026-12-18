package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.FakeMailReader;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AutopilotAccount;
import com.codewalnut.ats.repository.AutopilotAccountRepository;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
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

/** ONB-41 the Onboarding Autopilot, and PIPE-50 the Autopilot reading its inbox. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class OnboardingAutopilotFlowTest {

    private static final RequestPostProcessor HR = user("hr@codewalnut.test");
    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor IT = user("it@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MailClient mailClient;
    @Autowired
    private FakeMailReader inbox;
    @Autowired
    private AutopilotAccountRepository accounts;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);

    private ResultActions call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request.with(who).with(csrf()));
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(who, request, body).andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
    }

    private String userId(String email) throws Exception {
        return JsonPath.<List<String>>read(ok(HR, get("/api/v1/onboarding/options"), null),
                "$.assignees[?(@.email == '" + email + "')].id").get(0);
    }

    private static final String RULES = """
            {"enabled":%s,"remindBeforeDays":2,"escalateAfterDays":2,"escalateTo":["admin@codewalnut.test"],"nudgeNewHire":true,
             "approvalAfterHours":24,"inductionFollowup":true,"day1Days":2,"notifyEmails":["hr@codewalnut.test"]}""";

    @Test
    void remindsOwnersEscalatesOverdueWorkAndSendsTheDayOneCheckOnce() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        String itId = userId("it@codewalnut.test");
        String financeId = userId("finance@codewalnut.test");
        String template = JsonPath.read(ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Autopilot %s","description":"Test","tasks":[
                  {"title":"Laptop %s","category":"IT_EQUIPMENT","defaultAssigneeId":"%s","dueOffsetDays":-1},
                  {"title":"Payroll %s","category":"PAYROLL","defaultAssigneeId":"%s","dueOffsetDays":-5}
                ]}""".formatted(tag, tag, itId, tag, financeId)), "$.id");
        String job = JsonPath.read(ok(ADMIN, post("/api/v1/jobs"), "{\"title\":\"Onb Auto " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String app = JsonPath.read(ok(ADMIN, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Meera Auto " + tag + "\",\"stage\":\"OFFER_SENT\",\"email\":\"meera." + tag + "@example.com\"}"), "$.id");
        LocalDate joining = today.plusDays(2);
        ok(HR, post("/api/v1/onboarding/packets"),
                "{\"templateId\":\"" + template + "\",\"applicationId\":\"" + app + "\",\"joiningDate\":\"" + joining + "\"}");

        // Only onboarding coordinators; it starts off.
        call(IT, get("/api/v1/onboarding/autopilot"), null).andExpect(status().isForbidden());
        ok(HR, put("/api/v1/onboarding/autopilot"), RULES.formatted("false"));
        assertThat((String) JsonPath.read(ok(HR, post("/api/v1/onboarding/autopilot/run"), null), "$.message")).contains("off");
        ok(HR, put("/api/v1/onboarding/autopilot"), RULES.formatted("true"));

        int before = mail.sent().size();
        ok(HR, post("/api/v1/onboarding/autopilot/run"), null);
        List<MailClient.Email> sent = mail.sent().subList(before, mail.sent().size());
        // Laptop is due tomorrow → IT is reminded; payroll is 3 days overdue → escalated; joining in 2 days → Day-1 check.
        assertThat(sent).anyMatch(e -> e.to().equals("it@codewalnut.test") && e.subject().contains("Laptop " + tag)
                && e.body().contains("onboarding/my-tasks"));
        assertThat(sent).anyMatch(e -> e.to().equals("admin@codewalnut.test") && e.subject().startsWith("Overdue onboarding task: Payroll " + tag));
        assertThat(sent).anyMatch(e -> e.to().equals("hr@codewalnut.test") && e.subject().startsWith("Day-1 check: Meera Auto " + tag)
                && e.body().contains("Payroll " + tag));

        // Each reminder happens once.
        before = mail.sent().size();
        ok(HR, post("/api/v1/onboarding/autopilot/run"), null);
        assertThat(mail.sent().subList(before, mail.sent().size())).noneMatch(e -> e.subject().contains(tag));
        String panel = ok(HR, get("/api/v1/onboarding/autopilot"), null);
        assertThat(JsonPath.<List<String>>read(panel, "$.recent[*].kind")).contains("REMIND_OWNER", "ESCALATE", "DAY1_CHECK");

        ok(HR, put("/api/v1/onboarding/autopilot"), RULES.formatted("false"));
    }

    @Test
    void readsTheInboxSavesRepliesAndRecapsAsNotesAndImportsEmailedResumes() throws Exception {
        inbox.clear();
        AutopilotAccount account = accounts.findFirstByOrderByConnectedAtDesc()
                .orElseGet(() -> AutopilotAccount.builder().build());
        account.setEmail("hiring-bot@codewalnut.test");
        account.setRefreshToken("not-used-in-tests");
        account.setConnectedBy("recruiter@codewalnut.test");
        account.setConnectedAt(Instant.now());
        account.setCanRead(false);
        accounts.save(account);
        // Nothing is read until the account allows it.
        assertThat((String) JsonPath.read(ok(RECRUITER, post("/api/v1/autopilot/inbox/read"), null), "$.message")).contains("hasn't allowed");
        assertThat((Boolean) JsonPath.read(ok(RECRUITER, get("/api/v1/autopilot/inbox"), null), "$.canRead")).isFalse();
        account.setCanRead(true);
        accounts.save(account);

        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"),
                "{\"title\":\"Imagineer Inbox " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String kiran = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Kiran Inbox " + tag + "\",\"email\":\"kiran." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        ok(RECRUITER, put("/api/v1/jobs/" + job + "/autopilot"), """
                {"enabled":true,"resumeMin":0,"chatMin":70,"interviewMin":70,"rejectBelow":40,"coffeeChat":false,"aiInterview":false,
                 "needReviewer":false,"reviewers":[],"codingTemplate":null,"codingRevision":"main","codingReviewer":null,
                 "interviewers":["hiring.manager@codewalnut.test"],"schedulerEmail":null,"interviewMinutes":30,"interviewersPerInterview":1,
                 "pickBySkill":true,"remindAfterDays":2,"rejectEnabled":false,"rejectAsk":true,"notifyEmails":["recruiter@codewalnut.test"]}""");

        inbox.add("m1-" + tag, "Kiran <kiran." + tag + "@gmail.com>", "Re: Your AI Coffee Chat",
                "Hi, I am travelling this week. Could I please get a couple of days more to finish?", Map.of());
        inbox.add("m2-" + tag, "Fathom <no-reply@fathom.video>", "Recap: Interview with Kiran Inbox " + tag,
                "Kiran Inbox " + tag + " explained Spring Boot well; weaker on SQL. https://fathom.video/share/abc", Map.of());
        inbox.add("m3-" + tag, "Asha Student <asha." + tag + "@iitm.ac.in>", "Application: Imagineer Inbox " + tag,
                "Please find my resume attached.", Map.of("asha-cv.pdf", "%PDF-1.4 test resume".getBytes(StandardCharsets.UTF_8)));
        inbox.add("m4-" + tag, "News <news." + tag + "@example.com>", "Weekly digest", "Unsubscribe here", Map.of());

        String result = ok(RECRUITER, post("/api/v1/autopilot/inbox/read"), null);
        assertThat((Integer) JsonPath.read(result, "$.read")).isEqualTo(4);
        String history = ok(RECRUITER, get("/api/v1/applications/" + kiran + "/history"), null);
        assertThat(history).contains("Email from Kiran Inbox " + tag).contains("Meeting recap (Recap: Interview with Kiran").contains("fathom.video/share/abc");

        String items = ok(RECRUITER, get("/api/v1/autopilot/inbox"), null);
        assertThat(JsonPath.<List<String>>read(items, "$.items[?(@.from == 'news." + tag + "@example.com')].kind")).containsExactly("OTHER");
        assertThat(JsonPath.<List<String>>read(items, "$.items[?(@.from == 'asha." + tag + "@iitm.ac.in')].outcome").get(0))
                .contains("Imagineer Inbox " + tag);
        assertThat(JsonPath.<List<String>>read(items, "$.items[?(@.from == 'kiran." + tag + "@gmail.com')].kind")).containsExactly("CANDIDATE_REPLY");

        // Each email once.
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/autopilot/inbox/read"), null), "$.read")).isEqualTo(0);

        account.setCanRead(false);
        accounts.save(account);
        inbox.clear();
    }
}
