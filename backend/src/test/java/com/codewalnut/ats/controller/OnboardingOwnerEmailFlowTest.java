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

/** ✉️ Email owner (ONB-38): a coordinator emails a task's owner, or every owner, from their Gmail. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class OnboardingOwnerEmailFlowTest {

    private static final RequestPostProcessor HR = user("hr@codewalnut.test");
    private static final RequestPostProcessor IT = user("it@codewalnut.test");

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

    private String userId(String email) throws Exception {
        return JsonPath.<List<String>>read(ok(HR, get("/api/v1/onboarding/options"), null),
                "$.assignees[?(@.email == '" + email + "')].id").get(0);
    }

    @Test
    void emailsATasksOwnerAndEveryOwnerOnce() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        String it = userId("it@codewalnut.test");
        String saved = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Owner email %s","tasks":[
                  {"title":"Order the laptop","category":"IT_EQUIPMENT","defaultAssigneeId":"%s","dueOffsetDays":-5,
                   "description":"MacBook Pro, 16 GB"},
                  {"title":"Create accounts","category":"ACCESS","defaultAssigneeId":"%s"},
                  {"title":"Nobody yet","category":"OTHER"},
                  {"title":"Share your PAN","category":"PAPERWORK","newHire":true}]}"""
                .formatted(tag, it, it));
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Asha Test","newHireEmail":"asha.%s@gmail.com","jobTitle":"Java Developer",
                 "joiningDate":"%s"}""".formatted(JsonPath.read(saved, "$.id"), tag, LocalDate.now().plusDays(20)));
        String packetId = JsonPath.read(packet, "$.summary.id");
        List<String> ids = JsonPath.read(packet, "$.tasks[*].id");
        String base = "/api/v1/onboarding/packets/" + packetId;

        // Only coordinators send it.
        call(post(base + "/tasks/" + ids.get(0) + "/email-owner").with(IT), null).andExpect(status().isForbidden());

        // One task: its owner gets what to do and the link.
        int before = mail.sent().size();
        String one = ok(HR, post(base + "/tasks/" + ids.get(0) + "/email-owner"), null);
        assertThat((List<String>) JsonPath.read(one, "$.sent")).hasSize(1);
        MailClient.Email sent = mail.sent().get(mail.sent().size() - 1);
        assertThat(mail.sent()).hasSize(before + 1);
        assertThat(sent.to()).isEqualTo("it@codewalnut.test");
        assertThat(sent.subject()).isEqualTo("Onboarding task for Asha Test: Order the laptop");
        assertThat(sent.body()).contains("Asha Test (Java Developer)", "Order the laptop (due ", "MacBook Pro, 16 GB",
                "onboarding/my-tasks?task=" + ids.get(0) + " to do it", "Sign in with Google as it@codewalnut.test."); // ONB-46

        // A task with no owner, or the new hire's own step, can't be emailed.
        call(post(base + "/tasks/" + ids.get(2) + "/email-owner").with(HR), null).andExpect(status().isBadRequest());
        call(post(base + "/tasks/" + ids.get(3) + "/email-owner").with(HR), null).andExpect(status().isBadRequest());

        // Everyone: one email per owner with all their open tasks.
        before = mail.sent().size();
        String all = ok(HR, post(base + "/email-owners"), null);
        assertThat((List<String>) JsonPath.read(all, "$.sent")).hasSize(1);
        assertThat(mail.sent()).hasSize(before + 1);
        sent = mail.sent().get(mail.sent().size() - 1);
        assertThat(sent.subject()).isEqualTo("2 onboarding tasks for Asha Test");
        assertThat(sent.body()).contains("Order the laptop", "Create accounts", "onboarding/my-tasks to do them")
                .doesNotContain("Share your PAN", "Nobody yet", "?task=");

        // Gmail not connected: nothing goes and the coordinator is told to connect Google.
        mail.setConnected(false);
        try {
            before = mail.sent().size();
            String off = ok(HR, post(base + "/email-owners"), null);
            assertThat((Boolean) JsonPath.read(off, "$.connectGoogle")).isTrue();
            assertThat(mail.sent()).hasSize(before);
        } finally {
            mail.setConnected(true);
        }
    }
}
