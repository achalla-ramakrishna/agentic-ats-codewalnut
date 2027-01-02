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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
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

/** PIPE-65, PIPE-66, PIPE-67: the progress of the day, what comes next and the tracker. Every test has a company of its own, so its day holds nothing else. Fake people only. */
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
        ok(recruiter, put("/api/v1/applications/" + app + "/steps/" + step), "{\"status\":\"" + how + "\",\"note\":\"Not for this role\"}");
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
        jdbc.update("UPDATE assessment_invite SET assessment_id = UUID_TO_BIN(?), status = 'SUBMITTED', submitted_at = UTC_TIMESTAMP(6) - INTERVAL ? DAY, "
                + "evaluation = 'DONE', ai_score = ? WHERE id = UUID_TO_BIN(?)", aiInterview, daysAgo, score, JsonPath.<String>read(sent, "$.sent[0]"));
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

    @SuppressWarnings("unchecked")
    private List<String> next(String list, String name) throws Exception {
        return (List<String>) person(day(), list, name).get("next");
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
                .containsEntry("outcome", null).containsEntry("feedback", null).containsEntry("note", null);
        joined(call, "Asha K (14 min), Day Admin (16 min)");
        assertThat(what(person(day(), "waiting", "Asha")).getFirst()).endsWith(", joined by Asha K (14 min), Day Admin (16 min)");

        mark(app, "CALL", "PASSED");
        day = day();
        assertThat(names(day, "waiting")).isEmpty();
        assertThat(person(day, "others", "Asha")).containsEntry("outcome", "Passed").containsEntry("step", "CALL");
        assertThat(number(day, "calls")).isEqualTo(1);
    }

    /** Whoever held a longer interview may fill in its form too; for everybody it is one answer. A no still needs the team's decision. */
    @Test
    void aLongerInterviewHasItsFormToo() throws Exception {
        String app = candidate("Ravi");
        String interview = held(app, "IN_PERSON", "recruiter");
        assertThat(person(day(), "waiting", "Ravi")).containsEntry("feedback", "/interviews/" + interview + "/feedback")
                .containsEntry("step", "IN_PERSON");
        assertThat(person(ok(admin, get(PROGRESS), null), "waiting", "Ravi")).containsEntry("feedback", null).containsEntry("step", "IN_PERSON");

        answer(interview, "NO");
        assertThat(person(day(), "waiting", "Ravi")).containsEntry("outcome", "Not accepted").containsEntry("feedback", null);
        ok(recruiter, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Not enough depth\"}");
        String day = day();
        assertThat(names(day, "waiting")).isEmpty();
        assertThat(person(day, "others", "Ravi")).containsEntry("outcome", "Rejected").containsEntry("step", null);
        assertThat(note(person(day, "others", "Ravi"))).containsEntry("text", "Not enough depth").containsEntry("by", "recruiter@" + domain);
        assertThat(number(day, "rejected")).isEqualTo(1);

        String good = candidate("Meena");
        answer(held(good, "IN_PERSON", "recruiter"), "YES");
        assertThat(person(day(), "others", "Meena")).containsEntry("outcome", "Accepted");
    }

    /** Google saw nobody in the call: it isn't counted, and what it needs is a new time. */
    @Test
    void aCallNobodyJoinedNeedsANewTime() throws Exception {
        String app = candidate("Nila");
        String call = held(app, "SCREENING", "admin");
        joined(call, "Nobody joined the Google Meet");
        String day = day();
        assertThat(number(day, "calls")).isZero();
        assertThat(person(day, "waiting", "Nila")).containsEntry("outcome", "Nobody joined").containsEntry("step", "CALL");

        daysAgo(call, 2);
        assertThat(names(day(), "waiting")).containsExactly("Nila");
        held(app, "SCREENING", "admin");
        assertThat(what(person(day(), "waiting", "Nila"))).as("a new time replaces the one that didn't take place").singleElement().asString()
                .matches("15 min call at .*, with admin");
    }

    @Test
    void whatCameInTodayWaitsWithItsScoreUntilSomebodyDecides() throws Exception {
        String taken = candidate("Tara");
        tookAiInterview(taken, 52, 0);
        String good = candidate("Gita");
        tookAiInterview(good, 76, 0); // INT-60: 60 or more passes, so nobody has to decide
        String before = candidate("Before");
        tookAiInterview(before, 90, 8);
        String coded = candidate("Kabir");
        handedIn(coded);

        String day = day();
        assertThat(names(day, "waiting")).containsExactlyInAnyOrder("Tara", "Kabir");
        assertThat(person(day, "others", "Gita").get("next")).isEqualTo(List.of("You: send the coding assignment"));
        assertThat(number(day, "aiInterviews")).isEqualTo(2);
        assertThat(number(day, "assignmentsSent")).isEqualTo(1);
        assertThat(number(day, "handedIn")).isEqualTo(1);
        Map<String, Object> tara = person(day, "waiting", "Tara");
        assertThat(what(tara)).containsExactly("AI interview: 52 out of 100");
        assertThat(tara).containsEntry("step", "AI_INTERVIEW").containsEntry("feedback", null);
        Map<String, Object> kabir = person(day, "waiting", "Kabir");
        assertThat(what(kabir)).containsExactly("Coding assignment handed in");
        assertThat(kabir).containsEntry("step", "CODING");
        ok(recruiter, post("/api/v1/take-homes/code-reviews"), null);
        assertThat(what(person(day(), "others", "Kabir")).getFirst()).matches("Coding assignment handed in: coding score \\d+/\\d+");

        // The team took Tara a step further, so nobody has to say how the AI interview went.
        mark(taken, "CODING", "SKIPPED");
        mark(coded, "CODING", "NOT_PASSED");
        day = day();
        assertThat(names(day, "waiting")).isEmpty();
        assertThat(person(day, "others", "Kabir")).containsEntry("outcome", "Rejected");
    }

    /** PIPE-67: someone stays for a week until they have a status. Home names nobody twice: older ones are on its own lists. */
    @Test
    void peopleStayUntilSomebodyDecidesAndNobodyIsThereTwice() throws Exception {
        String asked = candidate("Omar");
        String own = candidate("Priya");
        String first = held(asked, "SCREENING", "admin");
        String second = held(own, "SCREENING", "recruiter");
        assertThat(names(day(), "waiting")).containsExactlyInAnyOrder("Omar", "Priya");
        assertThat(onHome("RESULTS")).isEmpty();
        assertThat(onHome("FEEDBACK")).isEmpty();

        daysAgo(first, 2);
        daysAgo(second, 2);
        String day = day();
        assertThat(names(day, "waiting")).containsExactlyInAnyOrder("Omar", "Priya");
        assertThat(what(person(day, "waiting", "Omar"))).singleElement().asString().matches("15 min call on \\d{1,2} \\w{3} at .*");
        assertThat(number(day, "calls")).as("the numbers are today's").isZero();
        assertThat(onHome("RESULTS")).isEmpty();
        assertThat(onHome("FEEDBACK")).isEmpty();
        mark(asked, "CALL", "PASSED");
        assertThat(person(day(), "others", "Omar")).containsEntry("outcome", "Passed");
        jdbc.update("UPDATE hiring_step_mark SET marked_at = marked_at - INTERVAL 1 DAY WHERE application_id = UUID_TO_BIN(?)", asked);
        day = day();
        assertThat(names(day, "waiting")).as("answered yesterday").containsExactly("Priya");
        assertThat(names(day, "others")).isEmpty();
        assertThat(labels(person(day, "closest", "Omar"))).as("PIPE-73: and the next step is still to do").containsExactly("Send AI interview");

        daysAgo(second, 7);
        day = day();
        assertThat(names(day, "waiting")).isEmpty();
        assertThat(onHome("FEEDBACK")).containsExactly("Priya");
    }

    /** PIPE-67: work handed in lately waits here and not also among who to contact first; someone who is out doesn't wait. */
    @Test
    void workOfTheLastDaysWaitsHereOnly() throws Exception {
        String app = candidate("Kabir");
        handedIn(app);
        String takeHome = "UPDATE take_home SET submitted_at = submitted_at - INTERVAL ? DAY, sent_at = sent_at - INTERVAL ? DAY WHERE application_id = UUID_TO_BIN(?)";
        jdbc.update(takeHome, 3, 3, app);
        String day = day();
        assertThat(what(person(day, "waiting", "Kabir")).getFirst()).matches("Coding assignment handed in on \\d{1,2} \\w{3}");
        assertThat(number(day, "handedIn")).isZero();
        assertThat(closest()).isEmpty();
        jdbc.update(takeHome, 5, 5, app);
        assertThat(names(day(), "waiting")).isEmpty();
        assertThat(closest()).containsExactly("Kabir");

        String taken = candidate("Tara");
        tookAiInterview(taken, 52, 2);
        assertThat(what(person(day(), "waiting", "Tara")).getFirst()).matches("AI interview on \\d{1,2} \\w{3}: 52 out of 100");
        assertThat(closest()).doesNotContain("Tara");
        ok(recruiter, patch("/api/v1/applications/" + taken + "/stage"), "{\"stage\":\"ON_HOLD\"}");
        assertThat(names(day(), "waiting")).isEmpty();
        assertThat(person(day(), "others", "Tara")).containsEntry("outcome", "Talent pool").containsEntry("step", null);
    }

    /** PIPE-67: the last note a person wrote, not the emails and recaps the app keeps by itself. */
    @Test
    void theLastNoteIsInTheRow() throws Exception {
        String app = candidate("Asha");
        held(app, "SCREENING", "admin");
        ok(recruiter, post("/api/v1/applications/" + app + "/notes"), "{\"text\":\"Clear and keen\",\"step\":\"CALL\"}");
        ok(recruiter, post("/api/v1/applications/" + app + "/notes"), "{\"text\":\"🎥 Meeting recap (Call with Asha): Four years of Java\"}");
        assertThat(note(person(day(), "waiting", "Asha"))).containsEntry("text", "Clear and keen").containsEntry("by", "recruiter@" + domain);
        // INT-55: neither is what the calendar check wrote when it put a meeting right.
        ok(recruiter, post("/api/v1/applications/" + app + "/notes"), "{\"text\":\"The meeting on Mon 28 Dec, 3:00 PM is the 15 min call, not the in person interview.\"}");
        assertThat(note(person(day(), "waiting", "Asha"))).containsEntry("text", "Clear and keen");
        ok(admin, put("/api/v1/applications/" + app + "/steps/CALL"), "{\"status\":\"PASSED\",\"note\":\"Strong in SQL\"}");
        assertThat(note(person(day(), "others", "Asha"))).containsEntry("text", "Strong in SQL").containsEntry("by", "admin@" + domain);
    }

    /** PIPE-69: a status in words with a colour, the phone, and when they can start, never with an amount of pay. */
    @Test
    void everyRowSaysHowTheyStandAndWhenTheyCanStart() throws Exception {
        String app = candidate("Asha");
        held(app, "SCREENING", "admin");
        Map<String, Object> asha = person(day(), "waiting", "Asha");
        assertThat(asha).containsEntry("status", "15 min call done").containsEntry("tone", "WAIT").containsEntry("starts", null);
        jdbc.update("UPDATE candidate c JOIN application a ON a.candidate_id = c.id SET c.phone = '+919000000001' WHERE a.id = UUID_TO_BIN(?)", app);
        assertThat(person(day(), "waiting", "Asha")).containsEntry("phone", "+919000000001");

        ok(recruiter, put("/api/v1/applications/" + app + "/joining"), "{\"noticePeriod\":\"30 days. Wants 20 LPA\",\"expectedPay\":\"20 LPA\"}");
        assertThat(person(day(), "waiting", "Asha")).containsEntry("starts", "Notice period: 30 days");
        ok(recruiter, put("/api/v1/applications/" + app + "/joining"), "{\"availableFrom\":\"Immediately\",\"noticePeriod\":\"None\"}");
        assertThat(person(day(), "waiting", "Asha")).containsEntry("starts", "Can start: Immediately");

        mark(app, "CALL", "NOT_PASSED");
        assertThat(person(day(), "others", "Asha")).containsEntry("status", "Rejected").containsEntry("tone", "STOP");
        ok(recruiter, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"SOURCED\"}");
        mark(app, "CALL", "PASSED");
        assertThat(person(day(), "others", "Asha")).containsEntry("status", "Ready for the AI interview").containsEntry("tone", "GOOD");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> glance(String list, String name) throws Exception {
        return (Map<String, Object>) person(day(), list, name).get("glance");
    }

    /** Each hiring step of the glance as "CALL DONE done on 31 Dec". */
    @SuppressWarnings("unchecked")
    private static List<String> steps(Map<String, Object> glance) {
        return ((List<Map<String, String>>) glance.get("steps")).stream().map(s -> s.get("step") + " " + s.get("state") + " " + s.get("text")).toList();
    }

    /** PIPE-74: every hiring step with its score, why they suit the opening, what to know before deciding, and how soon they can join. */
    @Test
    void theNotesSayWhatADecisionNeeds() throws Exception {
        String app = candidate("Asha");
        String today = date(Instant.now());
        held(app, "SCREENING", "admin");
        assertThat(steps(glance("waiting", "Asha"))).containsExactly("AI_INTERVIEW NEXT not sent", "CODING NEXT not sent", "CALL DONE done on " + today,
                "IN_PERSON NEXT not yet", "HR NEXT not yet");
        assertThat(glance("waiting", "Asha")).containsEntry("background", null).containsEntry("fits", List.of()).containsEntry("risks", List.of()).containsEntry("joins", null);

        tookAiInterview(app, 45, 0);
        handedIn(app);
        ok(recruiter, put("/api/v1/applications/" + app + "/joining"), "{\"noticePeriod\":\"90 days\",\"otherOffers\":\"One from Acme. They offered 20 LPA\"}");
        jdbc.update("""
                INSERT INTO candidate_insight (id, application_id, status, data, created_at, updated_at, company_id)
                SELECT UUID_TO_BIN(UUID()), id, 'DONE', ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), company_id FROM application WHERE id = UUID_TO_BIN(?)""",
                "{\"currentRole\":\"Developer, Acme\",\"location\":\"Pune\",\"experienceMonths\":60,\"strengths\":[\"Kafka in production.\",\"Mentored two juniors\",\"A third one\"],"
                        + "\"gaps\":[\"MongoDB modelling: not evident in résumé\"]}", app);
        ok(recruiter, post("/api/v1/take-homes/code-reviews"), null);
        Map<String, Object> asha = glance("waiting", "Asha");
        assertThat(steps(asha)).contains("AI_INTERVIEW DONE 45 of 100", "CODING DONE 78 of 100");
        assertThat(asha).containsEntry("background", "5 years · Developer, Acme · Pune").containsEntry("fits", List.of("Kafka in production", "Mentored two juniors"));
        assertThat(asha.get("risks").toString()).contains("AI interview below 60").contains("Can't join within two months").contains("Other offers: One from Acme").doesNotContain("20 LPA").doesNotContain("Code below");
        assertThat(asha.get("joins").toString()).startsWith("90 days of notice, about ");
        assertThat((Integer) asha.get("best")).as("PIPE-75: no match known, 78 for the code, too long a notice").isEqualTo(20);
        ok(recruiter, put("/api/v1/applications/" + app + "/joining"), "{\"noticePeriod\":\"15 days\"}");
        assertThat(glance("waiting", "Asha")).containsEntry("risks", List.of("AI interview below 60", "Not on the résumé: MongoDB modelling")).containsEntry("best", 35);

        String interview = held(app, "IN_PERSON", "dhruv");
        assertThat(steps(glance("waiting", "Asha"))).contains("IN_PERSON NOW done on " + today + " with Dhruv, no result yet");
        joined(interview, "Nobody joined the Google Meet");
        assertThat(steps(glance("waiting", "Asha"))).contains("IN_PERSON NOW nobody joined on " + today);
        mark(app, "AI_INTERVIEW", "SKIPPED");
        mark(app, "CODING", "PASSED");
        mark(app, "IN_PERSON", "NOT_PASSED");
        assertThat(steps(glance("others", "Asha"))).contains("AI_INTERVIEW SKIPPED 45 of 100, skipped", "CODING DONE 78 of 100, passed", "IN_PERSON FAILED failed");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> anywhere(String name) throws Exception {
        return ((List<Map<String, Object>>) JsonPath.read(day(), "$..people[?(@.name=='" + name + "')].glance")).getFirst();
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> links(String name) throws Exception {
        Map<String, String> links = new java.util.HashMap<>();
        ((List<Map<String, String>>) anywhere(name).get("steps")).forEach(s -> links.put(s.get("step"), s.get("link")));
        return links;
    }

    private String id(String sql, String app) {
        return jdbc.queryForObject(sql, String.class, app);
    }

    private void resume(String app, String kind, String file) {
        jdbc.update("""
                INSERT INTO candidate_document (id, candidate_id, kind, file_name, content_type, size_bytes, data, uploaded_by, uploaded_at, company_id)
                SELECT UUID_TO_BIN(UUID()), candidate_id, ?, ?, 'application/pdf', 4, 'test', 'test', UTC_TIMESTAMP(6), company_id FROM application WHERE id = UUID_TO_BIN(?)""",
                kind, file, app);
    }

    /** PIPE-78: each step leads to everything about it, and the résumé opens from the row; where there is nothing yet there is no link. */
    @Test
    @SuppressWarnings("unchecked")
    void everyStepAndTheResumeCanBeOpenedFromTheRow() throws Exception {
        String app = candidate("Asha");
        String call = held(app, "SCREENING", "admin");
        assertThat(links("Asha")).containsEntry("CALL", "/interviews/" + call + "/feedback").containsEntry("AI_INTERVIEW", null).containsEntry("CODING", null)
                .containsEntry("IN_PERSON", null).containsEntry("HR", null);
        assertThat(anywhere("Asha")).containsEntry("resume", null);

        tookAiInterview(app, 72, 0);
        handedIn(app);
        String ai = id("SELECT BIN_TO_UUID(id) FROM assessment_invite WHERE application_id = UUID_TO_BIN(?)", app);
        String code = id("SELECT BIN_TO_UUID(id) FROM take_home WHERE application_id = UUID_TO_BIN(?)", app);
        assertThat(links("Asha")).containsEntry("AI_INTERVIEW", "/ai-reviews/" + ai).as("no score yet: the work itself").containsEntry("CODING", "https://github.com/asha/work");
        ok(recruiter, post("/api/v1/take-homes/code-reviews"), null);
        assertThat(links("Asha")).containsEntry("CODING", "/api/v1/take-homes/" + code + "/score-sheet.pdf");

        resume(app, "GENERATED_RESUME", "ATS Generated - Asha.pdf");
        assertThat((Map<String, Object>) anywhere("Asha").get("resume")).containsEntry("made", true);
        resume(app, "ORIGINAL_RESUME", "asha.pdf");
        resume(app, "PAN", "pan.pdf");
        Map<String, Object> own = (Map<String, Object>) anywhere("Asha").get("resume");
        assertThat(own).containsEntry("made", false).containsEntry("id", id("SELECT BIN_TO_UUID(d.id) FROM candidate_document d JOIN application a ON a.candidate_id = d.candidate_id "
                + "WHERE a.id = UUID_TO_BIN(?) AND d.kind = 'ORIGINAL_RESUME'", app));

        // Pay isn't in the row: it is asked for on its own, by whoever may see it, and logged (CAND-13).
        ok(recruiter, put("/api/v1/applications/" + app + "/joining"), "{\"currentPay\":\"14 LPA\",\"expectedPay\":\"20 LPA\"}");
        assertThat(day()).doesNotContain("14 LPA").doesNotContain("20 LPA");
    }

    /** PIPE-69: whoever has something to do or a meeting ahead is in the table too, for a week, until they are out. */
    @Test
    void whoIsUnderWayIsThereToo() throws Exception {
        String sent = candidate("Omar");
        Instant threeDaysAgo = Instant.now().minus(Duration.ofDays(3));
        ok(recruiter, post("/api/v1/take-homes/recorded"), "{\"template\":\"GREENFIELD\",\"assignments\":[{\"applicationId\":\"" + sent + "\",\"sentAt\":\"" + threeDaysAgo + "\"}]}");
        String booked = candidate("Meena");
        String interview = held(booked, "IN_PERSON", "recruiter");
        jdbc.update("UPDATE interview SET start_at = start_at + INTERVAL 3 DAY, end_at = end_at + INTERVAL 3 DAY WHERE id = UUID_TO_BIN(?)", interview);
        candidate("Quiet");

        String day = day();
        assertThat(names(day, "waiting")).isEmpty();
        assertThat(names(day, "others")).as("who has a meeting comes first").containsExactly("Meena", "Omar");
        Map<String, Object> meena = person(day, "others", "Meena");
        assertThat(meena).containsEntry("tone", "DATE").containsEntry("step", "IN_PERSON").containsEntry("outcome", null);
        assertThat((String) meena.get("status")).matches("In person interview on \\d{1,2} \\w{3}, \\d{1,2}:\\d{2} [AP]M");
        assertThat(person(day, "others", "Omar")).as("sent before anybody called them").containsEntry("status", "Coding assignment sent")
                .containsEntry("tone", "WORK").containsEntry("step", "AI_INTERVIEW");
        assertThat(what(person(day, "others", "Omar"))).isEmpty();

        jdbc.update("UPDATE take_home SET sent_at = sent_at - INTERVAL 5 DAY WHERE application_id = UUID_TO_BIN(?)", sent);
        jdbc.update("UPDATE interview SET start_at = start_at + INTERVAL 7 DAY, end_at = end_at + INTERVAL 7 DAY WHERE id = UUID_TO_BIN(?)", interview);
        assertThat(names(day(), "others")).isEmpty();
        jdbc.update("UPDATE take_home SET sent_at = sent_at + INTERVAL 5 DAY WHERE application_id = UUID_TO_BIN(?)", sent);
        ok(recruiter, patch("/api/v1/applications/" + sent + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Position closed\"}");
        assertThat(person(day(), "others", "Omar")).as("out today").containsEntry("status", "Rejected").containsEntry("tone", "STOP").containsEntry("step", null);
    }

    private List<String> closest() throws Exception {
        return JsonPath.read(ok(recruiter, get("/api/v1/home/start-of-day"), null), "$.closest.people[*].name");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> note(Map<String, Object> person) {
        return (Map<String, Object>) person.get("note");
    }

    private void daysAgo(String interview, int days) {
        jdbc.update("UPDATE interview SET start_at = start_at - INTERVAL ? DAY, end_at = end_at - INTERVAL ? DAY, created_at = created_at - INTERVAL ? DAY "
                + "WHERE id = UUID_TO_BIN(?)", days, days, days, interview);
    }

    /** PIPE-66: from the first call to the in person interview, every row says what comes next and who does it. */
    @Test
    void everybodyHasANextStep() throws Exception {
        String app = candidate("Asha");
        held(app, "SCREENING", "admin");
        assertThat(next("waiting", "Asha")).containsExactly("You decide: AI interview or reject");
        mark(app, "CALL", "PASSED");
        assertThat(next("others", "Asha")).containsExactly("You: send the AI interview");

        tookAiInterview(app, 52, 0);
        assertThat(next("waiting", "Asha")).containsExactly("You decide: coding assignment or reject");
        jdbc.update("UPDATE assessment_invite SET assigned_reviewer_email = ? WHERE application_id = UUID_TO_BIN(?)", "ravi@" + domain, app);
        assertThat(next("waiting", "Asha")).as("whoever looks at it may answer").containsExactly("You decide: coding assignment or reject");
        mark(app, "AI_INTERVIEW", "PASSED");
        assertThat(next("others", "Asha")).containsExactly("You: send the coding assignment");

        handedIn(app);
        assertThat(next("waiting", "Asha")).containsExactly("You decide: in person interview or reject");
        mark(app, "CODING", "PASSED");
        assertThat(next("others", "Asha")).containsExactly("You: book the in person interview");

        String interview = held(app, "IN_PERSON", "recruiter");
        assertThat(next("waiting", "Asha")).containsExactly("You decide: HR round or reject");
        joined(interview, "Nobody joined the Google Meet");
        assertThat(next("waiting", "Asha")).containsExactly("You: book a new time for the in person interview");
        mark(app, "IN_PERSON", "PASSED");
        assertThat(next("others", "Asha")).containsExactly("You: book the HR round");
        mark(app, "IN_PERSON", "NOT_PASSED");
        assertThat(next("others", "Asha")).as("nothing is left to decide").isEmpty();
        ok(recruiter, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"SELECTED_FOR_INTERVIEW\"}");
        mark(app, "IN_PERSON", "PASSED");
        mark(app, "HR", "PASSED");
        assertThat(next("others", "Asha")).containsExactly("You: make the offer");
        ok(recruiter, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Position closed\"}");
        assertThat(next("others", "Asha")).isEmpty();
    }

    /** PIPE-66: what the candidate still has to do is there too, also when the assignment went out from somebody's own mailbox. */
    @Test
    void whatTheCandidateHasToDoIsNamed() throws Exception {
        String app = candidate("Omar");
        held(app, "SCREENING", "admin");
        Instant sent = Instant.now().minus(Duration.ofDays(1));
        ok(recruiter, post("/api/v1/take-homes/recorded"), "{\"template\":\"GREENFIELD\",\"assignments\":[{\"applicationId\":\"" + app + "\",\"sentAt\":\"" + sent + "\"}]}");
        String emailed = "Candidate: hand in the coding assignment, emailed on " + date(sent);
        assertThat(next("waiting", "Omar")).containsExactly("You decide: AI interview or reject", emailed);
        mark(app, "CALL", "PASSED");
        ok(recruiter, post("/api/v1/ai-interviews/coffee-chats"), "{\"applicationIds\":[\"" + app + "\"],\"dueDays\":2,\"sendEmail\":false}");
        String ai = JsonPath.read(ok(recruiter, post("/api/v1/ai-interviews"), "{\"jobId\":\"" + job + "\",\"durationMinutes\":60}"), "$.interview.summary.id");
        jdbc.update("UPDATE assessment_invite SET assessment_id = UUID_TO_BIN(?) WHERE application_id = UUID_TO_BIN(?)", ai, app);
        assertThat(next("others", "Omar")).hasSize(2).last().isEqualTo(emailed);
        assertThat(next("others", "Omar").getFirst()).startsWith("Candidate: take the AI interview by ");
        jdbc.update("UPDATE assessment_invite SET due_at = UTC_TIMESTAMP(6) - INTERVAL 1 DAY WHERE application_id = UUID_TO_BIN(?)", app);
        assertThat(next("others", "Omar").getFirst()).isEqualTo("You: send the AI interview again, or reject. The link ended on " + date(sent));
        mark(app, "AI_INTERVIEW", "SKIPPED");
        assertThat(next("others", "Omar")).as("not sent a second time").containsExactly(emailed);
    }

    /** PIPE-66: code that can't be opened first needs an email, and then the candidate has to act. */
    @Test
    void closedCodeWaitsForTheCandidateOnceSomebodyWrote() throws Exception {
        String app = candidate("Kabir");
        handedIn(app);
        ok(recruiter, post("/api/v1/take-homes/code-reviews"), null);
        jdbc.update("UPDATE code_review c JOIN take_home t ON t.id = c.take_home_id SET c.status = 'BLOCKED', c.sheet_json = NULL WHERE t.application_id = UUID_TO_BIN(?)", app);
        assertThat(next("waiting", "Kabir")).containsExactly("You: ask the candidate to make the code public");
        ok(recruiter, post("/api/v1/applications/" + app + "/contacts"), "{\"how\":\"EMAIL\",\"note\":\"Asked for access\"}");
        assertThat(next("waiting", "Kabir")).containsExactly("Candidate: make the code public. Last emailed on " + date(Instant.now()));
    }

    private void longAgo(String app) {
        int days = 9;
        jdbc.update("UPDATE application_event SET created_at = created_at - INTERVAL ? DAY WHERE application_id = UUID_TO_BIN(?)", days, app);
        jdbc.update("UPDATE hiring_step_mark SET marked_at = marked_at - INTERVAL ? DAY WHERE application_id = UUID_TO_BIN(?)", days, app);
        jdbc.update("UPDATE take_home SET sent_at = sent_at - INTERVAL ? DAY, submitted_at = submitted_at - INTERVAL ? DAY WHERE application_id = UUID_TO_BIN(?)", days, days, app);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> actions(Map<String, Object> person) {
        return (List<Map<String, Object>>) person.get("actions");
    }

    private static List<Object> labels(Map<String, Object> person) {
        return actions(person).stream().map(x -> x.get("label")).toList();
    }

    /** PIPE-72: whoever waits for us is in the table too, with what to press, whose turn it is and how far from an offer they are. */
    @Test
    void whoIsOnTheWayToAnOfferIsThereWithWhatToPress() throws Exception {
        String met = candidate("Meena");
        mark(met, "IN_PERSON", "PASSED");
        longAgo(met);
        String coded = candidate("Kabir");
        mark(coded, "AI_INTERVIEW", "PASSED");
        handedIn(coded);
        ok(recruiter, post("/api/v1/take-homes/code-reviews"), null);
        longAgo(coded);
        String called = candidate("Asha");
        mark(called, "CALL", "PASSED");
        longAgo(called);
        candidate("Newcomer");

        String day = day();
        assertThat(names(day, "waiting")).isEmpty();
        assertThat(names(day, "others")).isEmpty();
        assertThat(names(day, "closest")).containsExactlyInAnyOrder("Meena", "Kabir", "Asha");
        Map<String, Object> meena = person(day, "closest", "Meena");
        Map<String, Object> kabir = person(day, "closest", "Kabir");
        Map<String, Object> asha = person(day, "closest", "Asha");
        assertThat((Integer) meena.get("distance")).isLessThan((Integer) kabir.get("distance"));
        assertThat((Integer) kabir.get("distance")).isLessThan((Integer) asha.get("distance"));
        assertThat(meena).containsEntry("turn", "US").containsEntry("reject", false).containsEntry("jobId", job);
        assertThat(actions(meena)).singleElement().satisfies(x -> assertThat(x).containsEntry("label", "Book HR round").containsEntry("start", "HR").containsEntry("link", null));
        assertThat(what(meena)).first().isEqualTo("Passed the in person interview");
        // Nobody has spoken to them: that comes before a longer interview, however good the code is. Both tests are passed: nothing to decide.
        assertThat((List<String>) kabir.get("next")).containsExactly("You: arrange the 15 min call");
        assertThat(kabir).containsEntry("score", 78).containsEntry("reject", false);
        assertThat(actions(kabir)).singleElement().satisfies(x -> assertThat(x).containsEntry("label", "Arrange the call").containsEntry("start", "CALL"));
        assertThat(labels(asha)).containsExactly("Send AI interview");
    }

    /** PIPE-72: what the candidate has already isn't sent twice, and two things they still have to do are one reminder. */
    @Test
    void whatIsWithTheCandidateIsRemindedNotSentAgain() throws Exception {
        String app = candidate("Ravi");
        tookAiInterview(app, 48, 0);
        ok(recruiter, post("/api/v1/take-homes/recorded"), "{\"template\":\"GREENFIELD\",\"assignments\":[{\"applicationId\":\"" + app + "\",\"sentAt\":\""
                + Instant.now().minus(Duration.ofDays(1)) + "\"}]}");
        Map<String, Object> ravi = person(day(), "waiting", "Ravi");
        assertThat((List<String>) ravi.get("next")).first().isEqualTo("You decide: go on or reject");
        assertThat(ravi).containsEntry("turn", "US").containsEntry("reject", true);
        assertThat(labels(ravi)).containsExactly("Go on", "Remind");
        assertThat(actions(ravi).getLast()).containsEntry("link", "/candidates/" + app + "?tab=candidate&template=remind_coding");

        jdbc.update("UPDATE assessment_invite SET status = 'SENT', submitted_at = NULL, ai_score = NULL, due_at = UTC_TIMESTAMP(6) + INTERVAL 1 DAY "
                + "WHERE application_id = UUID_TO_BIN(?)", app);
        ravi = person(day(), "others", "Ravi");
        assertThat(ravi).containsEntry("turn", "CANDIDATE").containsEntry("reject", false);
        assertThat(actions(ravi)).singleElement().satisfies(x -> assertThat(x).containsEntry("label", "Remind")
                .containsEntry("link", "/candidates/" + app + "?tab=candidate&template=remind_both"));
    }

    /** PIPE-72: nobody drops off Home because the result of the interview was never written down, also not when a rejection was suggested before it. */
    @Test
    void anInterviewWithoutAResultStaysUntilSomebodySaysHowItWent() throws Exception {
        String app = candidate("Isha");
        daysAgo(held(app, "IN_PERSON", "admin"), 20);
        jdbc.update("INSERT INTO autopilot_action (id, job_id, application_id, kind, status, created_at, company_id) SELECT UUID_TO_BIN(UUID()), job_id, id, "
                + "'REJECT', 'PROPOSED', UTC_TIMESTAMP(6) - INTERVAL 25 DAY, company_id FROM application WHERE id = UUID_TO_BIN(?)", app);
        assertThat(names(day(), "closest")).containsExactly("Isha");
        Map<String, Object> isha = person(day(), "closest", "Isha");
        assertThat(isha).containsEntry("status", "In person interview done").containsEntry("step", "IN_PERSON").containsEntry("turn", "US");
        assertThat(what(isha)).singleElement().asString().matches("In person interview on \\d{1,2} [A-Z][a-z]+, no result yet");
        assertThat(next("closest", "Isha")).containsExactly("You decide: HR round or reject");
        mark(app, "IN_PERSON", "NOT_PASSED");
        assertThat(names(day(), "closest")).isEmpty();
    }

    /** PIPE-72: whoever was asked for free times doesn't drop out of the table while we wait for them. */
    @Test
    void whoWasAskedForFreeTimesStays() throws Exception {
        String app = candidate("Nila");
        mark(app, "AI_INTERVIEW", "PASSED");
        handedIn(app);
        longAgo(app);
        assertThat((List<String>) person(day(), "closest", "Nila").get("next")).containsExactly("You decide: 15 min call or reject");
        askedForTimes(app, "SCREENING");
        Map<String, Object> nila = person(day(), "closest", "Nila");
        assertThat(nila).containsEntry("turn", "CANDIDATE");
        assertThat((List<String>) nila.get("next")).containsExactly("Candidate: send free times for the 15 min call");
        assertThat(what(nila)).first().asString().startsWith("Asked for free times for the 15 min call on ");
    }

    private void askedForTimes(String app, String round) {
        jdbc.update("INSERT INTO interview_request (id, application_id, token, interviewers, duration_minutes, title, status, interview_round, created_by, created_at, "
                + "updated_at, company_id) SELECT UUID_TO_BIN(UUID()), id, ?, ?, 15, 'Interview', 'WAITING', ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), company_id "
                + "FROM application WHERE id = UUID_TO_BIN(?)", UUID.randomUUID().toString(), "admin@" + domain, round, "recruiter@" + domain, app);
    }

    /** PIPE-73: whatever else is known about them, nobody who was asked for a call is said to need one. */
    @Test
    void whoWasAskedForACallIsNotAskedAgain() throws Exception {
        String scored = candidate("Lata");
        handedIn(scored);
        tookAiInterview(scored, 54, 1);
        String closed = candidate("Kabir");
        handedIn(closed);
        ok(recruiter, post("/api/v1/take-homes/code-reviews"), null);
        jdbc.update("UPDATE code_review c JOIN take_home t ON t.id = c.take_home_id SET c.status = 'BLOCKED', c.sheet_json = NULL WHERE t.application_id = UUID_TO_BIN(?)", closed);
        assertThat(next("waiting", "Lata")).containsExactly("You decide: 15 min call or reject");
        askedForTimes(scored, "SCREENING");
        askedForTimes(closed, "SCREENING");

        String day = day();
        for (String name : List.of("Lata", "Kabir")) {
            Map<String, Object> asked = person(day, "waiting", name);
            assertThat((List<String>) asked.get("next")).as(name).containsExactly("Candidate: send free times for the 15 min call");
            assertThat(asked).containsEntry("turn", "CANDIDATE");
            assertThat(labels(asked)).containsExactly("Remind");
        }
        // The call was made by phone after all: what comes next is the interview, also on the days after.
        mark(scored, "CALL", "PASSED");
        assertThat((List<String>) person(day(), "others", "Lata").get("next")).containsExactly("You: book the in person interview");
        longAgo(scored);
        jdbc.update("UPDATE assessment_invite SET sent_at = sent_at - INTERVAL 10 DAY, submitted_at = submitted_at - INTERVAL 9 DAY WHERE application_id = UUID_TO_BIN(?)", scored);
        jdbc.update("UPDATE interview_request SET created_at = created_at - INTERVAL 9 DAY WHERE application_id = UUID_TO_BIN(?)", scored);
        ok(recruiter, post("/api/v1/take-homes/code-reviews"), null);
        assertThat((List<String>) person(day(), "closest", "Lata").get("next")).containsExactly("You: book the in person interview");
    }

    /** PIPE-73: whoever took the AI Coffee Chat and was asked for a call all the same has a call to book, also when their code can't be opened. */
    @Test
    void aCallAfterTheCoffeeChatIsBookedFirst() throws Exception {
        String app = candidate("Kabir");
        ok(recruiter, post("/api/v1/ai-interviews/coffee-chats"), "{\"applicationIds\":[\"" + app + "\"],\"dueDays\":2,\"sendEmail\":false}");
        jdbc.update("UPDATE assessment_invite SET status = 'SUBMITTED', submitted_at = UTC_TIMESTAMP(6), evaluation = 'DONE', ai_score = 61 "
                + "WHERE application_id = UUID_TO_BIN(?)", app);
        handedIn(app);
        ok(recruiter, post("/api/v1/take-homes/code-reviews"), null);
        jdbc.update("UPDATE code_review c JOIN take_home t ON t.id = c.take_home_id SET c.status = 'BLOCKED', c.sheet_json = NULL WHERE t.application_id = UUID_TO_BIN(?)", app);
        assertThat(next("waiting", "Kabir")).containsExactly("You: ask the candidate to make the code public");
        askedForTimes(app, "SCREENING");
        assertThat(next("waiting", "Kabir")).containsExactly("Candidate: send free times for the 15 min call");
        jdbc.update("UPDATE interview_request SET status = 'WINDOWS_GIVEN' WHERE application_id = UUID_TO_BIN(?)", app);
        Map<String, Object> kabir = person(day(), "waiting", "Kabir");
        assertThat((List<String>) kabir.get("next")).containsExactly("You: book the 15 min call, the candidate gave free times");
        assertThat(labels(kabir)).containsExactly("Pick a time");
    }

    /** PIPE-73: a step that was dealt with yesterday leaves the next one to do, up to the offer: nobody falls out of the table in between. */
    @Test
    void nobodyFallsOutOnceAStepIsDealtWith() throws Exception {
        String app = candidate("Meena");
        handedIn(app);
        for (String passed : List.of("AI_INTERVIEW", "CODING", "CALL")) {
            mark(app, passed, "PASSED");
        }
        jdbc.update("UPDATE take_home SET sent_at = sent_at - INTERVAL 9 DAY, submitted_at = submitted_at - INTERVAL 2 DAY WHERE application_id = UUID_TO_BIN(?)", app);
        Runnable yesterday = () -> {
            jdbc.update("UPDATE application_event SET created_at = created_at - INTERVAL 1 DAY WHERE application_id = UUID_TO_BIN(?)", app);
            jdbc.update("UPDATE hiring_step_mark SET marked_at = marked_at - INTERVAL 1 DAY WHERE application_id = UUID_TO_BIN(?)", app);
        };
        yesterday.run();
        Map<String, Object> meena = person(day(), "closest", "Meena");
        assertThat(labels(meena)).containsExactly("Book interview");
        assertThat(meena).containsEntry("passed", List.of("AI_INTERVIEW", "CODING", "CALL"));

        mark(app, "HR", "PASSED");
        assertThat(labels(person(day(), "others", "Meena"))).containsExactly("Open offers");
        yesterday.run();
        meena = person(day(), "closest", "Meena");
        assertThat((List<String>) meena.get("next")).containsExactly("You: make the offer");
        assertThat(meena).containsEntry("turn", "US").containsEntry("distance", 0);
    }

    /** PIPE-73: a booked interview has its button too. */
    @Test
    void aBookedInterviewOpensFromTheRow() throws Exception {
        String app = candidate("Sara");
        String interview = held(app, "IN_PERSON", "recruiter");
        jdbc.update("UPDATE interview SET start_at = start_at + INTERVAL 1 DAY, end_at = end_at + INTERVAL 1 DAY WHERE id = UUID_TO_BIN(?)", interview);
        Map<String, Object> sara = person(day(), "others", "Sara");
        assertThat(sara).containsEntry("turn", "BOOKED");
        assertThat(actions(sara)).singleElement().satisfies(x -> assertThat(x).containsEntry("label", "Open interview")
                .containsEntry("link", "/interviews/" + interview + "/feedback"));
    }

    /** PIPE-72, PIPE-71: an unanswered email comes before everything else about them. */
    @Test
    void anUnansweredEmailIsTheFirstThingToDo() throws Exception {
        String app = candidate("Omar");
        held(app, "SCREENING", "admin");
        assertThat(person(day(), "waiting", "Omar")).containsEntry("asked", false);
        jdbc.update("INSERT INTO autopilot_action (id, job_id, application_id, kind, status, detail, created_at, company_id) SELECT UUID_TO_BIN(UUID()), job_id, id, "
                + "'ASKED', 'DONE', 'Asks for another time', UTC_TIMESTAMP(6), company_id FROM application WHERE id = UUID_TO_BIN(?)", app);
        Map<String, Object> omar = person(day(), "waiting", "Omar");
        assertThat(omar).containsEntry("asked", true);
        assertThat((List<String>) omar.get("next")).containsExactly("You: answer their email. Asks for another time", "You decide: AI interview or reject");
        assertThat(labels(omar)).containsExactly("Answer", "Send AI interview");
        assertThat(actions(omar).getFirst()).containsEntry("link", "/candidates/" + app + "?tab=candidate");
    }

    /** PIPE-67: what a candidate changed on their own page isn't the team's note. */
    @Test
    void theCandidatesOwnChangesAreNotTheTeamsNote() throws Exception {
        String app = candidate("Tara");
        held(app, "SCREENING", "admin");
        jdbc.update("INSERT INTO application_event (id, application_id, type, note, actor_email, created_at, company_id) SELECT UUID_TO_BIN(UUID()), a.id, 'NOTE', "
                + "'Candidate updated their profile: date of birth', c.email, UTC_TIMESTAMP(6), a.company_id FROM application a JOIN candidate c ON c.id = a.candidate_id "
                + "WHERE a.id = UUID_TO_BIN(?)", app);
        assertThat(person(day(), "waiting", "Tara")).containsEntry("note", null);
    }

    private static String date(Instant at) {
        return DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).format(at.atZone(ZoneId.of("Asia/Kolkata")));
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
