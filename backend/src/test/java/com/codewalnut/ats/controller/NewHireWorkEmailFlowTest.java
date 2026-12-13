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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * ONB-37: the new hire starts with their personal email; once the company email is created and added to the packet,
 * they sign in with it, and the personal email no longer opens the portal. Fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class NewHireWorkEmailFlowTest {

    private static final RequestPostProcessor HR = user("hr@codewalnut.test");
    private static final RequestPostProcessor IT = user("it@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");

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

    private MockHttpSession signIn(String email) throws Exception {
        return (MockHttpSession) mockMvc.perform(post("/api/v1/auth/dev-login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn().getRequest().getSession(false);
    }

    private String portal(MockHttpSession session) throws Exception {
        return mockMvc.perform(get("/api/v1/portal/onboarding").session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String userId(String email) throws Exception {
        return JsonPath.<List<String>>read(ok(HR, get("/api/v1/onboarding/options"), null),
                "$.assignees[?(@.email == '" + email + "')].id").get(0);
    }

    @Test
    void theNewHireSignsInWithTheCompanyEmailOnceItIsAddedToThePacket() throws Exception {
        String saved = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Work email %s","tasks":[
                  {"title":"Create the company email ID","category":"ACCESS","step":"Laptop, ID and access",
                   "defaultAssigneeId":"%s","workEmail":true},
                  {"title":"Read the handbook","category":"TRAINING","newHire":true}]}"""
                .formatted(tag, userId("it@codewalnut.test")));
        assertThat((List<Boolean>) JsonPath.read(saved, "$.tasks[*].workEmail")).containsExactly(true, false);
        String personal = "meena." + tag + "@gmail.com";
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Meena Test","newHireEmail":"%s","joiningDate":"%s"}"""
                .formatted(JsonPath.read(saved, "$.id"), personal, LocalDate.now().plusDays(14)));
        String packetId = JsonPath.read(packet, "$.summary.id");
        String base = "/api/v1/onboarding/packets/" + packetId + "/work-email";

        // Before: the personal email opens the portal.
        MockHttpSession before = signIn(personal);
        assertThat((List<?>) JsonPath.read(portal(before), "$.packets")).hasSize(1);

        // Only the task's owner or a coordinator; only a new address on the company's domain.
        call(post(base).with(RECRUITER), "{\"email\":\"meena." + tag + "@codewalnut.test\"}")
                .andExpect(status().isForbidden());
        call(post(base).with(IT), "{\"email\":\"meena." + tag + "@yahoo.com\"}").andExpect(status().isBadRequest());
        call(post(base).with(IT), "{\"email\":\"recruiter@codewalnut.test\"}").andExpect(status().isConflict());

        // The owner adds it: the task is done and the new hire is told at their personal email.
        String work = "meena." + tag + "@codewalnut.test";
        int sentBefore = ((FakeMailClient) mailClient).sent().size();
        String result = ok(IT, post(base), "{\"email\":\"" + work.toUpperCase() + "\"}");
        assertThat((String) JsonPath.read(result, "$.workEmail")).isEqualTo(work);
        assertThat((String) JsonPath.read(result, "$.notice")).contains("sent email");
        List<MailClient.Email> sent = ((FakeMailClient) mailClient).sent();
        MailClient.Email told = sent.get(sent.size() - 1);
        assertThat(sent).hasSizeGreaterThan(sentBefore);
        assertThat(told.to()).isEqualTo(personal);
        assertThat(told.body()).contains(work).contains("no longer opens the portal");

        String view = ok(HR, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat((String) JsonPath.read(view, "$.workEmail.email")).isEqualTo(work);
        assertThat(JsonPath.<List<String>>read(view, "$.tasks[?(@.workEmail == true)].status").get(0))
                .isNotEqualTo("TODO");

        // After: the company email opens the portal; the personal one points to it and opens nothing.
        MockHttpSession after = signIn(work);
        assertThat((List<String>) JsonPath.read(portal(after), "$.packets[*].firstName")).containsExactly("Meena");
        String old = portal(signIn(personal));
        assertThat((List<?>) JsonPath.read(old, "$.packets")).isEmpty();
        assertThat((List<String>) JsonPath.read(old, "$.movedTo")).containsExactly(work);
        // The session signed in before the change can't reach the packet's steps any more.
        assertThat((List<?>) JsonPath.read(portal(before), "$.packets")).isEmpty();

        // Another new hire can't take the same company email.
        String other = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Ravi Test","newHireEmail":"ravi.%s@gmail.com"}"""
                .formatted(JsonPath.read(saved, "$.id"), tag));
        call(post("/api/v1/onboarding/packets/" + JsonPath.read(other, "$.summary.id") + "/work-email").with(HR),
                "{\"email\":\"" + work + "\"}").andExpect(status().isConflict());
    }

    @Test
    void theSwitchWaitsUntilTheEmailTasksChecklistIsTicked() throws Exception {
        String saved = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Work email list %s","tasks":[
                  {"title":"Create the company email ID","category":"ACCESS","defaultAssigneeId":"%s","workEmail":true,
                   "subtasks":["Create the Google Workspace account","Add them to the team groups"]},
                  {"title":"Read the handbook","category":"TRAINING","newHire":true}]}"""
                .formatted(tag, userId("it@codewalnut.test")));
        String personal = "arun." + tag + "@gmail.com";
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Arun Test","newHireEmail":"%s"}"""
                .formatted(JsonPath.read(saved, "$.id"), personal));
        String packetId = JsonPath.read(packet, "$.summary.id");
        String taskId = JsonPath.<List<String>>read(packet, "$.tasks[?(@.workEmail == true)].id").get(0);
        List<String> items = JsonPath.read(packet, "$.tasks[?(@.workEmail == true)].subtasks[*].id");
        String taskBase = "/api/v1/onboarding/packets/" + packetId + "/tasks/" + taskId;

        // Not done without the address.
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(taskBase).with(IT),
                "{\"status\":\"DONE\"}").andExpect(status().isBadRequest());

        // The address is saved but waits: the personal email still opens the portal.
        String work = "arun." + tag + "@codewalnut.test";
        String result = ok(IT, post("/api/v1/onboarding/packets/" + packetId + "/work-email"),
                "{\"email\":\"" + work + "\"}");
        assertThat((String) JsonPath.read(result, "$.notice")).contains("when the checklist is ticked");
        String view = ok(HR, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat((Boolean) JsonPath.read(view, "$.workEmail.active")).isFalse();
        assertThat(JsonPath.<List<String>>read(view, "$.tasks[?(@.workEmail == true)].status")).containsExactly("IN_PROGRESS");
        assertThat((List<?>) JsonPath.read(portal(signIn(personal)), "$.packets")).hasSize(1);
        // The company email doesn't sign in yet.
        mockMvc.perform(post("/api/v1/auth/dev-login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + work + "\"}")).andExpect(status().isUnauthorized());

        // Still not done with the checklist half ticked.
        ok(IT, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(taskBase + "/subtasks/" + items.get(0)),
                "{\"done\":true}");
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(taskBase).with(IT),
                "{\"status\":\"DONE\"}").andExpect(status().isBadRequest());
        assertThat((List<?>) JsonPath.read(portal(signIn(personal)), "$.packets")).hasSize(1);

        // The last tick finishes the task and switches the new hire.
        String last = ok(IT, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                taskBase + "/subtasks/" + items.get(1)), "{\"done\":true}");
        assertThat((String) JsonPath.read(last, "$.status")).isNotIn("TODO", "IN_PROGRESS");
        assertThat((Boolean) JsonPath.read(ok(HR, get("/api/v1/onboarding/packets/" + packetId), null),
                "$.workEmail.active")).isTrue();
        assertThat((List<?>) JsonPath.read(portal(signIn(work)), "$.packets")).hasSize(1);
        assertThat((List<String>) JsonPath.read(portal(signIn(personal)), "$.movedTo")).containsExactly(work);
    }
}
