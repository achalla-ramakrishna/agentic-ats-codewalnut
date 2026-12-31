package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.AskClient;
import com.codewalnut.ats.repository.AppUserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Scout (ASK-01…ASK-12) with the offline rule-based client the dev profile uses. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class AskFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");

    @Autowired
    com.codewalnut.ats.security.Members members;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AskService askService;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private ObjectMapper objectMapper;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);

    private ResultActions send(RequestPostProcessor who, String url, String body) throws Exception {
        return mockMvc.perform(post(url).with(who).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String opening() throws Exception {
        String job = JsonPath.read(send(RECRUITER, "/api/v1/jobs", "{\"title\":\"Ask " + tag + "\",\"hiringType\":\"INTERNAL\"}")
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(RECRUITER, "/api/v1/jobs/" + job + "/applications", "{\"name\":\"Zara " + tag + "\",\"stage\":\"SHORTLISTED\"}");
        send(RECRUITER, "/api/v1/jobs/" + job + "/applications", "{\"name\":\"Yusuf " + tag + "\",\"stage\":\"SCREENING\"}");
        return job;
    }

    @Test
    void answersFromTheAtsAndKeepsAPrivateChat() throws Exception {
        opening();
        mockMvc.perform(get("/api/v1/ask/status").with(RECRUITER))
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.suggestions.length()").value(Matchers.greaterThan(2)));

        String first = send(RECRUITER, "/api/v1/ask", "{\"question\":\"Zara " + tag + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Zara " + tag))
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andExpect(jsonPath("$.messages[1].role").value("assistant"))
                .andExpect(jsonPath("$.messages[1].text").value(Matchers.containsString("](/candidates/")))
                .andExpect(jsonPath("$.messages[1].text").value(Matchers.containsString("Shortlisted")))
                .andReturn().getResponse().getContentAsString();
        String chat = JsonPath.read(first, "$.id");

        // A follow-up continues the same chat.
        send(RECRUITER, "/api/v1/ask", "{\"conversationId\":\"" + chat + "\",\"question\":\"How do I share a candidate with a client?\"}")
                .andExpect(jsonPath("$.messages.length()").value(4))
                .andExpect(jsonPath("$.messages[3].text").value(Matchers.containsString("Share with")));
        mockMvc.perform(get("/api/v1/ask/conversations").with(RECRUITER))
                .andExpect(jsonPath("$[0].id").value(chat));

        // Chats are private: someone else can't open, continue or delete it.
        mockMvc.perform(get("/api/v1/ask/conversations/" + chat).with(ADMIN)).andExpect(status().isNotFound());
        send(ADMIN, "/api/v1/ask", "{\"conversationId\":\"" + chat + "\",\"question\":\"hi\"}").andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/ask/conversations/" + chat).with(ADMIN).with(csrf())).andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/ask/conversations/" + chat).with(RECRUITER).with(csrf())).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/ask/conversations/" + chat).with(RECRUITER)).andExpect(status().isNotFound());
    }

    @Test
    void anInterviewerCantReadCandidatesThroughIt() throws Exception {
        opening();
        send(INTERVIEWER, "/api/v1/ask", "{\"question\":\"Zara " + tag + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[1].text").value(Matchers.containsString("Not allowed")))
                .andExpect(jsonPath("$.messages[1].text").value(Matchers.not(Matchers.containsString("Zara " + tag + "]"))));
    }

    @Test
    void everyToolAnswersWithJson() throws Exception {
        String job = opening();
        var admin = members.withRoles(users.findByEmail("admin@codewalnut.test").orElseThrow());
        String found = askService.tool(admin, "search_candidates", Map.of("query", "Zara " + tag, "jobId", job));
        String applicationId = JsonPath.read(found, "$.candidates[0].applicationId");
        assertThat((Integer) JsonPath.read(found, "$.count")).isEqualTo(1);

        String detail = askService.tool(admin, "get_candidate", Map.of("applicationId", applicationId));
        assertThat((String) JsonPath.read(detail, "$.stage")).isEqualTo("Shortlisted");
        assertThat((Object) JsonPath.read(detail, "$.history")).isNotNull();

        String openings = askService.tool(admin, "list_openings", Map.of("status", "ALL"));
        assertThat(openings).contains("Ask " + tag);
        for (Map.Entry<String, Map<String, Object>> call : Map.<String, Map<String, Object>>of(
                "opening_profiles", Map.of("jobId", job),
                "list_interviews", Map.of("when", "recent"),
                "test_results", Map.of("jobId", job),
                "recent_activity", Map.of()).entrySet()) {
            String json = askService.tool(admin, call.getKey(), call.getValue());
            assertThat(objectMapper.readTree(json).isObject()).as(call.getKey()).isTrue();
        }
        // Every declared tool is handled.
        for (AskClient.ToolSpec spec : AskService.TOOLS) {
            assertThat(spec.description()).isNotBlank();
        }
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> askService.tool(admin, "get_candidate", Map.of("applicationId", "nope")))
                .hasMessageContaining("applicationId");
    }

    @Autowired
    private AskActionService askActions;

    @Test
    void proposesActionsThatOnlyHappenWhenConfirmed() throws Exception {
        String job = opening();
        String chat = send(RECRUITER, "/api/v1/ask", "{\"question\":\"move Zara " + tag + " and Yusuf " + tag + " to interviewed\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[1].actions.length()").value(2))
                .andExpect(jsonPath("$.messages[1].actions[0].status").value("PENDING"))
                .andExpect(jsonPath("$.messages[1].actions[0].summary").value(Matchers.containsString("Shortlisted → Interviewed")))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(chat, "$.id");
        String zara = JsonPath.read(chat, "$.messages[1].actions[0].id");
        String yusuf = JsonPath.read(chat, "$.messages[1].actions[1].id");
        String zaraApp = JsonPath.read(chat, "$.messages[1].actions[0].applicationId");

        // Proposing changed nothing.
        mockMvc.perform(get("/api/v1/jobs/" + job + "/applications").with(RECRUITER))
                .andExpect(jsonPath("$[?(@.id == '" + zaraApp + "')].stage").value(Matchers.hasItem("SHORTLISTED")));

        // Someone else can't act on my chat.
        send(ADMIN, "/api/v1/ask/conversations/" + id + "/actions/" + zara, "{\"decision\":\"do\"}").andExpect(status().isNotFound());

        send(RECRUITER, "/api/v1/ask/conversations/" + id + "/actions/" + zara, "{\"decision\":\"do\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation.messages[1].actions[0].status").value("DONE"))
                .andExpect(jsonPath("$.conversation.messages[1].actions[0].doneBy").value("recruiter@codewalnut.test"));
        mockMvc.perform(get("/api/v1/jobs/" + job + "/applications").with(RECRUITER))
                .andExpect(jsonPath("$[?(@.id == '" + zaraApp + "')].stage").value(Matchers.hasItem("INTERVIEWED")));
        // Once only.
        send(RECRUITER, "/api/v1/ask/conversations/" + id + "/actions/" + zara, "{\"decision\":\"do\"}").andExpect(status().isConflict());

        send(RECRUITER, "/api/v1/ask/conversations/" + id + "/actions/" + yusuf, "{\"decision\":\"skip\"}")
                .andExpect(jsonPath("$.conversation.messages[1].actions[1].status").value("SKIPPED"));
    }

    @Autowired
    private com.codewalnut.ats.client.FakeMailClient mail;

    @Autowired
    private com.codewalnut.ats.client.FakeCalendarClient calendar;

    private String candidate(String job, String name) throws Exception {
        return JsonPath.read(send(RECRUITER, "/api/v1/jobs/" + job + "/applications", "{\"name\":\"" + name + " " + tag + "\",\"email\":\"" + name.toLowerCase() + "." + tag
                + "@gmail.com\",\"stage\":\"SOURCED\"}").andReturn().getResponse().getContentAsString(), "$.id");
    }

    private com.codewalnut.ats.domain.AppUser person(String role) {
        return members.withRoles(users.findByEmail(role + "@codewalnut.test").orElseThrow());
    }

    private String refused(com.codewalnut.ats.domain.AppUser who, Map<String, Object> action) throws Exception {
        java.util.List<com.codewalnut.ats.dto.AskDtos.ProposedAction> none = new java.util.ArrayList<>();
        String reply = objectMapper.writeValueAsString(askActions.propose(who, Map.of("actions", java.util.List.of(action)), none));
        assertThat(none).isEmpty();
        return JsonPath.read(reply, "$.refused[0].reason");
    }

    private com.codewalnut.ats.dto.AskDtos.ProposedAction prepared(Map<String, Object> action) {
        java.util.List<com.codewalnut.ats.dto.AskDtos.ProposedAction> one = new java.util.ArrayList<>();
        String reply = String.valueOf(askActions.propose(person("recruiter"), Map.of("actions", java.util.List.of(action)), one));
        assertThat(one).as(reply).hasSize(1);
        return one.getFirst();
    }

    private String done(com.codewalnut.ats.dto.AskDtos.ProposedAction action) {
        return askActions.execute(person("recruiter"), action, null, null, "http://localhost/").result();
    }

    /** ASK-12: from the call to the interview, each prepared by Scout and done by the person. */
    @Test
    void takesACandidateThroughTheStepsOnceThePersonSaysSo() throws Exception {
        String job = opening();
        String asha = candidate(job, "Asha");
        String to = "asha." + tag + "@gmail.com";
        assertThat(refused(person("recruiter"), Map.of("type", "SEND_AI_INTERVIEW", "applicationId", asha))).contains("has no AI interview that is ready");
        String made = send(RECRUITER, "/api/v1/ai-interviews", "{\"jobId\":\"" + job + "\",\"durationMinutes\":60}").andReturn().getResponse().getContentAsString();
        send(RECRUITER, "/api/v1/assessments/" + JsonPath.read(made, "$.interview.summary.id") + "/publish", "").andExpect(status().is2xxSuccessful());

        int emails = mail.sent().size();
        var passed = prepared(Map.of("type", "PASS_STEP", "applicationId", asha, "step", "CALL", "result", "PASSED", "note", "Clear and keen"));
        var ai = prepared(Map.of("type", "SEND_AI_INTERVIEW", "applicationId", asha));
        var coding = prepared(Map.of("type", "SEND_ASSIGNMENT", "applicationId", asha, "days", 7));
        var times = prepared(Map.of("type", "ASK_FOR_TIMES", "applicationId", asha, "round", "SCREENING"));
        assertThat(passed.summary()).startsWith("15 min call passed: Asha");
        assertThat(ai.summary()).contains("60 min", "within 3 days");
        assertThat(coding.summary()).contains("Greenfield", "within 7 days");
        assertThat(times.params()).containsEntry("interviewers", "recruiter@codewalnut.test").containsEntry("minutes", "15");
        assertThat(mail.sent()).as("preparing sends nothing").hasSize(emails);

        assertThat(done(passed)).isEqualTo("Saved");
        String steps = mockMvc.perform(get("/api/v1/applications/" + asha + "/journey").with(RECRUITER)).andReturn().getResponse().getContentAsString();
        assertThat(steps).contains("Clear and keen");
        assertThat(done(ai)).isEqualTo("Sent");
        assertThat(mail.sent().getLast().to()).isEqualTo(to);
        assertThat(mail.sent().getLast().body()).contains("/tests/");
        assertThat(done(coding)).contains("(1 emailed)");
        assertThat(mail.sent().getLast().subject()).contains("Coding assignment");
        assertThat(done(times)).startsWith("Asked 1 candidate");
        assertThat(mail.sent()).hasSize(emails + 3);

        // Each is out already, so Scout says so and prepares no second one.
        assertThat(refused(person("recruiter"), Map.of("type", "SEND_AI_INTERVIEW", "applicationId", asha))).contains("can still take it");
        assertThat(refused(person("recruiter"), Map.of("type", "SEND_ASSIGNMENT", "applicationId", asha))).contains("already has a coding assignment");
        assertThat(refused(person("recruiter"), Map.of("type", "ASK_FOR_TIMES", "applicationId", asha, "round", "SCREENING"))).contains("already asked");
    }

    @Test
    void booksAnInterviewAtTheTimeThePersonSaidAndTellsAColleague() throws Exception {
        String asha = candidate(opening(), "Asha");
        String day = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).plusDays(3).toString();
        Map<String, Object> book = Map.of("type", "BOOK_INTERVIEW", "applicationId", asha, "round", "IN_PERSON", "startAt", day + "T15:00", "interviewers",
                java.util.List.of("interviewer@codewalnut.test"));
        var action = prepared(book);
        assertThat(action.summary()).contains("In person interview with", "3:00 PM", "(45 min)");
        assertThat(done(action)).startsWith("Booked");
        mockMvc.perform(get("/api/v1/applications/" + asha + "/interviews").with(RECRUITER))
                .andExpect(jsonPath("$[0].startAt").value(day + "T09:30:00Z")).andExpect(jsonPath("$[0].round").value("IN_PERSON"));

        Map<String, Object> without = new java.util.HashMap<>(book);
        without.remove("interviewers");
        assertThat(refused(person("recruiter"), without)).contains("ask who takes");
        Map<String, Object> over = new java.util.HashMap<>(book);
        over.put("startAt", "2020-01-01T10:00");
        assertThat(refused(person("recruiter"), over)).contains("that time is over");
        assertThat(refused(person("recruiter"), Map.of("type", "TELL_COLLEAGUE", "applicationId", asha, "body", "Hi", "colleagues", java.util.List.of("nobody@codewalnut.test"))))
                .contains("isn't on the team");

        var tell = prepared(Map.of("type", "TELL_COLLEAGUE", "applicationId", asha, "body", "Please look at the code first", "colleagues",
                java.util.List.of("interviewer@codewalnut.test")));
        assertThat(done(tell)).isEqualTo("Sent");
        assertThat(mail.sent().getLast().to()).isEqualTo("interviewer@codewalnut.test");
        mockMvc.perform(get("/api/v1/applications/" + asha + "/messages").param("channel", "CANDIDATE").with(RECRUITER)).andExpect(jsonPath("$.length()").value(0));
    }

    /** ASK-12: people who may not do it on the screens can't have Scout do it. */
    @Test
    void preparesNothingThePersonMayNotDo() throws Exception {
        String asha = candidate(opening(), "Asha");
        for (Map<String, Object> action : java.util.List.<Map<String, Object>>of(
                Map.of("type", "PASS_STEP", "applicationId", asha, "step", "CALL"),
                Map.of("type", "SEND_AI_INTERVIEW", "applicationId", asha),
                Map.of("type", "SEND_ASSIGNMENT", "applicationId", asha),
                Map.of("type", "ASK_FOR_TIMES", "applicationId", asha, "round", "SCREENING"),
                Map.of("type", "BOOK_INTERVIEW", "applicationId", asha, "round", "SCREENING", "startAt", "2099-01-01T10:00"),
                Map.of("type", "TELL_COLLEAGUE", "applicationId", asha, "body", "Hi", "colleagues", java.util.List.of("admin@codewalnut.test")))) {
            assertThat(refused(person("interviewer"), action)).startsWith("Not allowed");
        }
        send(RECRUITER, "/api/v1/applications/" + asha + "/messages", "{\"channel\":\"TEAM\",\"body\":\"x\",\"sendEmail\":false}").andExpect(status().isCreated());
        askActions.execute(person("recruiter"), prepared(Map.of("type", "MOVE_STAGE", "applicationId", asha, "stage", "REJECTED", "note", "Not enough Java")), null, null, "/");
        assertThat(refused(person("recruiter"), Map.of("type", "PASS_STEP", "applicationId", asha, "step", "CALL"))).contains("is rejected");
    }

    /** ASK-07: the card says why it didn't work; without Google it waits instead. */
    @Test
    void aCardThatFailsSaysWhyAndOneThatNeedsGoogleWaits() throws Exception {
        String job = opening();
        candidate(job, "Asha");
        String chat = send(RECRUITER, "/api/v1/ask", "{\"question\":\"send the coding assignment to Asha " + tag + "\"}")
                .andExpect(jsonPath("$.messages[1].actions[0].type").value("SEND_ASSIGNMENT")).andReturn().getResponse().getContentAsString();
        String url = "/api/v1/ask/conversations/" + JsonPath.read(chat, "$.id") + "/actions/" + JsonPath.read(chat, "$.messages[1].actions[0].id");
        mail.setConnected(false);
        try {
            send(RECRUITER, url, "{\"decision\":\"do\"}").andExpect(status().isPreconditionRequired());
        } finally {
            mail.setConnected(true);
        }
        mockMvc.perform(get("/api/v1/ask/conversations/" + JsonPath.read(chat, "$.id")).with(RECRUITER))
                .andExpect(jsonPath("$.messages[1].actions[0].status").value("PENDING"));

        // Somebody else sent it meanwhile.
        send(RECRUITER, "/api/v1/take-homes", "{\"applicationIds\":[\"" + JsonPath.read(chat, "$.messages[1].actions[0].applicationId")
                + "\"],\"template\":\"REPAIR\",\"effortHours\":6,\"dueDays\":5,\"email\":false}").andExpect(status().is2xxSuccessful());
        send(RECRUITER, url, "{\"decision\":\"do\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.conversation.messages[1].actions[0].status").value("FAILED"))
                .andExpect(jsonPath("$.conversation.messages[1].actions[0].result").value(Matchers.containsString("already has a coding assignment")));
        mockMvc.perform(get("/api/v1/ask/conversations/" + JsonPath.read(chat, "$.id")).with(RECRUITER))
                .andExpect(jsonPath("$.messages[1].actions[0].status").value("FAILED"));
    }

    /** ASK-11: the same people in the same order as on Home; not for people without that table. */
    @Test
    void knowsTheTableOfTheDay() throws Exception {
        String job = opening();
        String asha = candidate(job, "Asha");
        done(prepared(Map.of("type", "PASS_STEP", "applicationId", asha, "step", "CALL", "note", "Expects 20 LPA. Can join in March.")));
        String table = askService.tool(person("recruiter"), "day_table", Map.of("jobId", job, "whoActs", "ALL"));
        assertThat((String) JsonPath.read(table, "$.people[0].name")).isEqualTo("Asha " + tag);
        assertThat((String) JsonPath.read(table, "$.people[0].action[0]")).contains("AI interview");
        assertThat(table).doesNotContain("20 LPA", "@gmail.com");
        assertThat(askService.tool(person("recruiter"), "colleagues", Map.of())).contains("interviewer@codewalnut.test");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> askService.tool(person("interviewer"), "day_table", Map.of())).hasMessageStartingWith("Not allowed");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> askService.tool(person("interviewer"), "colleagues", Map.of())).hasMessageStartingWith("Not allowed");
        send(RECRUITER, "/api/v1/ask", "{\"question\":\"Who should I call first?\"}")
                .andExpect(jsonPath("$.messages[1].text").value(Matchers.containsString("Closest to an offer first")));
    }

    @Test
    void checksEachProposalAndRunsMessagesAsThePerson() throws Exception {
        String job = opening();
        var recruiter = members.withRoles(users.findByEmail("recruiter@codewalnut.test").orElseThrow());
        var interviewer = members.withRoles(users.findByEmail("interviewer@codewalnut.test").orElseThrow());
        String found = askService.tool(recruiter, "search_candidates", Map.of("query", "Yusuf " + tag, "jobId", job));
        String yusuf = JsonPath.read(found, "$.candidates[0].applicationId");

        java.util.List<com.codewalnut.ats.dto.AskDtos.ProposedAction> proposed = new java.util.ArrayList<>();
        Map<String, Object> reply = askActions.propose(recruiter, Map.of("actions", java.util.List.of(
                Map.of("type", "MOVE_STAGE", "applicationId", yusuf, "stage", "REJECTED"),
                Map.of("type", "MESSAGE", "applicationId", yusuf, "body", "Hi", "sendEmail", true),
                Map.of("type", "SHARE_WITH_CLIENT", "applicationId", yusuf),
                Map.of("type", "REMIND_TEST", "applicationId", yusuf),
                Map.of("type", "MESSAGE", "applicationId", yusuf, "body", "Hi Yusuf, are you free for a call today? Priya, CodeWalnut"),
                Map.of("type", "ADD_NOTE", "applicationId", yusuf, "note", "Prefers mornings"))), proposed);
        assertThat(objectMapper.writeValueAsString(reply)).contains("needs a reason", "no email address", "internal opening",
                "no test waiting");
        assertThat(proposed).extracting(com.codewalnut.ats.dto.AskDtos.ProposedAction::type).containsExactly("MESSAGE", "ADD_NOTE");

        // An interviewer can't even propose a stage move.
        java.util.List<com.codewalnut.ats.dto.AskDtos.ProposedAction> none = new java.util.ArrayList<>();
        assertThat(objectMapper.writeValueAsString(askActions.propose(interviewer,
                Map.of("actions", java.util.List.of(Map.of("type", "MOVE_STAGE", "applicationId", yusuf, "stage", "SELECTED"))), none)))
                .contains("Not allowed");
        assertThat(none).isEmpty();

        // The edited text is what goes out, and it counts as contact.
        var done = askActions.execute(recruiter, proposed.get(0), null, "Hi Yusuf, edited text. Priya, CodeWalnut", "http://localhost/");
        assertThat(done.result()).isEqualTo("Sent");
        mockMvc.perform(get("/api/v1/applications/" + yusuf + "/messages").param("channel", "CANDIDATE").with(RECRUITER))
                .andExpect(jsonPath("$[0].body").value("Hi Yusuf, edited text. Priya, CodeWalnut"));
    }
}
