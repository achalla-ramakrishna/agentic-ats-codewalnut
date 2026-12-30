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
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** PIPE-65: the progress of the day. Every test has a company of its own, so its day holds nothing else. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class DayProgressFlowTest {

    private static final String PROGRESS = "/api/v1/home/progress";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final String domain = "day-" + tag + ".test";
    private final RequestPostProcessor admin = user("admin@" + domain);
    private final RequestPostProcessor recruiter = user("recruiter@" + domain);
    private String job;
    private String aiInterview;

    @BeforeEach
    void company() throws Exception {
        ok(user("admin@codewalnut.test"), post("/api/v1/platform/companies"), """
                {"name":"Day %s","slug":"day-%s","modules":["HIRE"],"domains":["%s"],"adminEmail":"admin@%s","adminName":"Day Admin"}"""
                .formatted(tag, tag, domain, domain));
        ok(admin, post("/api/v1/users"), "{\"email\":\"recruiter@" + domain + "\",\"roles\":[\"RECRUITER\"]}");
        job = JsonPath.read(ok(recruiter, post("/api/v1/jobs"), "{\"title\":\"Day " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
    }

    private String call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body, int expected) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var result = mockMvc.perform(request.with(who).with(csrf()));
        return (expected == 200 ? result.andExpect(status().is2xxSuccessful()) : result.andExpect(status().is(expected)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(who, request, body, 200);
    }

    private String candidate(String name) throws Exception {
        return JsonPath.read(ok(recruiter, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"" + name + "\",\"email\":\""
                + name.toLowerCase() + "." + tag + "@gmail.com\",\"stage\":\"SOURCED\"}"), "$.id");
    }

    /** A meeting of 15 minutes that ended just now, so it is today's at any time of the day. */
    private String held(String app, String round, String interviewer) throws Exception {
        return JsonPath.read(ok(recruiter, post("/api/v1/applications/" + app + "/interviews/log"), "{\"startAt\":\""
                + Instant.now().minus(Duration.ofMinutes(15)).minusMillis(50) + "\",\"durationMinutes\":15,\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\""
                + interviewer + "@" + domain + "\"],\"round\":\"" + round + "\"}"), "$.id");
    }

    private void joined(String interview, String who) {
        jdbc.update("UPDATE interview SET joined = ? WHERE id = UUID_TO_BIN(?)", who, interview);
    }

    private void mark(String app, String step, String how) throws Exception {
        ok(recruiter, put("/api/v1/applications/" + app + "/steps/" + step), "{\"status\":\"" + how + "\"}");
    }

    private void answer(String interview, String decision) throws Exception {
        ok(recruiter, put("/api/v1/interviews/" + interview + "/feedback"), "{\"attendance\":\"HELD\",\"ratings\":[{\"competency\":\"Communication\","
                + "\"rating\":3}],\"recommendation\":\"" + decision + "\",\"reason\":\"Clear and keen\"}");
    }

    private void tookAiInterview(String app, int score, int daysAgo) throws Exception {
        if (aiInterview == null) {
            aiInterview = JsonPath.read(ok(recruiter, post("/api/v1/ai-interviews"), "{\"jobId\":\"" + job + "\",\"durationMinutes\":60}"), "$.interview.summary.id");
        }
        String sent = ok(recruiter, post("/api/v1/ai-interviews/coffee-chats"), "{\"applicationIds\":[\"" + app + "\"],\"dueDays\":2,\"sendEmail\":false}");
        jdbc.update("UPDATE assessment_invite SET assessment_id = UUID_TO_BIN(?), status = 'SUBMITTED', submitted_at = ?, evaluation = 'DONE', ai_score = ? "
                + "WHERE id = UUID_TO_BIN(?)", aiInterview, Timestamp.from(Instant.now().minus(Duration.ofDays(daysAgo))), score, JsonPath.<String>read(sent, "$.sent[0]"));
    }

    /** Handed in by email just now, recorded, and read by the example reviewer: 78 of 100. */
    private void handedIn(String app) throws Exception {
        Instant now = Instant.now();
        ok(recruiter, post("/api/v1/take-homes/recorded"), "{\"template\":\"GREENFIELD\",\"assignments\":[{\"applicationId\":\"" + app + "\",\"sentAt\":\""
                + now.minusMillis(50) + "\",\"handedInAt\":\"" + now + "\",\"url\":\"https://github.com/asha/work\"}]}");
    }

    private String day() throws Exception {
        return ok(recruiter, get(PROGRESS), null);
    }

    private static List<String> names(String day, String list) {
        return JsonPath.read(day, "$." + list + ".people[*].name");
    }

    private static Map<String, Object> person(String day, String list, String name) {
        return JsonPath.<List<Map<String, Object>>>read(day, "$." + list + ".people[?(@.name=='" + name + "')]").getFirst();
    }

    @SuppressWarnings("unchecked")
    private static List<String> what(Map<String, Object> person) {
        return (List<String>) person.get("what");
    }

    private List<String> onHome(String kind) throws Exception {
        return JsonPath.read(ok(recruiter, get("/api/v1/home"), null), "$.groups[?(@.kind=='" + kind + "')].items[*].title");
    }

    private static int number(String day, String what) {
        return JsonPath.read(day, "$." + what);
    }

    @Test
    void aCallOfTodayWaitsUntilSomebodySaysHowItWent() throws Exception {
        String app = candidate("Asha");
        String call = held(app, "SCREENING", "admin");
        String day = day();
        assertThat((String) JsonPath.read(day, "$.day")).isEqualTo(LocalDate.now(ZoneId.of("Asia/Kolkata")).toString());
        assertThat(number(day, "calls")).isEqualTo(1);
        assertThat(number(day, "waiting.total")).isEqualTo(1);
        Map<String, Object> asha = person(day, "waiting", "Asha");
        assertThat(what(asha)).singleElement().asString().matches("15 min call at \\d{1,2}:\\d{2} [AP]M, with admin");
        assertThat(asha).containsEntry("applicationId", app).containsEntry("jobTitle", "Day " + tag).containsEntry("step", "CALL")
                .containsEntry("action", "Say how it went").containsEntry("outcome", null).containsEntry("link", null);
        joined(call, "Asha K (14 min), Day Admin (16 min)");
        assertThat(what(person(day(), "waiting", "Asha")).getFirst()).endsWith(", joined by Asha K (14 min), Day Admin (16 min)");

        mark(app, "CALL", "PASSED");
        day = day();
        assertThat(names(day, "waiting")).isEmpty();
        assertThat(person(day, "others", "Asha")).containsEntry("outcome", "Passed").containsEntry("action", null).containsEntry("step", null);
        assertThat(number(day, "calls")).isEqualTo(1);
    }

    /** Whoever held a longer interview fills in its form; for their colleagues it is one answer. A no still needs the team's decision. */
    @Test
    void aLongerInterviewIsAnsweredOnItsForm() throws Exception {
        String app = candidate("Ravi");
        String interview = held(app, "IN_PERSON", "recruiter");
        assertThat(person(day(), "waiting", "Ravi")).containsEntry("action", "Give feedback").containsEntry("link", "/interviews/" + interview + "/feedback")
                .containsEntry("step", null);
        assertThat(person(ok(admin, get(PROGRESS), null), "waiting", "Ravi")).containsEntry("action", "Say how it went").containsEntry("step", "IN_PERSON");

        answer(interview, "NO");
        assertThat(person(day(), "waiting", "Ravi")).containsEntry("outcome", "Not accepted").containsEntry("action", "Say how it went");
        ok(recruiter, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Not enough depth\"}");
        String day = day();
        assertThat(names(day, "waiting")).isEmpty();
        assertThat(person(day, "others", "Ravi")).containsEntry("outcome", "Rejected").containsEntry("action", null);
        assertThat(number(day, "rejected")).isEqualTo(1);

        String good = candidate("Meena");
        answer(held(good, "IN_PERSON", "recruiter"), "YES");
        assertThat(person(day(), "others", "Meena")).containsEntry("outcome", "Accepted");
    }

    /** Google saw nobody in the call: it isn't counted, and what it needs is a new time. */
    @Test
    void aCallNobodyJoinedNeedsANewTime() throws Exception {
        String app = candidate("Nila");
        joined(held(app, "SCREENING", "admin"), "Nobody joined the Google Meet");
        String day = day();
        assertThat(number(day, "calls")).isZero();
        assertThat(person(day, "waiting", "Nila")).containsEntry("outcome", "Nobody joined").containsEntry("action", "Open")
                .containsEntry("link", "/candidates/" + app).containsEntry("step", null);
    }

    @Test
    void whatCameInTodayWaitsWithItsScoreUntilSomebodyDecides() throws Exception {
        String taken = candidate("Tara");
        tookAiInterview(taken, 76, 0);
        String before = candidate("Before");
        tookAiInterview(before, 90, 1);
        String coded = candidate("Kabir");
        handedIn(coded);

        String day = day();
        assertThat(names(day, "waiting")).containsExactlyInAnyOrder("Tara", "Kabir");
        assertThat(number(day, "aiInterviews")).isEqualTo(1);
        assertThat(number(day, "assignmentsSent")).isEqualTo(1);
        assertThat(number(day, "handedIn")).isEqualTo(1);
        Map<String, Object> tara = person(day, "waiting", "Tara");
        assertThat(what(tara)).containsExactly("AI interview: 76 out of 100");
        assertThat(tara).containsEntry("step", "AI_INTERVIEW").containsEntry("action", "Say how it went");
        Map<String, Object> kabir = person(day, "waiting", "Kabir");
        assertThat(what(kabir)).containsExactly("Coding assignment handed in");
        assertThat(kabir).containsEntry("step", "CODING");
        ok(recruiter, post("/api/v1/take-homes/code-reviews"), null);
        assertThat(what(person(day(), "waiting", "Kabir")).getFirst()).matches("Coding assignment handed in: AI score \\d+/\\d+");

        // The team took Tara a step further, so nobody has to say how the AI interview went.
        mark(taken, "CODING", "SKIPPED");
        mark(coded, "CODING", "NOT_PASSED");
        day = day();
        assertThat(names(day, "waiting")).isEmpty();
        assertThat(person(day, "others", "Kabir")).containsEntry("outcome", "Not passed");
    }

    /** Home names nobody twice: today's are here, and what is left from another day is on Home's own lists. */
    @Test
    void onlyTodayAndNobodyTwice() throws Exception {
        String asked = candidate("Omar");
        String own = candidate("Priya");
        String first = held(asked, "SCREENING", "admin");
        String second = held(own, "SCREENING", "recruiter");
        assertThat(names(day(), "waiting")).containsExactlyInAnyOrder("Omar", "Priya");
        assertThat(onHome("RESULTS")).isEmpty();
        assertThat(onHome("FEEDBACK")).isEmpty();

        for (String interview : List.of(first, second)) {
            jdbc.update("UPDATE interview SET start_at = start_at - INTERVAL 1 DAY, end_at = end_at - INTERVAL 1 DAY WHERE id = UUID_TO_BIN(?)", interview);
        }
        String day = day();
        assertThat(names(day, "waiting")).isEmpty();
        assertThat(number(day, "calls")).isZero();
        assertThat(onHome("RESULTS")).containsExactly("Omar");
        assertThat(onHome("FEEDBACK")).containsExactly("Priya");
    }

    /** Only the people who start the steps: not hiring managers, interviewers, HR, Finance or reviewers. */
    @Test
    void onlyTheHiringTeamSeesIt() throws Exception {
        for (String who : List.of("hiring.manager", "interviewer", "people", "approver", "reviewer")) {
            call(user(who + "@codewalnut.test"), get(PROGRESS), null, 403);
        }
        ok(user("admin@codewalnut.test"), get(PROGRESS), null);
        ok(user("recruiter@codewalnut.test"), get(PROGRESS), null);
    }

    /** ADR-0035: another company's day has nobody from this one. */
    @Test
    void anotherCompanyHasItsOwnDay() throws Exception {
        String app = candidate("Zoya" + tag);
        held(app, "SCREENING", "admin");
        assertThat(day()).contains("Zoya" + tag);
        assertThat(ok(user("recruiter@codewalnut.test"), get(PROGRESS), null)).doesNotContain("Zoya" + tag, app);
    }
}
