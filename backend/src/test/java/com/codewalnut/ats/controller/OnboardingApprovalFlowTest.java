package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * ONB-18..ONB-24: task types, files on tasks, AI-checked and human approvals, the Day-1 sign-off, stacked templates,
 * tasks drafted from a sentence and suggestions from earlier packets. Runs on the built-in (no AI) assistant.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OnboardingApprovalFlowTest {

    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor HR = user("hr@codewalnut.test");
    private static final RequestPostProcessor FINANCE = user("finance@codewalnut.test");
    private static final RequestPostProcessor IT = user("it@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);

    private ResultActions call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request.with(who).with(csrf()));
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(who, request, body).andExpect(status().is2xxSuccessful()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private String userId(String email) throws Exception {
        List<String> ids = JsonPath.read(ok(HR, get("/api/v1/onboarding/options"), null),
                "$.assignees[?(@.email == '" + email + "')].id");
        return ids.get(0);
    }

    private String upload(RequestPostProcessor who, String name, String text) throws Exception {
        String body = mockMvc.perform(multipart("/api/v1/onboarding/files")
                        .file(new MockMultipartFile("file", name, "text/plain", text.getBytes(StandardCharsets.UTF_8)))
                        .with(who).with(csrf()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String type(String name, String kind, String level, String approverId) throws Exception {
        String body = "{\"name\":\"" + name + "\",\"kind\":\"" + kind + "\",\"approvalLevel\":\"" + level + "\""
                + (approverId == null ? "" : ",\"approverId\":\"" + approverId + "\"") + "}";
        return JsonPath.read(ok(ADMIN, post("/api/v1/onboarding/types"), body), "$.id");
    }

    private static String taskId(String packetJson, String title) {
        return JsonPath.<List<String>>read(packetJson, "$.tasks[?(@.title == '" + title + "')].id").get(0);
    }

    @Test
    void aiCheckedTaskIsApprovedOnItsChecksAndCanBeUndoneForADay() throws Exception {
        String itId = userId("it@codewalnut.test");
        // ONB-18: only admins define task types.
        call(HR, post("/api/v1/onboarding/types"), "{\"name\":\"Nope " + tag + "\",\"kind\":\"OTHER\"}")
                .andExpect(status().isForbidden());
        String infra = type("Infra " + tag, "IT_EQUIPMENT", "AI_CHECKED", null);

        // ONB-19: a form attached to the template task travels to the packet.
        String form = upload(HR, "laptop-policy.txt", "Return the laptop when you leave.");
        String template = JsonPath.read(ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Infra %s","tasks":[{"title":"Laptop","typeId":"%s","defaultAssigneeId":"%s",
                  "doneMeans":"- Laptop serial number recorded\\n- Charger handed over","fileIds":["%s"]}]}"""
                .formatted(tag, infra, itId, form)), "$.id");
        String templateJson = ok(HR, get("/api/v1/onboarding/templates/" + template), null);
        assertThat((String) JsonPath.read(templateJson, "$.tasks[0].categoryLabel")).isEqualTo("Infra " + tag);
        assertThat((List<String>) JsonPath.read(templateJson, "$.tasks[0].files[*].name")).containsExactly("laptop-policy.txt");
        ok(HR, get("/api/v1/onboarding/templates/" + template + "/files/" + form), null);

        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Ravi %s","joiningDate":"2027-03-01","name":"Ravi's laptop %s"}"""
                .formatted(template, tag, tag));
        String packetId = JsonPath.read(packet, "$.summary.id");
        assertThat((String) JsonPath.read(packet, "$.summary.name")).isEqualTo("Ravi's laptop " + tag);
        String laptop = taskId(packet, "Laptop");
        assertThat((List<String>) JsonPath.read(packet, "$.tasks[0].work.files[*].kind")).containsExactly("REFERENCE");
        // The owner can open the form; someone with no part in the task can't.
        ok(IT, get("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop + "/files/" + form), null);
        call(FINANCE, get("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop + "/files/" + form), null)
                .andExpect(status().isForbidden());

        // Proof of the work, then done: every check passes, so the AI approves it.
        String proof = upload(IT, "charger-receipt.txt", "signed");
        call(FINANCE, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop + "/files"),
                "{\"fileIds\":[\"" + proof + "\"]}").andExpect(status().isForbidden());
        ok(IT, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop + "/files"),
                "{\"fileIds\":[\"" + proof + "\"]}");
        String done = ok(IT, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop),
                "{\"status\":\"DONE\",\"note\":\"Laptop serial number recorded: CW-123. Charger handed over.\"}");
        assertThat((String) JsonPath.read(done, "$.status")).isEqualTo("DONE");
        assertThat((Boolean) JsonPath.read(done, "$.work.approval.approvedByAi")).isTrue();
        assertThat((List<Boolean>) JsonPath.read(done, "$.work.approval.checks[*].passed")).containsExactly(true, true);
        assertThat((Boolean) JsonPath.read(done, "$.work.approval.canUndo")).isFalse();

        // ONB-21: the admin sees it in the last day's AI approvals and undoes it; it then waits for a person.
        List<String> byAi = JsonPath.read(ok(ADMIN, get("/api/v1/onboarding/approvals"), null), "$.approvedByAi[*].task.id");
        assertThat(byAi).contains(laptop);
        call(IT, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop + "/undo-approval"), null)
                .andExpect(status().isForbidden());
        String undone = ok(ADMIN, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop + "/undo-approval"), null);
        assertThat((String) JsonPath.read(undone, "$.status")).isEqualTo("WAITING_APPROVAL");
        String approved = ok(ADMIN, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop + "/approve"), null);
        assertThat((String) JsonPath.read(approved, "$.status")).isEqualTo("DONE");
        assertThat((Boolean) JsonPath.read(approved, "$.work.approval.approvedByAi")).isFalse();
    }

    @Test
    void namedApproverSendsBackApprovesAndTheSuperAdminSignsOffDayOne() throws Exception {
        String itId = userId("it@codewalnut.test");
        String financeId = userId("finance@codewalnut.test");
        String client = type("Client " + tag, "CLIENT", "HUMAN", financeId);
        String template = JsonPath.read(ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Client %s","tasks":[
                  {"title":"Client VPN","typeId":"%s","defaultAssigneeId":"%s","doneMeans":"VPN access works"},
                  {"title":"Client badge","typeId":"%s","defaultAssigneeId":"%s","doneMeans":"Badge photo approved"}]}"""
                .formatted(tag, client, itId, client, itId)), "$.id");
        String packet = ok(HR, post("/api/v1/onboarding/packets"),
                "{\"templateId\":\"" + template + "\",\"newHireName\":\"Meera " + tag + "\",\"clientName\":\"Acme " + tag + "\"}");
        String packetId = JsonPath.read(packet, "$.summary.id");
        assertThat((String) JsonPath.read(packet, "$.summary.name")).isEqualTo("Meera " + tag + " · Acme " + tag);
        String vpn = taskId(packet, "Client VPN");
        String badge = taskId(packet, "Client badge");

        // ONB-20: a person approves client tasks, even when every check passes.
        String waiting = ok(IT, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + vpn),
                "{\"status\":\"DONE\",\"note\":\"VPN access works, tested from home\"}");
        assertThat((String) JsonPath.read(waiting, "$.status")).isEqualTo("WAITING_APPROVAL");
        assertThat((String) JsonPath.read(waiting, "$.work.approval.approver.email")).isEqualTo("finance@codewalnut.test");
        assertThat((List<String>) JsonPath.read(ok(FINANCE, get("/api/v1/onboarding/approvals"), null), "$.waiting[*].task.id"))
                .contains(vpn);
        assertThat((List<String>) JsonPath.read(ok(RECRUITER, get("/api/v1/onboarding/approvals"), null), "$.waiting[*].task.id"))
                .doesNotContain(vpn);

        // Sent back with a reason the owner sees, redone, and waiting again.
        String back = ok(FINANCE, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + vpn + "/send-back"),
                "{\"reason\":\"Use the client's VPN, not ours\"}");
        assertThat((String) JsonPath.read(back, "$.status")).isEqualTo("IN_PROGRESS");
        assertThat((List<String>) JsonPath.read(ok(IT, get("/api/v1/onboarding/my-tasks"), null),
                "$[?(@.task.id == '" + vpn + "')].task.work.approval.sentBackReason"))
                .containsExactly("Use the client's VPN, not ours");
        ok(IT, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + vpn),
                "{\"status\":\"DONE\",\"note\":\"Client VPN access works now\"}");
        ok(IT, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + badge), "{\"status\":\"DONE\"}");

        // "Approve all that passed" approves only the task whose checks all passed.
        String inbox = ok(FINANCE, post("/api/v1/onboarding/approvals/approve-many"),
                "{\"taskIds\":[\"" + vpn + "\",\"" + badge + "\"]}");
        assertThat((List<String>) JsonPath.read(inbox, "$.waiting[*].task.id")).contains(badge).doesNotContain(vpn);

        // The person who did the task never approves it.
        call(IT, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + badge + "/approve"), null)
                .andExpect(status().isForbidden());
        ok(FINANCE, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + badge + "/approve"), null);

        // ONB-22: one sign-off for Day 1, by a super admin only, once.
        String complete = ok(ADMIN, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat((Boolean) JsonPath.read(complete, "$.readiness.ready")).isTrue();
        assertThat((Boolean) JsonPath.read(complete, "$.readiness.canSignOff")).isTrue();
        assertThat((Integer) JsonPath.read(complete, "$.readiness.approvedByPeople")).isEqualTo(2);
        call(HR, post("/api/v1/onboarding/packets/" + packetId + "/sign-off"), null).andExpect(status().isForbidden());
        String signed = ok(ADMIN, post("/api/v1/onboarding/packets/" + packetId + "/sign-off"), null);
        assertThat((String) JsonPath.read(signed, "$.readiness.signedOffBy.email")).isEqualTo("admin@codewalnut.test");
        call(ADMIN, post("/api/v1/onboarding/packets/" + packetId + "/sign-off"), null).andExpect(status().isConflict());
    }

    @Test
    void stackedTemplatesDraftedTasksAndSuggestionsFromEarlierPackets() throws Exception {
        String base = JsonPath.read(ok(HR, post("/api/v1/onboarding/templates"),
                "{\"name\":\"Base " + tag + "\",\"tasks\":[{\"title\":\"Laptop " + tag + "\",\"category\":\"IT_EQUIPMENT\"}]}"),
                "$.id");
        String addOn = JsonPath.read(ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Sabre %s","tasks":[{"title":"Laptop %s","category":"IT_EQUIPMENT"},
                  {"title":"Sabre VPN %s","category":"ACCESS"}]}""".formatted(tag, tag, tag)), "$.id");

        // ONB-23: the add-on's tasks follow the main template's, without the duplicate.
        String first = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","addOnTemplateIds":["%s"],"newHireName":"Kiran %s","clientName":"Sabre %s"}"""
                .formatted(base, addOn, tag, tag));
        assertThat((List<String>) JsonPath.read(first, "$.tasks[*].title")).containsExactly("Laptop " + tag, "Sabre VPN " + tag);
        assertThat((String) JsonPath.read(first, "$.summary.templateName")).isEqualTo("Base " + tag + " + Sabre " + tag);

        // ONB-24: a later packet for the same client is reminded of what the earlier one needed.
        String second = ok(HR, post("/api/v1/onboarding/packets"),
                "{\"templateId\":\"" + base + "\",\"newHireName\":\"Divya " + tag + "\",\"clientName\":\"sabre " + tag + "\"}");
        String secondId = JsonPath.read(second, "$.summary.id");
        String suggestions = ok(HR, get("/api/v1/onboarding/packets/" + secondId + "/suggestions"), null);
        assertThat((List<String>) JsonPath.read(suggestions, "$[*].title")).containsExactly("Sabre VPN " + tag);

        // ONB-23: tasks drafted from a sentence; nothing is saved until added.
        String drafted = ok(HR, post("/api/v1/onboarding/packets/" + secondId + "/tasks/draft"),
                "{\"text\":\"Add Sabre VPN and the Sabre security course\"}");
        assertThat((List<String>) JsonPath.read(drafted, "$.tasks[*].title")).hasSize(2);
        assertThat((Boolean) JsonPath.read(drafted, "$.ai")).isFalse();
        call(IT, post("/api/v1/onboarding/packets/" + secondId + "/tasks/draft"), "{\"text\":\"Add VPN\"}")
                .andExpect(status().isForbidden());
        assertThat((Integer) JsonPath.read(ok(HR, get("/api/v1/onboarding/packets/" + secondId), null), "$.summary.total"))
                .isEqualTo(1);
    }

    @Test
    void packetStartsWithContactDetailsExtraTasksApproversAndDocuments() throws Exception {
        String itId = userId("it@codewalnut.test");
        String financeId = userId("finance@codewalnut.test");
        String template = JsonPath.read(ok(HR, post("/api/v1/onboarding/templates"),
                "{\"name\":\"Start %s\",\"tasks\":[{\"title\":\"Laptop\",\"category\":\"IT_EQUIPMENT\"}]}".formatted(tag)),
                "$.id");
        String laptopTask = JsonPath.read(ok(HR, get("/api/v1/onboarding/templates/" + template), null), "$.tasks[0].id");
        String policy = upload(HR, "laptop-policy.txt", "Policy");
        String ndaForm = upload(HR, "sabre-nda.txt", "NDA");

        // ONB-25: a mobile number that isn't one is refused.
        call(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Bad %s","newHirePhone":"call me"}""".formatted(template, tag))
                .andExpect(status().isBadRequest());

        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Priya %s","newHireEmail":"priya.%s@example.com",
                 "newHirePhone":"+91 98765 43210","clientName":"Sabre","joiningDate":"2027-02-01",
                 "assignments":[{"templateTaskId":"%s","assigneeId":"%s","approverId":"%s","fileIds":["%s"]}],
                 "extraTasks":[{"title":"Sabre NDA","typeId":null,"category":"CLIENT","assigneeId":"%s",
                   "approverId":"%s","dueDate":"2027-01-25","doneMeans":"Signed NDA attached","fileIds":["%s"]}]}"""
                .formatted(template, tag, tag, laptopTask, itId, financeId, policy, itId, financeId, ndaForm));
        assertThat((String) JsonPath.read(packet, "$.newHirePhone")).isEqualTo("+91 98765 43210");
        assertThat((List<String>) JsonPath.read(packet, "$.tasks[*].title")).containsExactly("Laptop", "Sabre NDA");
        assertThat((String) JsonPath.read(packet, "$.tasks[0].work.approval.approver.email")).isEqualTo("finance@codewalnut.test");
        assertThat((List<String>) JsonPath.read(packet, "$.tasks[0].work.files[*].name")).containsExactly("laptop-policy.txt");
        assertThat((String) JsonPath.read(packet, "$.tasks[1].work.approval.approver.email")).isEqualTo("finance@codewalnut.test");
        assertThat((String) JsonPath.read(packet, "$.tasks[1].assignee.email")).isEqualTo("it@codewalnut.test");
        assertThat((String) JsonPath.read(packet, "$.tasks[1].dueDate")).isEqualTo("2027-01-25");
        assertThat((List<String>) JsonPath.read(packet, "$.tasks[1].work.files[*].name")).containsExactly("sabre-nda.txt");
    }
}
