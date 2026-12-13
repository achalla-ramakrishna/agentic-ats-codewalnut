package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.FakeWhatsAppClient;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.client.WhatsAppClient;
import com.codewalnut.ats.domain.InductionSession;
import com.codewalnut.ats.security.CompanyScope;
import com.codewalnut.ats.service.InductionReminderService;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * ONB-34: reminders for induction sessions. WhatsApp to the new hire a day and an hour before (once each, again after
 * the session moves); "Send reminder" emails the new hire, trainer and mentor from the sender's Gmail and WhatsApps
 * the new hire. Fake mail, WhatsApp and calendar; fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class InductionReminderFlowTest {

    private static final RequestPostProcessor HR = user("hr@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WhatsAppClient whatsAppClient;

    @Autowired
    private MailClient mailClient;

    @Autowired
    private InductionReminderService reminders;

    @Autowired
    private CompanyScope companyScope;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final LocalDate today = LocalDate.now(INDIA);

    @AfterEach
    void reset() {
        whatsApp().setApiEnabled(false);
        whatsApp().setFailing(false);
        mail().setConnected(true);
    }

    private FakeWhatsAppClient whatsApp() {
        return (FakeWhatsAppClient) whatsAppClient;
    }

    private FakeMailClient mail() {
        return (FakeMailClient) mailClient;
    }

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

    private String userId(String email) throws Exception {
        return JsonPath.<List<String>>read(ok(HR, get("/api/v1/onboarding/options"), null),
                "$.assignees[?(@.email == '" + email + "')].id").get(0);
    }

    private List<WhatsAppClient.Outgoing> whatsAppsTo(String phone) {
        return whatsApp().sent().stream().filter(m -> m.to().equals(phone)).toList();
    }

    private void runJob(Instant now) {
        for (UUID id : reminders.due(now)) {
            companyScope.runAsOwnerOf(InductionSession.class, id, () -> reminders.remindAuto(id, now));
        }
    }

    @Test
    void remindersGoByWhatsAppAndEmail() throws Exception {
        // A unique fake number per run: the fakes keep what they sent for the whole test run.
        String digits = "9" + String.format("%09d", Math.abs(tag.hashCode()) % 1_000_000_000);
        String phone = "91" + digits;
        String newHireEmail = "meera." + tag + "@gmail.com";
        String template = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Reminders %s","tasks":[
                  {"title":"Induction program","category":"TRAINING","step":"Induction program","induction":true,
                   "subtasks":["Agentic engineering","Architecture %s"]}]}""".formatted(tag, tag));
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Meera Test","newHireEmail":"%s","newHirePhone":"+91 %s",
                 "clientName":"Maersk %s","joiningDate":"%s"}""".formatted(JsonPath.read(template, "$.id"),
                newHireEmail, digits, tag, today.plusDays(14)));
        String base = "/api/v1/onboarding/packets/" + JsonPath.read(packet, "$.summary.id") + "/induction";
        String induction = ok(HR, get(base), null);
        String sid = JsonPath.read(induction, "$.sessions[0].id");
        String other = JsonPath.read(induction, "$.sessions[1].id");
        ok(HR, put(base + "/mentor"), "{\"mentorId\":\"" + userId("mentor@codewalnut.test") + "\"}");
        ok(HR, patch(base + "/sessions/" + sid), "{\"trainerId\":\"" + userId("finance@codewalnut.test") + "\"}");

        // WhatsApp Business off: the page says why there are no automatic reminders.
        String scheduled = ok(HR, post(base + "/sessions/" + sid + "/schedule"),
                "{\"startsAt\":\"" + today.plusDays(2) + "T10:30:00\"}");
        assertThat((Boolean) JsonPath.read(scheduled, "$.reminders.autoWhatsApp")).isFalse();
        assertThat((String) JsonPath.read(scheduled, "$.reminders.autoProblem")).contains("WhatsApp Business");
        assertThat((String) JsonPath.read(scheduled, "$.reminders.whatsAppLink")).startsWith("https://wa.me/" + phone);
        Instant start = today.plusDays(2).atTime(10, 30).atZone(INDIA).toInstant();

        whatsApp().setApiEnabled(true);
        assertThat((Boolean) JsonPath.read(ok(HR, get(base), null), "$.sessions[0].reminders.autoWhatsApp")).isTrue();

        // Not yet: more than a day away.
        runJob(start.minus(Duration.ofHours(30)));
        assertThat(whatsAppsTo(phone)).isEmpty();

        // A day before: once.
        Instant dayBefore = start.minus(Duration.ofHours(23));
        runJob(dayBefore);
        runJob(dayBefore.plus(Duration.ofMinutes(5)));
        assertThat(whatsAppsTo(phone)).hasSize(1);
        WhatsAppClient.Outgoing day = whatsAppsTo(phone).get(0);
        assertThat(day.firstName()).isEqualTo("Meera");
        assertThat(day.freeForm()).isFalse();
        assertThat(day.text()).startsWith("A reminder of your induction session \"Agentic engineering\" tomorrow")
                .contains("10:30 am IST").contains("fake-meet");

        // An hour before: once.
        Instant hourBefore = start.minus(Duration.ofMinutes(60));
        runJob(hourBefore);
        runJob(hourBefore.plus(Duration.ofMinutes(5)));
        assertThat(whatsAppsTo(phone)).hasSize(2);
        assertThat(whatsAppsTo(phone).get(1).text()).contains("today at 10:30 am IST (in about an hour)");
        assertThat(reminders.due(hourBefore.plus(Duration.ofMinutes(10))).stream().map(UUID::toString)).doesNotContain(sid);
        String seen = ok(HR, get(base), null);
        assertThat((String) JsonPath.read(seen, "$.sessions[0].reminders.dayAt")).isNotNull();
        assertThat((String) JsonPath.read(seen, "$.sessions[0].reminders.hourAt")).isNotNull();

        // Moving the session starts the reminders again.
        String moved = ok(HR, post(base + "/sessions/" + sid + "/schedule"),
                "{\"startsAt\":\"" + today.plusDays(3) + "T15:00:00\"}");
        assertThat((Object) JsonPath.read(moved, "$.reminders.dayAt")).isNull();
        assertThat((Object) JsonPath.read(moved, "$.reminders.hourAt")).isNull();
        // ...and tells the new hire it moved.
        assertThat(whatsAppsTo(phone)).hasSize(3);
        assertThat(whatsAppsTo(phone).get(2).text()).startsWith("Your induction session \"Agentic engineering\" has moved to ")
                .contains("3:00 pm IST");
        assertThat((String) JsonPath.read(moved, "$.reminders.lastNote"))
                .isEqualTo("Moved: sent email and WhatsApp to Meera");

        // Scheduled at short notice: no "tomorrow" message, only the hour-before one.
        Instant soon = today.plusDays(3).atTime(15, 0).atZone(INDIA).toInstant();
        runJob(soon.minus(Duration.ofMinutes(90)));
        assertThat(whatsAppsTo(phone)).hasSize(3);
        runJob(soon.minus(Duration.ofMinutes(50)));
        assertThat(whatsAppsTo(phone)).hasSize(4);

        // "Send reminder": email to the new hire, trainer and mentor from HR's Gmail, plus WhatsApp to the new hire.
        call(post(base + "/sessions/" + sid + "/remind").with(RECRUITER), null).andExpect(status().isForbidden());
        call(post(base + "/sessions/" + other + "/remind").with(HR), null).andExpect(status().isBadRequest());
        int mails = mail().sent().size();
        String reminded = ok(HR, post(base + "/sessions/" + sid + "/remind"), null);
        List<MailClient.Email> emails = mail().sent().subList(mails, mail().sent().size());
        assertThat(emails).extracting(MailClient.Email::to)
                .containsExactly(newHireEmail, "finance@codewalnut.test", "mentor@codewalnut.test");
        assertThat(emails.get(0).subject()).startsWith("Reminder: Induction – Agentic engineering, ").endsWith("3:00 pm IST");
        assertThat(emails.get(0).body()).startsWith("Hi Meera,").contains("fake-meet").contains("/welcome");
        assertThat(emails.get(1).body()).contains("Meera Test's induction session (you're the trainer)")
                .doesNotContain("/welcome");
        assertThat(emails.get(2).body()).contains("(you're the mentor)");
        assertThat(whatsAppsTo(phone)).hasSize(5);
        assertThat((String) JsonPath.read(reminded, "$.reminders.lastNote"))
                .isEqualTo("Reminder: sent email to 3 people and WhatsApp to Meera");
        assertThat((String) JsonPath.read(reminded, "$.reminders.lastBy.email")).isEqualTo("hr@codewalnut.test");

        // Google not connected: WhatsApp still goes, and the page says why the email didn't.
        mail().setConnected(false);
        reminded = ok(HR, post(base + "/sessions/" + sid + "/remind"), null);
        assertThat((String) JsonPath.read(reminded, "$.reminders.lastNote"))
                .isEqualTo("Reminder: sent WhatsApp to Meera; email not sent: connect Google to send from your Gmail");
    }

    @Test
    void mentorsRunTheInductionAndPeopleAreToldWhenThingsArePlanned() throws Exception {
        RequestPostProcessor mentorUser = user("mentor@codewalnut.test");
        String newHireEmail = "arjun." + tag + "@gmail.com";
        String mentorId = userId("mentor@codewalnut.test");

        // Only people with the Onboarding mentor role (or admins) can be mentors.
        String options = ok(HR, get("/api/v1/onboarding/options"), null);
        assertThat((List<String>) JsonPath.read(options, "$.mentors[*].email")).contains("mentor@codewalnut.test")
                .doesNotContain("it@codewalnut.test", "finance@codewalnut.test");

        String template = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Mentoring %s","tasks":[
                  {"title":"Induction program","category":"TRAINING","step":"Induction program","induction":true,
                   "subtasks":["Great pull requests","Domain %s"]}]}""".formatted(tag, tag));
        String body = """
                {"templateId":"%s","newHireName":"Arjun Test","newHireEmail":"%s","clientName":"Wordly %s",
                 "joiningDate":"%s","mentorId":"%s"}""";
        call(post("/api/v1/onboarding/packets").with(HR), body.formatted(JsonPath.read(template, "$.id"), newHireEmail,
                tag, today.plusDays(10), userId("it@codewalnut.test"))).andExpect(status().isBadRequest());

        // The mentor is chosen when the packet starts, and is emailed.
        int mails = mail().sent().size();
        String packet = ok(HR, post("/api/v1/onboarding/packets"), body.formatted(JsonPath.read(template, "$.id"),
                newHireEmail, tag, today.plusDays(10), mentorId));
        String packetId = JsonPath.read(packet, "$.summary.id");
        List<MailClient.Email> toMentor = mail().sent().subList(mails, mail().sent().size()).stream()
                .filter(e -> e.to().equals("mentor@codewalnut.test")).toList();
        assertThat(toMentor).hasSize(1);
        assertThat(toMentor.get(0).subject()).isEqualTo("You're mentoring Arjun Test");
        assertThat(toMentor.get(0).body()).contains("Wordly " + tag).contains("/onboarding/induction/" + packetId);

        // The mentor sees them under My new hires and runs the induction: schedules and shares materials.
        String nav = ok(mentorUser, get("/api/v1/me"), null);
        assertThat(nav).contains("/onboarding/mentoring");
        assertThat((List<String>) JsonPath.read(ok(mentorUser, get("/api/v1/onboarding/induction/mine"), null),
                "$[?(@.mentor == true)].newHireName")).contains("Arjun Test");
        String base = "/api/v1/onboarding/packets/" + packetId + "/induction";
        String sid = JsonPath.read(ok(mentorUser, get(base), null), "$.sessions[0].id");

        mails = mail().sent().size();
        String scheduled = ok(mentorUser, post(base + "/sessions/" + sid + "/schedule"),
                "{\"startsAt\":\"" + today.plusDays(4) + "T11:00:00\"}");
        List<MailClient.Email> sent = mail().sent().subList(mails, mail().sent().size());
        assertThat(sent).extracting(MailClient.Email::to).containsExactly(newHireEmail);
        assertThat(sent.get(0).subject()).startsWith("Induction session scheduled: Great pull requests, ");
        assertThat(sent.get(0).body()).contains("Your induction session is scheduled:").contains("/welcome");
        assertThat((String) JsonPath.read(scheduled, "$.reminders.lastNote")).isEqualTo("Scheduled: sent email to Arjun");

        // Same time again: nothing new is sent.
        mails = mail().sent().size();
        ok(mentorUser, post(base + "/sessions/" + sid + "/schedule"), "{\"startsAt\":\"" + today.plusDays(4) + "T11:00:00\"}");
        assertThat(mail().sent()).hasSize(mails);

        String fileId = JsonPath.read(mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/v1/onboarding/files")
                        .file(new org.springframework.mock.web.MockMultipartFile("file", "PR-checklist.txt", "text/plain",
                                "Small PRs, clear titles, tests.".getBytes(StandardCharsets.UTF_8)))
                        .with(mentorUser).with(csrf()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mails = mail().sent().size();
        String shared = ok(mentorUser, post(base + "/sessions/" + sid + "/materials"), "{\"fileIds\":[\"" + fileId + "\"]}");
        sent = mail().sent().subList(mails, mail().sent().size());
        assertThat(sent).extracting(MailClient.Email::to).containsExactly(newHireEmail);
        assertThat(sent.get(0).body()).contains("PR-checklist.txt");
        assertThat((String) JsonPath.read(shared, "$.reminders.lastNote")).isEqualTo("Materials: sent email to Arjun");

        // A new mentor: both the mentor and the new hire are told; the page shows what went.
        String changed = ok(HR, put(base + "/mentor"), "{\"mentorId\":null}");
        assertThat((Object) JsonPath.read(changed, "$.notice")).isNull();
        changed = ok(HR, put(base + "/mentor"), "{\"mentorId\":\"" + mentorId + "\"}");
        assertThat((String) JsonPath.read(changed, "$.notice"))
                .isEqualTo("Mentor: emailed Dev; sent email to Arjun");
    }
}
