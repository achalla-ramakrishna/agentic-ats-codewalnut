package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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

/** ONB-01…ONB-09: templates, packets from templates, assigning tasks, task owners working them. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class OnboardingFlowTest {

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
        return call(who, request, body).andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
    }

    private String userId(String email) throws Exception {
        List<String> ids = JsonPath.read(ok(HR, get("/api/v1/onboarding/options"), null),
                "$.assignees[?(@.email == '" + email + "')].id");
        assertThat(ids).as(email + " is assignable").hasSize(1);
        return ids.get(0);
    }

    /** A small template made for this test, so the seeded one can be edited by people without breaking tests. */
    private String template(String financeId) throws Exception {
        String body = """
                {"name":"Engineer %s","description":"Test template","tasks":[
                  {"title":"Employment application form","category":"PAPERWORK","dueOffsetDays":-7},
                  {"title":"Payroll information","category":"PAYROLL","defaultAssigneeId":"%s","dueOffsetDays":-5},
                  {"title":"Laptop and accessories","category":"IT_EQUIPMENT","dueOffsetDays":-1}
                ]}""".formatted(tag, financeId);
        return JsonPath.read(ok(HR, post("/api/v1/onboarding/templates"), body), "$.id");
    }

    private String offeredCandidate(String name) throws Exception {
        String job = JsonPath.read(ok(ADMIN, post("/api/v1/jobs"),
                "{\"title\":\"Java Developer " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        return JsonPath.read(ok(ADMIN, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"" + name + "\",\"stage\":\"OFFER_SENT\",\"email\":\"" + tag + "@example.com\"}"), "$.id");
    }

    private String taskId(String packetJson, String title) {
        List<String> ids = JsonPath.read(packetJson, "$.tasks[?(@.title == '" + title + "')].id");
        return ids.get(0);
    }

    @Test
    void packetFromTemplateInheritsTasksAndCreatorAssignsThem() throws Exception {
        String financeId = userId("finance@codewalnut.test");
        String itId = userId("it@codewalnut.test");
        String templateId = template(financeId);
        String name = "Asha Rao " + tag;
        String applicationId = offeredCandidate(name);

        // ONB-04: the offered candidate is listed as ready to onboard.
        List<String> ready = JsonPath.read(ok(HR, get("/api/v1/onboarding/ready"), null), "$[*].applicationId");
        assertThat(ready).contains(applicationId);

        // ONB-05: tasks copied from the template; the default assignee carries over, the creator assigns the laptop.
        String laptopTemplateTask = JsonPath.<List<String>>read(
                ok(HR, get("/api/v1/onboarding/templates/" + templateId), null),
                "$.tasks[?(@.title == 'Laptop and accessories')].id").get(0);
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","applicationId":"%s","joiningDate":"2027-01-11",
                 "assignments":[{"templateTaskId":"%s","assigneeId":"%s"}]}""".formatted(
                templateId, applicationId, laptopTemplateTask, itId));
        String packetId = JsonPath.read(packet, "$.summary.id");
        assertThat((String) JsonPath.read(packet, "$.summary.newHireName")).isEqualTo(name);
        assertThat((String) JsonPath.read(packet, "$.summary.jobTitle")).isEqualTo("Java Developer " + tag);
        assertThat((Integer) JsonPath.read(packet, "$.summary.total")).isEqualTo(3);
        assertThat((Integer) JsonPath.read(packet, "$.summary.unassigned")).isEqualTo(1);
        assertThat((String) JsonPath.read(packet, "$.summary.createdBy.email")).isEqualTo("hr@codewalnut.test");
        String payroll = taskId(packet, "Payroll information");
        String laptop = taskId(packet, "Laptop and accessories");
        String form = taskId(packet, "Employment application form");
        assertThat(JsonPath.<List<String>>read(packet, "$.tasks[?(@.title == 'Payroll information')].assignee.email"))
                .containsExactly("finance@codewalnut.test");
        assertThat(JsonPath.<List<String>>read(packet, "$.tasks[?(@.title == 'Payroll information')].dueDate"))
                .containsExactly("2027-01-06");
        assertThat(JsonPath.<List<String>>read(packet, "$.tasks[?(@.title == 'Laptop and accessories')].assignee.email"))
                .containsExactly("it@codewalnut.test");

        // ONB-04: no longer ready, and a second packet for the same candidate is refused.
        assertThat(JsonPath.<List<String>>read(ok(HR, get("/api/v1/onboarding/ready"), null), "$[*].applicationId"))
                .doesNotContain(applicationId);
        call(HR, post("/api/v1/onboarding/packets"),
                "{\"templateId\":\"" + templateId + "\",\"applicationId\":\"" + applicationId + "\"}")
                .andExpect(status().isConflict());

        // ONB-07: the creator assigns the remaining task; it can't go to an AI interview reviewer (ADR-0033).
        String reviewerId = JsonPath.<List<String>>read(ok(ADMIN, get("/api/v1/users"), null),
                "$[?(@.email == 'reviewer@codewalnut.test')].id").get(0);
        call(HR, put("/api/v1/onboarding/packets/" + packetId + "/tasks/" + form + "/assignee"),
                "{\"assigneeId\":\"" + reviewerId + "\"}").andExpect(status().isBadRequest());
        String assigned = ok(HR, put("/api/v1/onboarding/packets/" + packetId + "/tasks/" + form + "/assignee"),
                "{\"assigneeId\":\"" + financeId + "\"}");
        assertThat((Integer) JsonPath.read(assigned, "$.summary.unassigned")).isZero();

        // ONB-08: each owner sees only their own tasks.
        List<String> financeTasks = JsonPath.read(ok(FINANCE, get("/api/v1/onboarding/my-tasks"), null),
                "$[?(@.packetId == '" + packetId + "')].task.title");
        assertThat(financeTasks).containsExactlyInAnyOrder("Payroll information", "Employment application form");
        List<String> itTasks = JsonPath.read(ok(IT, get("/api/v1/onboarding/my-tasks"), null),
                "$[?(@.packetId == '" + packetId + "')].task.title");
        assertThat(itTasks).containsExactly("Laptop and accessories");

        // ONB-08: the owner marks their task done; someone else's task is refused; owners can't move due dates.
        String done = ok(FINANCE, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + payroll),
                "{\"status\":\"DONE\",\"note\":\"Bank details verified\"}");
        // ONB-20: payroll is a Finance task, so a person approves it; the one who did it can't.
        assertThat((String) JsonPath.read(done, "$.status")).isEqualTo("WAITING_APPROVAL");
        assertThat((String) JsonPath.read(done, "$.completedBy.email")).isEqualTo("finance@codewalnut.test");
        call(FINANCE, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + payroll + "/approve"), null)
                .andExpect(status().isForbidden());
        String approved = ok(ADMIN, post("/api/v1/onboarding/packets/" + packetId + "/tasks/" + payroll + "/approve"), null);
        assertThat((String) JsonPath.read(approved, "$.status")).isEqualTo("DONE");
        assertThat((String) JsonPath.read(approved, "$.work.approval.approvedBy.email")).isEqualTo("admin@codewalnut.test");
        call(IT, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + payroll), "{\"status\":\"TODO\"}")
                .andExpect(status().isForbidden());
        call(IT, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop), "{\"dueDate\":\"2027-02-01\"}")
                .andExpect(status().isForbidden());

        // ONB-40: the owner adds a video and a doc link; bad links are refused; videos are recognised.
        String linked = ok(IT, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop),
                "{\"links\":[{\"label\":\"Setup video\",\"url\":\"https://www.loom.com/share/abc\"},"
                        + "{\"label\":\"\",\"url\":\"https://docs.google.com/document/d/x\"}]}");
        assertThat((List<String>) JsonPath.read(linked, "$.links[*].label")).containsExactly("Setup video", "docs.google.com/document/d/x");
        assertThat((List<Boolean>) JsonPath.read(linked, "$.links[*].video")).containsExactly(true, false);
        assertThat((String) JsonPath.read(linked, "$.links[0].addedBy")).isEqualTo("it@codewalnut.test");
        call(IT, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop), "{\"links\":[{\"url\":\"javascript:alert(1)\"}]}")
                .andExpect(status().isBadRequest());

        // ONB-09: the packet completes when every task is finished, and reopens if one is reopened.
        ok(IT, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop), "{\"status\":\"DONE\"}");
        ok(FINANCE, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + form), "{\"status\":\"NOT_NEEDED\"}");
        String complete = ok(HR, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat((String) JsonPath.read(complete, "$.summary.status")).isEqualTo("COMPLETED");
        ok(FINANCE, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + form), "{\"status\":\"IN_PROGRESS\"}");
        assertThat((String) JsonPath.read(ok(HR, get("/api/v1/onboarding/packets/" + packetId), null), "$.summary.status"))
                .isEqualTo("ACTIVE");
    }

    @Test
    void coordinatorAddsTasksMovesJoiningDateAndCancels() throws Exception {
        String financeId = userId("finance@codewalnut.test");
        String templateId = template(financeId);
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Ravi Kumar %s","clientName":"Example Client","joiningDate":"2027-02-01"}"""
                .formatted(templateId, tag));
        String packetId = JsonPath.read(packet, "$.summary.id");
        assertThat((String) JsonPath.read(packet, "$.summary.clientName")).isEqualTo("Example Client");

        // ONB-06: a client-specific task that wasn't in the template.
        String added = ok(HR, post("/api/v1/onboarding/packets/" + packetId + "/tasks"),
                "{\"title\":\"Client VPN access\",\"category\":\"CLIENT\",\"dueDate\":\"2027-01-30\"}");
        assertThat((Integer) JsonPath.read(added, "$.summary.total")).isEqualTo(4);

        // Joining date moves a week later: open tasks' due dates move with it.
        String moved = ok(HR, put("/api/v1/onboarding/packets/" + packetId),
                "{\"newHireName\":\"Ravi Kumar " + tag + "\",\"joiningDate\":\"2027-02-08\"}");
        assertThat(JsonPath.<List<String>>read(moved, "$.tasks[?(@.title == 'Payroll information')].dueDate"))
                .containsExactly("2027-02-03");
        assertThat(JsonPath.<List<String>>read(moved, "$.tasks[?(@.title == 'Client VPN access')].dueDate"))
                .containsExactly("2027-02-06");

        String cancelled = ok(HR, post("/api/v1/onboarding/packets/" + packetId + "/cancel"), null);
        assertThat((String) JsonPath.read(cancelled, "$.summary.status")).isEqualTo("CANCELLED");
        call(HR, post("/api/v1/onboarding/packets/" + packetId + "/tasks"),
                "{\"title\":\"Too late\",\"category\":\"OTHER\"}").andExpect(status().isConflict());
        // Cancelled packets drop out of the owner's list.
        List<String> financeTasks = JsonPath.read(ok(FINANCE, get("/api/v1/onboarding/my-tasks"), null),
                "$[?(@.packetId == '" + packetId + "')].task.title");
        assertThat(financeTasks).isEmpty();
    }

    @Test
    void templateEditsReplaceTasksButNotStartedPackets() throws Exception {
        String financeId = userId("finance@codewalnut.test");
        String templateId = template(financeId);
        String packetId = JsonPath.read(ok(HR, post("/api/v1/onboarding/packets"),
                "{\"templateId\":\"" + templateId + "\",\"newHireName\":\"Meera " + tag + "\"}"), "$.summary.id");
        String updated = ok(HR, put("/api/v1/onboarding/templates/" + templateId), """
                {"name":"Engineer %s v2","tasks":[{"title":"Health insurance application","category":"INSURANCE"}]}"""
                .formatted(tag));
        assertThat(JsonPath.<List<String>>read(updated, "$.tasks[*].title")).containsExactly("Health insurance application");
        assertThat((Integer) JsonPath.read(ok(HR, get("/api/v1/onboarding/packets/" + packetId), null), "$.summary.total"))
                .isEqualTo(3);

        // Archived templates can't start new packets.
        ok(HR, put("/api/v1/onboarding/templates/" + templateId), """
                {"name":"Engineer %s v2","active":false,"tasks":[{"title":"Health insurance application","category":"INSURANCE"}]}"""
                .formatted(tag));
        call(HR, post("/api/v1/onboarding/packets"),
                "{\"templateId\":\"" + templateId + "\",\"newHireName\":\"Late " + tag + "\"}").andExpect(status().isConflict());
        call(HR, post("/api/v1/onboarding/templates"), "{\"name\":\"Empty\",\"tasks\":[]}").andExpect(status().isBadRequest());
    }

    @Test
    void seededTemplateCoversPayrollInsuranceLaptopAndAccess() throws Exception {
        List<Map<String, Object>> templates = JsonPath.read(ok(HR, get("/api/v1/onboarding/templates"), null),
                "$[?(@.name == 'CodeWalnut engineer (India)')]");
        assertThat(templates).hasSize(1);
        String body = ok(HR, get("/api/v1/onboarding/templates/" + templates.get(0).get("id")), null);
        assertThat(JsonPath.<List<String>>read(body, "$.tasks[*].category"))
                .contains("PAYROLL", "INSURANCE", "IT_EQUIPMENT", "ACCESS", "TRAINING");
    }

    @Test
    void onlyOnboardingRolesReachOnboarding() throws Exception {
        // ADR-0033: a recruiter works their own onboarding tasks but doesn't run packets or templates.
        call(RECRUITER, get("/api/v1/onboarding/packets"), null).andExpect(status().isForbidden());
        call(RECRUITER, get("/api/v1/onboarding/templates"), null).andExpect(status().isForbidden());
        call(RECRUITER, get("/api/v1/onboarding/my-tasks"), null).andExpect(status().isOk());
        // Deny: AI interview reviewers stay limited to their reviews.
        call(user("reviewer@codewalnut.test"), get("/api/v1/onboarding/my-tasks"), null).andExpect(status().isForbidden());
        // Deny: task owners work their tasks but don't run packets or templates.
        call(FINANCE, get("/api/v1/onboarding/packets"), null).andExpect(status().isForbidden());
        call(FINANCE, get("/api/v1/onboarding/ready"), null).andExpect(status().isForbidden());
        call(FINANCE, post("/api/v1/onboarding/templates"),
                "{\"name\":\"Mine\",\"tasks\":[{\"title\":\"x\",\"category\":\"OTHER\"}]}").andExpect(status().isForbidden());
        // Allow: admins have everything; coordinators and task owners see their navigation.
        call(ADMIN, get("/api/v1/onboarding/packets"), null).andExpect(status().isOk());
        List<String> hrNav = JsonPath.read(ok(HR, get("/api/v1/me"), null), "$.navigation[*].key");
        assertThat(hrNav).containsExactly("onboarding-dashboard", "onboarding", "my-onboarding-tasks", "onboarding-templates", "onboarding-handbook");
        List<String> financeNav = JsonPath.read(ok(FINANCE, get("/api/v1/me"), null), "$.navigation[*].key");
        assertThat(financeNav).containsExactly("my-onboarding-tasks");
    }
}
