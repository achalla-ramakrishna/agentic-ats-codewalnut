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

/**
 * ONB-29..33: the Induction Program. Sessions with a trainer, a Meet invite, materials, the recording, a quiz and an
 * exercise; the mentor; the new hire's side in the portal; the induction task finishing; the dashboard. Runs on the
 * built-in assistant (no AI) and the fake calendar. Fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class InductionFlowTest {

    private static final RequestPostProcessor HR = user("hr@codewalnut.test");
    private static final RequestPostProcessor MENTOR = user("mentor@codewalnut.test");
    private static final RequestPostProcessor FINANCE = user("finance@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CalendarClient calendar;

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

    private String packetWithInduction(String newHireEmail, String client) throws Exception {
        String saved = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Induction %s","tasks":[
                  {"title":"Induction program","category":"TRAINING","step":"Induction program","induction":true,
                   "subtasks":["Agentic engineering","Domain training %s"]},
                  {"title":"Read the handbook","category":"TRAINING","newHire":true}]}""".formatted(tag, tag));
        assertThat((List<Boolean>) JsonPath.read(saved, "$.tasks[*].induction")).containsExactly(true, false);
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Kiran Test","newHireEmail":"%s","clientName":"%s",
                 "joiningDate":"%s"}""".formatted(JsonPath.read(saved, "$.id"), newHireEmail, client,
                today.plusDays(14)));
        return JsonPath.read(packet, "$.summary.id");
    }

    @Test
    void inductionRunsFromSessionsToDone() throws Exception {
        String newHireEmail = "kiran." + tag + "@gmail.com";
        String client = "Sabre " + tag;
        String packetId = packetWithInduction(newHireEmail, client);
        String base = "/api/v1/onboarding/packets/" + packetId + "/induction";

        // Sessions from the template, with a quiz and an exercise (the standard ones, or the last hire's).
        String induction = ok(HR, get(base), null);
        assertThat((List<String>) JsonPath.read(induction, "$.sessions[*].title"))
                .containsExactly("Agentic engineering", "Domain training " + tag);
        assertThat((List<String>) JsonPath.read(induction, "$.sessions[*].status")).containsOnly("PLANNED");
        assertThat((List<?>) JsonPath.read(induction, "$.sessions[0].quiz")).hasSize(4);
        assertThat((String) JsonPath.read(induction, "$.sessions[0].exercisePrompt")).isNotBlank();
        assertThat((List<?>) JsonPath.read(induction, "$.sessions[1].quiz")).isNotEmpty(); // starter domain questions
        List<String> planned = JsonPath.read(induction, "$.sessions[*].plannedDate");
        assertThat(planned).allMatch(d -> LocalDate.parse(d).isBefore(today.plusDays(14)));
        String agentic = JsonPath.read(induction, "$.sessions[0].id");
        String domain = JsonPath.read(induction, "$.sessions[1].id");

        // Only coordinators, the mentor and the session's trainer.
        call(get(base).with(RECRUITER), null).andExpect(status().isForbidden());
        call(get(base).with(MENTOR), null).andExpect(status().isForbidden());
        ok(HR, put(base + "/mentor"), "{\"mentorId\":\"" + userId("mentor@codewalnut.test") + "\"}");
        assertThat((String) JsonPath.read(ok(MENTOR, get(base), null), "$.mentor.email")).isEqualTo("mentor@codewalnut.test");
        call(put(base + "/mentor").with(MENTOR), "{\"mentorId\":null}").andExpect(status().isForbidden());

        ok(HR, patch(base + "/sessions/" + agentic), "{\"trainerId\":\"" + userId("finance@codewalnut.test") + "\"}");
        ok(FINANCE, patch(base + "/sessions/" + agentic), "{\"durationMinutes\":90}");
        call(patch(base + "/sessions/" + domain).with(FINANCE), "{\"durationMinutes\":90}")
                .andExpect(status().isForbidden());
        call(patch(base + "/sessions/" + agentic).with(HR), "{\"trainerId\":\"" + userId("recruiter@codewalnut.test")
                + "\"}").andExpect(status().is2xxSuccessful()); // hiring staff can train
        ok(HR, patch(base + "/sessions/" + agentic), "{\"trainerId\":\"" + userId("finance@codewalnut.test") + "\"}");

        // A Google Meet invite to the new hire, the trainer and the mentor.
        FakeCalendarClient fake = (FakeCalendarClient) calendar;
        int before = fake.created().size();
        String scheduled = ok(FINANCE, post(base + "/sessions/" + agentic + "/schedule"),
                "{\"startsAt\":\"" + today.plusDays(3) + "T10:00:00\"}");
        assertThat((String) JsonPath.read(scheduled, "$.status")).isEqualTo("SCHEDULED");
        assertThat((String) JsonPath.read(scheduled, "$.meetLink")).contains("fake-meet");
        CalendarClient.Invite invite = fake.created().get(before);
        assertThat(invite.attendees()).containsExactlyInAnyOrder(newHireEmail, "finance@codewalnut.test",
                "mentor@codewalnut.test");
        assertThat(invite.title()).isEqualTo("Induction: Agentic engineering – Kiran Test");
        assertThat(java.time.Duration.between(invite.start(), invite.end()).toMinutes()).isEqualTo(90);

        // Materials and the recording, summed up for the next hire.
        String file = JsonPath.read(mockMvc.perform(multipart("/api/v1/onboarding/files")
                        .file(new MockMultipartFile("file", "agentic-slides.txt", "text/plain",
                                "Plan first, then let the agent write code.".getBytes(StandardCharsets.UTF_8)))
                        .with(FINANCE).with(csrf()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        ok(FINANCE, post(base + "/sessions/" + agentic + "/materials"), "{\"fileIds\":[\"" + file + "\"]}");
        call(patch(base + "/sessions/" + agentic).with(FINANCE), "{\"recordingUrl\":\"ftp://x\"}")
                .andExpect(status().isBadRequest());
        String recorded = ok(FINANCE, patch(base + "/sessions/" + agentic), """
                {"recordingUrl":"https://fathom.video/share/abc%s",
                 "transcript":"Welcome everyone to the agentic engineering session today. We always start with a plan in plan mode before the agent writes any code. Then we run the tests and read every line the agent wrote."}"""
                .formatted(tag));
        assertThat((String) JsonPath.read(recorded, "$.recordingSummary")).contains("plan mode");
        String draft = ok(FINANCE, post(base + "/sessions/" + agentic + "/quiz/draft"), null);
        assertThat((Boolean) JsonPath.read(draft, "$.ai")).isFalse();
        assertThat((List<?>) JsonPath.read(draft, "$.questions")).isNotEmpty();

        // The new hire: sessions, Meet link, materials, recording; the quiz without its answers.
        MockHttpSession kiran = (MockHttpSession) mockMvc.perform(post("/api/v1/auth/dev-login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + newHireEmail + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn().getRequest().getSession(false);
        String portal = ok(kiran, get("/api/v1/portal/onboarding"), null);
        assertThat((String) JsonPath.read(portal, "$.packets[0].induction.mentorEmail")).isEqualTo("mentor@codewalnut.test");
        assertThat((String) JsonPath.read(portal, "$.packets[0].induction.sessions[0].meetLink")).contains("fake-meet");
        assertThat((String) JsonPath.read(portal, "$.packets[0].induction.sessions[0].materials[0].name"))
                .isEqualTo("agentic-slides.txt");
        assertThat((List<java.util.Map<String, Object>>) JsonPath.read(portal,
                "$.packets[0].induction.sessions[0].quiz.questions")).hasSize(4)
                .allSatisfy(q -> assertThat(q).doesNotContainKey("answer"));
        assertThat((List<String>) JsonPath.read(portal, "$.packets[0].teamTasks[*].title"))
                .doesNotContain("Induction program");
        mockMvc.perform(get("/api/v1/portal/onboarding/induction/" + agentic + "/materials/" + file).session(kiran))
                .andExpect(status().isOk());

        // The quiz: wrong answers can be retried; right answers pass.
        List<Integer> right = JsonPath.read(ok(HR, get(base), null), "$.sessions[0].quiz[*].answer");
        List<Integer> wrong = right.stream().map(a -> (a + 1) % 3).toList();
        String failed = ok(kiran, post("/api/v1/portal/onboarding/induction/" + agentic + "/quiz"),
                "{\"answers\":" + wrong + "}");
        assertThat((Boolean) JsonPath.read(failed, "$.passed")).isFalse();
        assertThat((List<?>) JsonPath.read(failed, "$.wrong")).hasSize(4);
        String passed = ok(kiran, post("/api/v1/portal/onboarding/induction/" + agentic + "/quiz"),
                "{\"answers\":" + right + "}");
        assertThat((Integer) JsonPath.read(passed, "$.score")).isEqualTo(100);
        assertThat((Integer) JsonPath.read(passed, "$.session.quiz.attempts")).isEqualTo(2);

        // The exercise: the AI reviews first, then the trainer accepts or sends back with a comment.
        String submitted = ok(kiran, post("/api/v1/portal/onboarding/induction/" + agentic + "/exercise"), """
                {"answer":"I started with a plan in plan mode, then tested the change with the unit tests.",
                 "link":"https://github.com/example/training/pull/1"}""");
        assertThat((String) JsonPath.read(submitted, "$.exercise.status")).isEqualTo("SUBMITTED");
        String forTrainer = ok(FINANCE, get(base), null);
        assertThat((List<?>) JsonPath.read(forTrainer, "$.sessions[0].exerciseReview.checks")).hasSize(3);
        call(post(base + "/sessions/" + agentic + "/exercise/review").with(FINANCE), "{\"accept\":false}")
                .andExpect(status().isBadRequest());
        ok(FINANCE, post(base + "/sessions/" + agentic + "/exercise/review"),
                "{\"accept\":false,\"comment\":\"Add a screenshot of the passing tests\"}");
        String back = ok(kiran, get("/api/v1/portal/onboarding"), null);
        assertThat((String) JsonPath.read(back, "$.packets[0].induction.sessions[0].exercise.comment"))
                .contains("screenshot");
        ok(kiran, post("/api/v1/portal/onboarding/induction/" + agentic + "/exercise"),
                "{\"answer\":\"Plan, tests and a screenshot\",\"link\":\"https://github.com/example/training/pull/1\"}");
        ok(FINANCE, post(base + "/sessions/" + agentic + "/exercise/review"), "{\"accept\":true}");

        // Held: the first session is done. The trainer sees it in their list.
        String held = ok(FINANCE, put(base + "/sessions/" + agentic + "/held"), "{\"held\":true}");
        assertThat((Boolean) JsonPath.read(held, "$.done")).isTrue();
        String mine = ok(FINANCE, get("/api/v1/onboarding/induction/mine"), null);
        assertThat((List<String>) JsonPath.read(mine, "$[?(@.packetId == '" + packetId + "')].sessions[*].title"))
                .containsExactly("Agentic engineering");

        // The second session without a quiz or exercise: held is done, and the induction task finishes.
        ok(HR, patch(base + "/sessions/" + domain), "{\"quiz\":[]}");
        ok(HR, put(base + "/sessions/" + domain + "/held"), "{\"held\":true}");
        String packet = ok(HR, get("/api/v1/onboarding/packets/" + packetId), null);
        assertThat((List<String>) JsonPath.read(packet, "$.tasks[?(@.induction == true)].status"))
                .containsExactly("DONE");

        // The dashboard shows how far the induction is.
        String dashboard = ok(HR, get("/api/v1/onboarding/dashboard"), null);
        List<Integer> percent = JsonPath.read(dashboard,
                "$.induction.people[?(@.packetId == '" + packetId + "')].percent");
        assertThat(percent).containsExactly(100);

        // A session that is not held any more reopens the task.
        ok(HR, put(base + "/sessions/" + domain + "/held"), "{\"held\":false}");
        assertThat((List<String>) JsonPath.read(ok(HR, get("/api/v1/onboarding/packets/" + packetId), null),
                "$.tasks[?(@.induction == true)].status")).containsExactly("IN_PROGRESS");
    }

    @Test
    void theNextHireStartsFromTheLastHiresSessionsAndOthersCantSeeThem() throws Exception {
        String client = "Maersk " + tag;
        String first = packetWithInduction("a." + tag + "@gmail.com", client);
        String firstBase = "/api/v1/onboarding/packets/" + first + "/induction";
        String agentic = JsonPath.read(ok(HR, get(firstBase), null), "$.sessions[0].id");
        ok(HR, patch(firstBase + "/sessions/" + agentic), """
                {"trainerId":"%s","description":"Maersk's way of using agents","exercisePrompt":"Ship one change",
                 "recordingUrl":"https://fathom.video/share/m%s"}""".formatted(userId("finance@codewalnut.test"), tag));
        ok(HR, put(firstBase + "/sessions/" + agentic + "/held"), "{\"held\":true}");

        // A packet without the induction adds it: the default sessions, copying the last hire's for this client.
        String templates = ok(HR, get("/api/v1/onboarding/templates"), null);
        String starter = JsonPath.<List<String>>read(templates, "$[?(@.name == 'CodeWalnut engineer (India)')].id").get(0);
        String plain = ok(HR, post("/api/v1/onboarding/templates"),
                "{\"name\":\"Plain " + tag + "\",\"tasks\":[{\"title\":\"Laptop\",\"category\":\"IT_EQUIPMENT\"}]}");
        String second = JsonPath.read(ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Second Test","clientName":"%s","joiningDate":"%s"}"""
                .formatted(JsonPath.read(plain, "$.id"), client, today.plusDays(20))), "$.summary.id");
        String secondBase = "/api/v1/onboarding/packets/" + second + "/induction";
        call(get(secondBase).with(HR), null).andExpect(status().isNotFound());
        String added = ok(HR, post(secondBase), null);
        assertThat((List<String>) JsonPath.read(added, "$.sessions[*].title")).containsExactly("Agentic engineering",
                "Great pull requests", "Tech stack training", "Client induction", "Domain training",
                "Project architecture");
        assertThat((String) JsonPath.read(added, "$.sessions[0].description")).isEqualTo("Maersk's way of using agents");
        assertThat((String) JsonPath.read(added, "$.sessions[0].trainer.email")).isEqualTo("finance@codewalnut.test");
        assertThat((List<String>) JsonPath.read(added, "$.sessions[0].earlier[*].recordingUrl"))
                .contains("https://fathom.video/share/m" + tag);
        call(post(secondBase).with(HR), null).andExpect(status().isConflict());
        assertThat(starter).isNotNull();

        // Sessions can be added and removed by the coordinator; not by someone unrelated.
        String withOne = ok(HR, post(secondBase + "/sessions"), "{\"title\":\"Maersk security rules\"}");
        assertThat((List<String>) JsonPath.read(withOne, "$.sessions[*].title")).hasSize(7).contains("Maersk security rules");
        String last = JsonPath.read(withOne, "$.sessions[6].id");
        call(delete(secondBase + "/sessions/" + last).with(RECRUITER), null).andExpect(status().isForbidden());
        assertThat((List<?>) JsonPath.read(ok(HR, delete(secondBase + "/sessions/" + last), null), "$.sessions"))
                .hasSize(6);
    }

    @Test
    void templateSessionsCarryWhatTheyCoverAndTheirMaterialsToEveryNewHire() throws Exception {
        // ONB-36: HR writes each session once in the template, with the material every new hire gets.
        String slides = JsonPath.read(mockMvc.perform(multipart("/api/v1/onboarding/files")
                        .file(new MockMultipartFile("file", "pr-checklist.txt", "text/plain",
                                "Small PRs, a clear title, tests.".getBytes(StandardCharsets.UTF_8)))
                        .with(HR).with(csrf()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        String saved = ok(HR, post("/api/v1/onboarding/templates"), """
                {"name":"Sessions %s","tasks":[
                  {"title":"Induction program","category":"TRAINING","step":"Induction program","induction":true,
                   "sessions":[
                     {"title":"Great pull requests","description":"How we write and review PRs.","fileIds":["%s"]},
                     {"title":"Tech stack training","description":"The stack, in general."},
                     {"title":"Domain training %s"}]},
                  {"title":"Create the company email ID","category":"ACCESS","step":"Laptop, ID and access"}]}"""
                .formatted(tag, slides, tag));
        assertThat((List<String>) JsonPath.read(saved, "$.tasks[0].sessions[*].title"))
                .containsExactly("Great pull requests", "Tech stack training", "Domain training " + tag);
        assertThat((List<String>) JsonPath.read(saved, "$.tasks[0].subtasks"))
                .containsExactly("Great pull requests", "Tech stack training", "Domain training " + tag);
        assertThat((String) JsonPath.read(saved, "$.tasks[0].sessions[0].files[0].name")).isEqualTo("pr-checklist.txt");

        // The plan's sessions join the induction: React replaces the generic stack session, a same-named one
        // takes the plan's description.
        String newHireEmail = "meena." + tag + "@gmail.com";
        String packet = ok(HR, post("/api/v1/onboarding/packets"), """
                {"templateId":"%s","newHireName":"Meena Test","newHireEmail":"%s","clientName":"Sabre %s",
                 "joiningDate":"%s","inductionSessions":[
                   {"title":"Front end: React","description":"Components and hooks.","replaces":"Tech stack training"},
                   {"title":"Domain training %s","description":"Fares and pricing at Sabre."}]}"""
                .formatted(JsonPath.read(saved, "$.id"), newHireEmail, tag, today.plusDays(14), tag));
        String packetId = JsonPath.read(packet, "$.summary.id");
        String induction = ok(HR, get("/api/v1/onboarding/packets/" + packetId + "/induction"), null);
        assertThat((List<String>) JsonPath.read(induction, "$.sessions[*].title"))
                .containsExactly("Great pull requests", "Front end: React", "Domain training " + tag);
        assertThat(JsonPath.<List<String>>read(induction, "$.sessions[*].plannedDate")).isSorted();
        assertThat((String) JsonPath.read(induction, "$.sessions[0].description")).isEqualTo("How we write and review PRs.");
        assertThat((String) JsonPath.read(induction, "$.sessions[2].description")).isEqualTo("Fares and pricing at Sabre.");
        assertThat((String) JsonPath.read(induction, "$.sessions[0].materials[0].name")).isEqualTo("pr-checklist.txt");

        // The new hire sees and opens the template's material.
        MockHttpSession meena = (MockHttpSession) mockMvc.perform(post("/api/v1/auth/dev-login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + newHireEmail + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn().getRequest().getSession(false);
        String portal = ok(meena, get("/api/v1/portal/onboarding"), null);
        assertThat((String) JsonPath.read(portal, "$.packets[0].induction.sessions[0].materials[0].name"))
                .isEqualTo("pr-checklist.txt");
        String session = JsonPath.read(portal, "$.packets[0].induction.sessions[0].id");
        mockMvc.perform(get("/api/v1/portal/onboarding/induction/" + session + "/materials/" + slides).session(meena))
                .andExpect(status().isOk());

        // Only people who run onboarding write templates.
        call(post("/api/v1/onboarding/templates").with(MENTOR),
                "{\"name\":\"x\",\"tasks\":[{\"title\":\"x\",\"category\":\"OTHER\"}]}")
                .andExpect(status().isForbidden());
    }
}
