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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * ONB-26..28: steps, sub-tasks and a readiness plan drafted from the client, project and tech stack. Runs on the
 * built-in assistant (no AI). Fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class OnboardingReadinessFlowTest {

    private static final RequestPostProcessor HR = user("hr@codewalnut.test");
    private static final RequestPostProcessor IT = user("it@codewalnut.test");
    private static final RequestPostProcessor FINANCE = user("finance@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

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

    private String ok(MockHttpSession session, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(request.session(session), body).andExpect(status().is2xxSuccessful()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private String userId(String email) throws Exception {
        return JsonPath.<List<String>>read(ok(HR, get("/api/v1/onboarding/options"), null),
                "$.assignees[?(@.email == '" + email + "')].id").get(0);
    }

    @Test
    void starterTemplateIsAReadinessPlanInSteps() throws Exception {
        String list = ok(HR, get("/api/v1/onboarding/templates"), null);
        String id = JsonPath.<List<String>>read(list, "$[?(@.name == 'CodeWalnut engineer (India)')].id").get(0);
        String template = ok(HR, get("/api/v1/onboarding/templates/" + id), null);
        List<String> steps = JsonPath.read(template, "$.tasks[*].step");
        assertThat(steps.stream().distinct().toList()).containsExactly("Paperwork", "Your mentor",
                "Laptop, ID and access", "Induction program", "Day 1");
        // ONB-36: the learning lives inside the Induction program as sessions, each with what it covers.
        assertThat(JsonPath.<List<String>>read(template, "$.tasks[?(@.step == 'Induction program')].sessions[*].title"))
                .containsExactly("Agentic engineering", "Great pull requests", "Tech stack training",
                        "Client induction", "Domain training", "Project architecture");
        assertThat(JsonPath.<List<String>>read(template,
                "$.tasks[?(@.step == 'Induction program')].sessions[0].description").get(0)).contains("Claude Code");
        // A task for the company email ID, owned by whoever HR names in the template.
        assertThat(JsonPath.<List<String>>read(template, "$.tasks[?(@.title == 'Create the company email ID')].step"))
                .containsExactly("Laptop, ID and access");
    }

    @Test
    void planIsDraftedFromTheClientProjectAndStack() throws Exception {
        String plan = ok(HR, post("/api/v1/onboarding/plan"), """
                {"clientName":"Sabre","project":"Fares engine","role":"Java Developer",
                 "techStack":"front end react, back end spring boot, mongo db",
                 "clientSite":"Report to reception, 4th floor, at 9:30."}""");
        assertThat((Boolean) JsonPath.read(plan, "$.ai")).isFalse();
        List<String> titles = JsonPath.read(plan, "$.tasks[*].title");
        assertThat(titles).containsExactly("Assign a CodeWalnut mentor", "Meet your mentor", "Agentic engineering",
                "Great pull requests", "Front end: React", "Back end: Spring Boot", "Database: MongoDB",
                "Client induction", "Domain training", "Project architecture", "Set up and run Fares engine",
                "Day 1 at Sabre: where to go");
        List<String> steps = JsonPath.read(plan, "$.tasks[*].step");
        assertThat(steps.stream().distinct().toList()).containsExactly("Your mentor", "Induction program", "Day 1");
        // ONB-36: learning comes back as Induction sessions; stack sessions replace the generic one.
        assertThat(JsonPath.<List<String>>read(plan, "$.tasks[?(@.session == true)].title")).containsExactly(
                "Agentic engineering", "Great pull requests", "Front end: React", "Back end: Spring Boot",
                "Database: MongoDB", "Client induction", "Domain training", "Project architecture");
        assertThat(JsonPath.<List<String>>read(plan, "$.tasks[?(@.title == 'Front end: React')].replaces"))
                .containsExactly("Tech stack training");
        assertThat(JsonPath.<List<String>>read(plan, "$.tasks[?(@.title == 'Domain training')].description").get(0))
                .contains("Fares engine");
        List<List<String>> react = JsonPath.read(plan, "$.tasks[?(@.title == 'Front end: React')].subtasks");
        assertThat(react.get(0)).contains("React components, props and hooks");
        List<String> site = JsonPath.read(plan, "$.tasks[?(@.title == 'Day 1 at Sabre: where to go')].description");
        assertThat(site.get(0)).contains("4th floor");
        List<List<String>> day1 = JsonPath.read(plan, "$.tasks[?(@.title == 'Day 1 at Sabre: where to go')].subtasks");
        assertThat(day1.get(0)).contains("Collect the Sabre laptop", "Collect your Sabre ID card");

        // Only the areas asked for.
        String some = ok(HR, post("/api/v1/onboarding/plan"),
                "{\"clientName\":\"Maersk\",\"techStack\":\"Angular, Kafka\",\"focus\":[\"STACK\",\"DOMAIN\"]}");
        assertThat(JsonPath.<List<String>>read(some, "$.tasks[*].title")).containsExactly("Front end: Angular",
                "Messaging: Kafka", "Domain training");

        // Only people who run onboarding.
        call(post("/api/v1/onboarding/plan").with(RECRUITER), "{\"clientName\":\"Sabre\"}")
                .andExpect(status().isForbidden());
    }

    @Test
    void subtasksAreTickedByTheOwnerAndFinishTheNewHiresStep() throws Exception {
        String itId = userId("it@codewalnut.test");
        String newHireEmail = "ravi." + tag + "@gmail.com";
        String saved = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Readiness %s","tasks":[
                  {"title":"Laptop","category":"IT_EQUIPMENT","step":"Laptop, ID and access","dueOffsetDays":-1,
                   "defaultAssigneeId":"%s","subtasks":["Image the laptop","Record the asset tag"]},
                  {"title":"Agentic engineering","category":"TRAINING","step":"Agentic engineering","newHire":true,
                   "dueOffsetDays":-5,"subtasks":["Install Claude Code","Plan a change in plan mode"]},
                  {"title":"Read the handbook","category":"TRAINING","step":"Agentic engineering","newHire":true},
                  {"title":"Ramp up on the tech stack","category":"TRAINING","step":"Tech stack","newHire":true}]}"""
                .formatted(tag, itId));
        String template = JsonPath.read(saved, "$.id");
        String generic = JsonPath.<List<String>>read(saved, "$.tasks[?(@.title == 'Ramp up on the tech stack')].id").get(0);
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Ravi Test","newHireEmail":"%s","clientName":"Sabre",
                 "joiningDate":"%s","extraTasks":[{"title":"Sabre VPN","category":"ACCESS","step":"Laptop, ID and access",
                 "assigneeId":"%s","subtasks":["Request the VPN token"]}],
                 "assignments":[{"templateTaskId":"%s","leaveOut":true}]}"""
                .formatted(template, newHireEmail, today.plusDays(10), itId, generic));
        String packetId = JsonPath.read(packet, "$.summary.id");
        // The extra task joins its step; the left-out task's step is gone.
        assertThat(JsonPath.<List<String>>read(packet, "$.tasks[*].title")).containsExactly("Laptop", "Sabre VPN",
                "Agentic engineering", "Read the handbook");
        String laptop = JsonPath.<List<String>>read(packet, "$.tasks[?(@.title == 'Laptop')].id").get(0);
        List<String> items = JsonPath.read(packet, "$.tasks[?(@.title == 'Laptop')].subtasks[*].id");
        assertThat(items).hasSize(2);
        assertThat(JsonPath.<List<String>>read(packet, "$.tasks[?(@.title == 'Sabre VPN')].subtasks[*].title"))
                .containsExactly("Request the VPN token");

        // The owner ticks; someone else can't.
        String ticked = ok(IT, put("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop + "/subtasks/"
                + items.get(0)), "{\"done\":true}");
        assertThat((Boolean) JsonPath.read(ticked, "$.subtasks[0].done")).isTrue();
        assertThat((String) JsonPath.read(ticked, "$.subtasks[0].doneBy")).isNotBlank();
        assertThat((String) JsonPath.read(ticked, "$.status")).isEqualTo("IN_PROGRESS");
        call(put("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop + "/subtasks/" + items.get(1))
                .with(FINANCE), "{\"done\":true}").andExpect(status().isForbidden());

        // HR renames the list; what was ticked stays ticked.
        String edited = ok(HR, patch("/api/v1/onboarding/packets/" + packetId + "/tasks/" + laptop),
                "{\"subtasks\":[\"Image the laptop\",\"Record the asset tag\",\"Install the VPN client\"],"
                        + "\"step\":\"Day 1\"}");
        assertThat(JsonPath.<List<Boolean>>read(edited, "$.subtasks[*].done")).containsExactly(true, false, false);
        assertThat((String) JsonPath.read(edited, "$.step")).isEqualTo("Day 1");

        // The new hire ticks their checklist in the portal; the last tick finishes the step.
        MockHttpSession ravi = (MockHttpSession) mockMvc.perform(post("/api/v1/auth/dev-login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + newHireEmail + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn().getRequest().getSession(false);
        String portal = ok(ravi, get("/api/v1/portal/onboarding"), null);
        String task = JsonPath.<List<String>>read(portal, "$.packets[0].yourTasks[?(@.title == 'Agentic engineering')].id")
                .get(0);
        List<String> mine = JsonPath.read(portal,
                "$.packets[0].yourTasks[?(@.title == 'Agentic engineering')].subtasks[*].id");
        assertThat(JsonPath.<List<String>>read(portal, "$.packets[0].yourTasks[*].step"))
                .containsOnly("Agentic engineering");
        String first = ok(ravi, put("/api/v1/portal/onboarding/tasks/" + task + "/subtasks/" + mine.get(0)),
                "{\"done\":true}");
        assertThat((Boolean) JsonPath.read(first, "$.done")).isFalse();
        String last = ok(ravi, put("/api/v1/portal/onboarding/tasks/" + task + "/subtasks/" + mine.get(1)),
                "{\"done\":true}");
        assertThat((Boolean) JsonPath.read(last, "$.done")).isTrue();
        call(put("/api/v1/portal/onboarding/tasks/" + task + "/subtasks/" + mine.get(1)).session(ravi),
                "{\"done\":false}").andExpect(status().isConflict());

        // A step with nothing to give or tick is finished with "I've done this"; a checklist one isn't.
        String read = JsonPath.<List<String>>read(portal, "$.packets[0].yourTasks[?(@.title == 'Read the handbook')].id")
                .get(0);
        assertThat((Boolean) JsonPath.read(ok(ravi, post("/api/v1/portal/onboarding/tasks/" + read + "/done"), null),
                "$.done")).isTrue();
        String view = ok(HR, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat(JsonPath.<List<String>>read(view, "$.tasks[?(@.newHire == true)].status")).containsOnly("DONE");
    }
}
