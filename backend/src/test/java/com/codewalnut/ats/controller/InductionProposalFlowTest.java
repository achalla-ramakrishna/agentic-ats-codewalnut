package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.codewalnut.ats.client.CalendarClient;
import com.codewalnut.ats.client.FakeCalendarClient;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.MailClient;

/**
 * ONB-39: HR drives the induction plan. Task owners are emailed when assigned; HR proposes session times; the trainer
 * picks one (the Meet goes from their calendar, or HR sends the accepted invites) or asks for another. Fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class InductionProposalFlowTest {

    private static final RequestPostProcessor HR = user("hr@codewalnut.test");
    private static final RequestPostProcessor FINANCE = user("finance@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CalendarClient calendar;

    @Autowired
    private MailClient mailClient;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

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

    @Test
    void ownersAreEmailedAndSessionsArePlannedByHr() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        FakeCalendarClient fake = (FakeCalendarClient) calendar;
        String finance = userId("finance@codewalnut.test");

        // Creating the packet emails each task owner a link to their tasks.
        int before = mail.sent().size();
        String saved = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Plan %s","tasks":[
                  {"title":"Induction program","category":"TRAINING","step":"Induction program","induction":true,
                   "subtasks":["Agentic engineering"]},
                  {"title":"Set up payroll","category":"PAYROLL","defaultAssigneeId":"%s"}]}""".formatted(tag, finance));
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Kiran Test","newHireEmail":"kiran.%s@gmail.com","joiningDate":"%s"}"""
                .formatted(JsonPath.read(saved, "$.id"), tag, today.plusDays(14)));
        String packetId = JsonPath.read(packet, "$.summary.id");
        List<MailClient.Email> owners = mail.sent().subList(before, mail.sent().size()).stream()
                .filter(e -> e.to().equals("finance@codewalnut.test")).toList();
        assertThat(owners).hasSize(1);
        assertThat(owners.get(0).body()).contains("Set up payroll", "onboarding/my-tasks", "attach files");

        String base = "/api/v1/onboarding/packets/" + packetId + "/induction";
        String session = JsonPath.read(ok(HR, get(base), null), "$.sessions[0].id");
        String sbase = base + "/sessions/" + session;
        LocalDateTime one = today.plusDays(3).atTime(10, 0);
        LocalDateTime two = today.plusDays(4).atTime(15, 30);
        String slots = "{\"slots\":[\"" + one + "\",\"" + two + "\"],\"durationMinutes\":45}";

        // Only HR proposes, and only times in the future.
        ok(HR, patch(sbase), "{\"trainerId\":\"" + finance + "\"}");
        call(post(sbase + "/propose").with(FINANCE), slots).andExpect(status().isForbidden());
        call(post(sbase + "/propose").with(HR), "{\"slots\":[\"" + today.minusDays(1).atTime(10, 0) + "\"]}")
                .andExpect(status().isBadRequest());
        before = mail.sent().size();
        String proposed = ok(HR, post(sbase + "/propose"), slots);
        assertThat((String) JsonPath.read(proposed, "$.message")).startsWith("Emailed");
        assertThat((List<String>) JsonPath.read(proposed, "$.session.proposal.slots")).hasSize(2);
        MailClient.Email ask = mail.sent().get(mail.sent().size() - 1);
        assertThat(mail.sent()).hasSize(before + 1);
        assertThat(ask.to()).isEqualTo("finance@codewalnut.test");
        assertThat(ask.subject()).startsWith("Pick a time: Agentic engineering");
        assertThat(ask.body()).contains("45 minutes", "onboarding/induction/" + packetId);

        // The trainer sees the times and can say none work: HR is told.
        String view = ok(FINANCE, get(base), null);
        assertThat((Boolean) JsonPath.read(view, "$.sessions[0].proposal.canAnswer")).isTrue();
        String declined = ok(FINANCE, post(sbase + "/decline"), "{\"note\":\"Mornings only next week\"}");
        assertThat((String) JsonPath.read(declined, "$.session.proposal.reply")).isEqualTo("Mornings only next week");
        assertThat(mail.sent().get(mail.sent().size() - 1).to()).isEqualTo("hr@codewalnut.test");

        // Someone else can't pick; only a proposed time can be picked.
        call(post(sbase + "/accept").with(RECRUITER), "{\"slot\":\"" + one + "\"}").andExpect(status().isForbidden());
        call(post(sbase + "/accept").with(FINANCE), "{\"slot\":\"" + one.plusHours(1) + "\"}").andExpect(status().isBadRequest());

        // The trainer picks one without Google connected: accepted, waiting for HR to send the invite.
        fake.setConnected(false);
        int invites = fake.created().size();
        try {
            String accepted = ok(FINANCE, post(sbase + "/accept"), "{\"slot\":\"" + one + "\"}");
            assertThat((String) JsonPath.read(accepted, "$.message")).contains("HR will send");
            assertThat((Boolean) JsonPath.read(accepted, "$.session.proposal.waitingForInvite")).isTrue();
            assertThat((String) JsonPath.read(accepted, "$.session.proposal.reply")).isNull();
        } finally {
            fake.setConnected(true);
        }
        assertThat(fake.created()).hasSize(invites);
        call(post(base + "/send-accepted").with(FINANCE), null).andExpect(status().isForbidden());
        String sent = ok(HR, post(base + "/send-accepted"), null);
        assertThat((Integer) JsonPath.read(sent, "$.sent")).isEqualTo(1);
        assertThat(fake.created()).hasSize(invites + 1);
        CalendarClient.Invite invite = fake.created().get(invites);
        assertThat(invite.attendees()).contains("finance@codewalnut.test", "kiran." + tag + "@gmail.com");
        String after = ok(HR, get(base), null);
        assertThat((String) JsonPath.read(after, "$.sessions[0].status")).isEqualTo("SCHEDULED");
        assertThat((Boolean) JsonPath.read(after, "$.sessions[0].proposal.waitingForInvite")).isFalse();
        assertThat((Integer) JsonPath.read(ok(HR, post(base + "/send-accepted"), null), "$.sent")).isZero();

        // HR proposes again; with Google connected the trainer's pick sends (moves) the invite at once.
        ok(HR, post(sbase + "/propose"), "{\"slots\":[\"" + two + "\"]}");
        String moved = ok(FINANCE, post(sbase + "/accept"), "{\"slot\":\"" + two + "\"}");
        assertThat((String) JsonPath.read(moved, "$.message")).contains("Google Meet invite has gone");
        assertThat((Boolean) JsonPath.read(moved, "$.session.proposal.waitingForInvite")).isFalse();
    }

    /** ONB-45: a Meet invite always reaches the new hire and whoever runs the session, or it doesn't go. */
    @Test
    void invitesWaitForTheNewHiresEmailAndSomeoneToRunTheSession() throws Exception {
        FakeCalendarClient fake = (FakeCalendarClient) calendar;
        String finance = userId("finance@codewalnut.test");
        String template = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"No email %s","tasks":[
                  {"title":"Induction program","category":"TRAINING","step":"Induction program","induction":true,
                   "subtasks":["Agentic engineering","Great pull requests"]}]}""".formatted(tag));
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Noor Test","joiningDate":"%s"}"""
                .formatted(JsonPath.read(template, "$.id"), today.plusDays(14)));
        String packetId = JsonPath.read(packet, "$.summary.id");
        String base = "/api/v1/onboarding/packets/" + packetId + "/induction";
        String view = ok(HR, get(base), null);
        assertThat((String) JsonPath.read(view, "$.newHireEmail")).isNull();
        String first = base + "/sessions/" + JsonPath.read(view, "$.sessions[0].id");
        String second = base + "/sessions/" + JsonPath.read(view, "$.sessions[1].id");
        LocalDateTime slot = today.plusDays(3).atTime(10, 0);
        String when = "{\"startsAt\":\"" + slot + "\"}";
        ok(HR, patch(first), "{\"trainerId\":\"" + finance + "\"}");

        // No email for the new hire: nothing goes, and the message says what to add.
        int invites = fake.created().size();
        String refused = call(post(first + "/schedule").with(HR), when).andExpect(status().isBadRequest()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(refused).contains("Add Noor Test's email to the packet first");

        // The trainer can still pick a time; it is kept for HR, who is told the same thing.
        ok(HR, post(first + "/propose"), "{\"slots\":[\"" + slot + "\"]}");
        String accepted = ok(FINANCE, post(first + "/accept"), "{\"slot\":\"" + slot + "\"}");
        assertThat((String) JsonPath.read(accepted, "$.message")).contains("HR will send", "Noor Test's email");
        assertThat((Boolean) JsonPath.read(accepted, "$.session.proposal.waitingForInvite")).isTrue();
        String none = ok(HR, post(base + "/send-accepted"), null);
        assertThat((Integer) JsonPath.read(none, "$.sent")).isZero();
        assertThat((String) JsonPath.read(none, "$.message")).contains("No invites sent", "Noor Test's email");
        assertThat(fake.created()).hasSize(invites);

        // Email added: the accepted time goes to the new hire and the trainer, and nobody else.
        String email = "noor." + tag + "@gmail.com";
        ok(HR, put("/api/v1/onboarding/packets/" + packetId), """
                {"newHireName":"Noor Test","newHireEmail":"%s","joiningDate":"%s"}""".formatted(email, today.plusDays(14)));
        assertThat((String) JsonPath.read(ok(HR, get(base), null), "$.newHireEmail")).isEqualTo(email);
        assertThat((Integer) JsonPath.read(ok(HR, post(base + "/send-accepted"), null), "$.sent")).isEqualTo(1);
        assertThat(fake.created()).hasSize(invites + 1);
        assertThat(fake.created().get(invites).attendees()).containsExactly(email, "finance@codewalnut.test");

        // Nobody runs the second session yet (no trainer, no mentor): that is asked for too.
        refused = call(post(second + "/schedule").with(HR), when).andExpect(status().isBadRequest()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(refused).contains("Choose who runs");
        assertThat(fake.created()).hasSize(invites + 1);
    }

    /** ONB-47: colleagues can be added to a session's Meet invite, on top of the new hire and whoever runs it. */
    @Test
    void colleaguesCanBeAddedToASessionsMeetInvite() throws Exception {
        FakeCalendarClient fake = (FakeCalendarClient) calendar;
        String finance = userId("finance@codewalnut.test");
        String insurance = userId("insurance@codewalnut.test");
        String it = userId("it@codewalnut.test");
        String template = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Guests %s","tasks":[
                  {"title":"Induction program","category":"TRAINING","step":"Induction program","induction":true,
                   "subtasks":["Agentic engineering"]}]}""".formatted(tag));
        String email = "guests." + tag + "@gmail.com";
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Meera Test","newHireEmail":"%s","joiningDate":"%s"}"""
                .formatted(JsonPath.read(template, "$.id"), email, today.plusDays(14)));
        String base = "/api/v1/onboarding/packets/" + JsonPath.read(packet, "$.summary.id") + "/induction";
        String view = ok(HR, get(base), null);
        assertThat((List<?>) JsonPath.read(view, "$.sessions[0].guests")).isEmpty();
        String session = base + "/sessions/" + JsonPath.read(view, "$.sessions[0].id");
        ok(HR, patch(session), "{\"trainerId\":\"" + finance + "\"}");

        // Adding guests sends nothing by itself; the trainer named as a guest too is invited once.
        int invites = fake.created().size();
        String guests = "{\"guestIds\":[\"" + insurance + "\",\"" + it + "\",\"" + finance + "\"]}";
        String saved = ok(HR, patch(session), guests);
        assertThat((List<String>) JsonPath.read(saved, "$.guests[*].email"))
                .containsExactly("insurance@codewalnut.test", "it@codewalnut.test", "finance@codewalnut.test");
        assertThat(fake.created()).hasSize(invites);

        // Other changes keep them, and the invite reaches everyone.
        ok(HR, patch(session), "{\"durationMinutes\":45}");
        ok(HR, post(session + "/schedule"), "{\"startsAt\":\"" + today.plusDays(3).atTime(11, 0) + "\"}");
        assertThat(fake.created()).hasSize(invites + 1);
        assertThat(fake.created().get(invites).attendees()).containsExactly(
                email, "finance@codewalnut.test", "insurance@codewalnut.test", "it@codewalnut.test");

        // Only colleagues who can work onboarding tasks, chosen by whoever runs the session.
        call(patch(session).with(HR), "{\"guestIds\":[\"" + UUID.randomUUID() + "\"]}").andExpect(status().isBadRequest());
        call(patch(session).with(RECRUITER), guests).andExpect(status().isForbidden());
        assertThat((List<?>) JsonPath.read(ok(HR, get(base), null), "$.sessions[0].guests")).hasSize(3);

        // An empty list removes them.
        assertThat((List<?>) JsonPath.read(ok(HR, patch(session), "{\"guestIds\":[]}"), "$.guests")).isEmpty();
    }
}
