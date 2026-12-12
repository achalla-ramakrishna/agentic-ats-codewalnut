package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.MailClient.Email;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * ONB-11 and ONB-16: the new hire's own portal. The packet is made in a company created for the test (so it also
 * shows a new hire reaching another company's packet); the new hire signs in with a personal email. The tests run
 * on the built-in assistant (no AI), so readings are exact. Fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class NewHirePortalFlowTest {

    static final byte[] PNG = new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FakeMailClient mail;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final String domain = "joiners-" + tag + ".test";
    private final RequestPostProcessor admin = user("admin@" + domain);
    private final String newHireEmail = "asha." + tag + "@gmail.com";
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

    private String ok(MockHttpSession session, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(request.session(session), body).andExpect(status().is2xxSuccessful()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private MockHttpSession signIn(String email) throws Exception {
        return (MockHttpSession) mockMvc.perform(post("/api/v1/auth/dev-login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getRequest().getSession(false);
    }

    /** A company with a template: the new hire gives payroll details; payroll (the admin) sets it up. */
    private String[] packet() throws Exception {
        ok(user("admin@codewalnut.test"), post("/api/v1/platform/companies"), """
                {"name":"Joiners %s","slug":"joiners-%s","modules":["ONBOARD"],"domains":["%s"],"adminEmail":"admin@%s"}"""
                .formatted(tag, tag, domain, domain));
        String options = ok(admin, get("/api/v1/onboarding/options"), null);
        String adminId = JsonPath.<List<String>>read(options, "$.assignees[?(@.email == 'admin@" + domain + "')].id").get(0);
        String template = JsonPath.read(ok(admin, post("/api/v1/onboarding/templates"), """
                {"name":"Engineer","tasks":[
                  {"title":"Your payroll details","category":"PAYROLL","dueOffsetDays":-7,"newHire":true,"asks":[
                    {"label":"Cancelled cheque","type":"DOCUMENT","documentKind":"BANK_PROOF"},
                    {"label":"IFSC code","type":"TEXT"},
                    {"label":"Bank and branch","type":"TEXT"},
                    {"label":"UAN","type":"TEXT","required":false}]},
                  {"title":"Set up payroll","category":"PAYROLL","dueOffsetDays":-5,"defaultAssigneeId":"%s"},
                  {"title":"Laptop","category":"IT_EQUIPMENT","dueOffsetDays":-1}]}""".formatted(adminId)), "$.id");
        String packet = ok(admin, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Asha Test","newHireEmail":"%s","jobTitle":"Java Developer",
                 "clientName":"Sabre","joiningDate":"%s"}""".formatted(template, newHireEmail, today.plusDays(10)));
        String packetId = JsonPath.read(packet, "$.summary.id");
        String mine = JsonPath.<List<String>>read(packet, "$.tasks[?(@.title == 'Your payroll details')].id").get(0);
        String staff = JsonPath.<List<String>>read(packet, "$.tasks[?(@.title == 'Set up payroll')].id").get(0);
        // A new-hire task is nobody's to assign, so it doesn't count as unassigned; the laptop does.
        assertThat((Integer) JsonPath.read(packet, "$.summary.unassigned")).isEqualTo(1);
        return new String[] {packetId, mine, staff};
    }

    /** ONB-17: the invite goes out by itself when the packet starts, and again when the email is corrected. */
    @Test
    void inviteIsEmailedWhenThePacketStartsAndWhenTheEmailChanges() throws Exception {
        mail.setConnected(true);
        String packetId = packet()[0];
        Email invite = mail.sent().stream().filter(e -> e.to().equals(newHireEmail)).reduce((a, b) -> b).orElseThrow();
        assertThat(invite.subject()).isEqualTo("Welcome to Joiners " + tag + "! Your onboarding is ready");
        assertThat(invite.body()).startsWith("Hi Asha,").contains("/welcome").contains("Your payroll details")
                .doesNotContain("Set up payroll").contains(newHireEmail);
        String view = ok(admin, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat((String) JsonPath.read(view, "$.invite.status")).isEqualTo("SENT");
        assertThat((String) JsonPath.read(view, "$.invite.sentTo")).isEqualTo(newHireEmail);
        assertThat((String) JsonPath.read(view, "$.invite.sentBy")).isEqualTo("admin@" + domain);

        // Changing other details doesn't send it again.
        int before = mail.sent().size();
        String update = """
                {"newHireName":"Asha Test","newHireEmail":"%s","jobTitle":"Java Developer","clientName":"Maersk",
                 "joiningDate":"%s"}""";
        ok(admin, put("/api/v1/onboarding/packets/" + packetId), update.formatted(newHireEmail, today.plusDays(10)));
        assertThat(mail.sent()).hasSize(before);

        // A corrected email gets it, but Gmail isn't connected: the change is saved and HR sees why.
        String corrected = "asha.r." + tag + "@gmail.com";
        mail.setConnected(false);
        try {
            view = ok(admin, put("/api/v1/onboarding/packets/" + packetId), update.formatted(corrected, today.plusDays(10)));
        } finally {
            mail.setConnected(true);
        }
        assertThat((String) JsonPath.read(view, "$.newHireEmail")).isEqualTo(corrected);
        assertThat((String) JsonPath.read(view, "$.invite.status")).isEqualTo("NOT_SENT");
        assertThat((String) JsonPath.read(view, "$.invite.problem")).contains("Connect Google");

        // Send invite, once Google is connected.
        view = ok(admin, post("/api/v1/onboarding/packets/" + packetId + "/invite"), null);
        assertThat((String) JsonPath.read(view, "$.invite.status")).isEqualTo("SENT");
        assertThat((String) JsonPath.read(view, "$.invite.sentTo")).isEqualTo(corrected);
        assertThat(mail.sent().get(mail.sent().size() - 1).to()).isEqualTo(corrected);

        // Only coordinators can send it.
        call(post("/api/v1/onboarding/packets/" + packetId + "/invite").with(user("nobody." + tag + "@gmail.com")), null)
                .andExpect(status().is4xxClientError());
    }

    @Test
    void newHireAnswersByWritingAndUploadingThenStaffSeeIt() throws Exception {
        String[] p = packet();
        String packetId = p[0];
        String task = p[1];
        MockHttpSession asha = signIn(newHireEmail);

        String portal = ok(asha, get("/api/v1/portal/onboarding"), null);
        assertThat((String) JsonPath.read(portal, "$.packets[0].firstName")).isEqualTo("Asha");
        assertThat((String) JsonPath.read(portal, "$.packets[0].companyName")).isEqualTo("Joiners " + tag);
        assertThat((Integer) JsonPath.read(portal, "$.packets[0].daysToJoin")).isEqualTo(10);
        assertThat((String) JsonPath.read(portal, "$.packets[0].nextTaskId")).isEqualTo(task);
        assertThat((List<?>) JsonPath.read(portal, "$.packets[0].yourTasks")).hasSize(1);
        assertThat((List<String>) JsonPath.read(portal, "$.packets[0].teamTasks[*].title"))
                .containsExactly("Set up payroll", "Laptop");
        assertThat((String) JsonPath.read(portal, "$.packets[0].yourTasks[0].whoSees")).contains("HR").contains("payroll");
        assertThat((String) JsonPath.read(ok(admin, get("/api/v1/onboarding/packets/" + packetId), null),
                "$.newHireFirstSeenAt")).isNotNull();

        // She writes in her own words; nothing is saved yet, and her account number isn't read into anything.
        String reading = ok(asha, multipart("/api/v1/portal/onboarding/tasks/" + task + "/read")
                .param("text", "IFSC: HDFC0001234\nBank and branch: HDFC Bank, Koramangala\nAccount number: 50100123456789"),
                null);
        assertThat((List<String>) JsonPath.read(reading, "$.values[*].value"))
                .containsExactlyInAnyOrder("HDFC0001234", "HDFC Bank, Koramangala");
        assertThat((Boolean) JsonPath.read(reading, "$.ai")).isFalse();

        // She confirms; the cheque is still missing, so the task is started but not done.
        String saved = ok(asha, put("/api/v1/portal/onboarding/tasks/" + task + "/answers"),
                "{\"values\":{\"ifsc_code\":\"HDFC0001234\",\"bank_and_branch\":\"HDFC Bank, Koramangala\"}}");
        assertThat((Boolean) JsonPath.read(saved, "$.done")).isFalse();
        // ID and account numbers are never kept as text.
        call(put("/api/v1/portal/onboarding/tasks/" + task + "/answers").session(asha),
                "{\"values\":{\"bank_and_branch\":\"50100123456789\"}}").andExpect(status().isBadRequest());

        // A photo of the cheque completes it.
        String uploaded = ok(asha, multipart("/api/v1/portal/onboarding/tasks/" + task + "/documents")
                .file(new MockMultipartFile("file", "cheque.png", "image/png", PNG)).param("key", "cancelled_cheque"), null);
        assertThat((Boolean) JsonPath.read(uploaded, "$.done")).isTrue();
        String documentId = JsonPath.<List<String>>read(uploaded, "$.answers[?(@.key == 'cancelled_cheque')].documentId").get(0);

        // HR sees the answers on the packet; payroll sees them on their own task, and may open the cheque.
        String packet = ok(admin, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat((List<String>) JsonPath.read(packet, "$.tasks[?(@.newHire == true)].answers[*].value"))
                .contains("HDFC0001234", "cheque.png");
        // ONB-20: payroll details need a person's approval, so the task waits; the admin approves it.
        assertThat((List<String>) JsonPath.read(packet, "$.tasks[?(@.newHire == true)].status"))
                .containsExactly("WAITING_APPROVAL");
        assertThat((Integer) JsonPath.read(packet, "$.summary.done")).isZero();
        ok(admin, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + task + "/approve"), null);
        packet = ok(admin, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat((Integer) JsonPath.read(packet, "$.summary.done")).isEqualTo(1);
        String myTasks = ok(admin, get("/api/v1/onboarding/my-tasks"), null);
        assertThat((List<String>) JsonPath.read(myTasks,
                "$[?(@.task.title == 'Set up payroll')].fromNewHire[*].value")).contains("HDFC0001234");
        mockMvc.perform(get("/api/v1/onboarding/packets/" + packetId + "/documents/" + documentId).with(admin))
                .andExpect(status().isOk());

        // Questions are answered from the handbook, with the article as source; otherwise she's told who to ask.
        ok(admin, post("/api/v1/onboarding/handbook"), """
                {"title":"Your first day","body":"Come to the office at 9:30 am on your first day and ask for the HR desk."}""");
        String answer = ok(asha, post("/api/v1/portal/onboarding/packets/" + packetId + "/ask"),
                "{\"question\":\"What time should I come on my first day?\"}");
        assertThat((Boolean) JsonPath.read(answer, "$.confident")).isTrue();
        assertThat((String) JsonPath.read(answer, "$.sources[0].title")).isEqualTo("Your first day");
        String unknown = ok(asha, post("/api/v1/portal/onboarding/packets/" + packetId + "/ask"),
                "{\"question\":\"How many leaves do I get?\"}");
        assertThat((Boolean) JsonPath.read(unknown, "$.confident")).isFalse();
        assertThat((String) JsonPath.read(unknown, "$.handOff.email")).isEqualTo("admin@" + domain);
    }

    @Test
    void onlyTheNewHireReachesTheirOwnTasks() throws Exception {
        String[] p = packet();
        MockHttpSession someoneElse = signIn("ravi." + tag + "@gmail.com");
        assertThat((List<?>) JsonPath.read(ok(someoneElse, get("/api/v1/portal/onboarding"), null), "$.packets")).isEmpty();
        call(put("/api/v1/portal/onboarding/tasks/" + p[1] + "/answers").session(someoneElse),
                "{\"values\":{\"ifsc_code\":\"HDFC0001234\"}}").andExpect(status().isNotFound());
        call(post("/api/v1/portal/onboarding/packets/" + p[0] + "/ask").session(someoneElse),
                "{\"question\":\"When do I join?\"}").andExpect(status().isNotFound());

        MockHttpSession asha = signIn(newHireEmail);
        // Staff tasks are the team's, not hers to answer.
        call(put("/api/v1/portal/onboarding/tasks/" + p[2] + "/answers").session(asha),
                "{\"values\":{\"ifsc_code\":\"HDFC0001234\"}}").andExpect(status().isNotFound());
        // Staff aren't new hires.
        mockMvc.perform(get("/api/v1/portal/onboarding").with(admin)).andExpect(status().isForbidden());

        // A cancelled joining disappears from her portal.
        ok(admin, post("/api/v1/onboarding/packets/" + p[0] + "/cancel"), null);
        assertThat((List<?>) JsonPath.read(ok(asha, get("/api/v1/portal/onboarding"), null), "$.packets")).isEmpty();
    }

    @Test
    void templatesNeverAskForIdNumbersAsText() throws Exception {
        packet();
        call(post("/api/v1/onboarding/templates").with(admin), """
                {"name":"Bad","tasks":[{"title":"Your ID","category":"PAPERWORK","newHire":true,
                  "asks":[{"label":"PAN number","type":"TEXT"}]}]}""").andExpect(status().isBadRequest());
        String ok = ok(admin, post("/api/v1/onboarding/templates"), """
                {"name":"Good","tasks":[{"title":"Your ID","category":"PAPERWORK","newHire":true,
                  "asks":[{"label":"PAN card","type":"DOCUMENT","documentKind":"PAN"}]}]}""");
        assertThat((Map<String, Object>) JsonPath.read(ok, "$.tasks[0].asks[0]"))
                .containsEntry("key", "pan_card").containsEntry("documentKind", "PAN");
    }
}
