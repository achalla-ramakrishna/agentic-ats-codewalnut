package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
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

/** CAND-13 "Will they join?". Every test has a company of its own. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class JoiningFlowTest {

    private static final String ALL = "{\"availableFrom\":\" 15 January \",\"noticePeriod\":\"30 days\",\"currentPay\":\"12 LPA\",\"expectedPay\":\"18 LPA\","
            + "\"otherOffers\":\"One, until Friday. They offered 17 LPA.\",\"goodToKnow\":\"Wants to work in Bengaluru\"}";

    private static final RequestPostProcessor OUR_RECRUITER = user("recruiter@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final String domain = "join-" + tag + ".test";
    private final RequestPostProcessor admin = user("admin@" + domain);
    private final RequestPostProcessor recruiter = user("recruiter@" + domain);
    private final RequestPostProcessor manager = user("manager@" + domain);
    private String job;
    private String app;

    @BeforeEach
    void company() throws Exception {
        company(tag, domain);
        for (String[] who : new String[][] {{"recruiter", "RECRUITER"}, {"manager", "HIRING_MANAGER"}, {"panel", "INTERVIEWER"}, {"people", "HR"}}) {
            ok(admin, post("/api/v1/users"), "{\"email\":\"" + who[0] + "@" + domain + "\",\"roles\":[\"" + who[1] + "\"]}");
        }
        job = job("Join " + tag);
        app = candidate(job);
    }

    private void company(String slug, String at) throws Exception {
        ok(user("admin@codewalnut.test"), post("/api/v1/platform/companies"), """
                {"name":"Join %s","slug":"join-%s","modules":["HIRE"],"domains":["%s"],"adminEmail":"admin@%s","adminName":"Join Admin"}"""
                .formatted(slug, slug, at, at));
    }

    private String job(String title) throws Exception {
        return JsonPath.read(ok(recruiter, post("/api/v1/jobs"), "{\"title\":\"" + title + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
    }

    private String candidate(String opening) throws Exception {
        return JsonPath.read(ok(recruiter, post("/api/v1/jobs/" + opening + "/applications"),
                "{\"name\":\"Tara Join\",\"email\":\"tara." + tag + "@gmail.com\",\"stage\":\"SOURCED\"}"), "$.id");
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

    private static String at(String application) {
        return "/api/v1/applications/" + application + "/joining";
    }

    private String shown(RequestPostProcessor who) throws Exception {
        return ok(who, get(at(app)), null);
    }

    private static <T> T read(String json, String path) {
        return JsonPath.read(json, "$." + path);
    }

    private void saidInAiInterview(String notice, String pay) throws Exception {
        String interview = read(ok(recruiter, post("/api/v1/ai-interviews"), "{\"jobId\":\"" + job + "\",\"durationMinutes\":60}"), "interview.summary.id");
        String sent = ok(recruiter, post("/api/v1/ai-interviews/coffee-chats"), "{\"applicationIds\":[\"" + app + "\"],\"dueDays\":2,\"sendEmail\":false}");
        jdbc.update("UPDATE assessment_invite SET assessment_id = UUID_TO_BIN(?), status = 'SUBMITTED', submitted_at = '2026-12-18 09:00:00', evaluation = 'DONE', "
                + "evaluation_json = ? WHERE id = UUID_TO_BIN(?)", interview,
                "{\"usesAi\":true,\"review\":{\"noticePeriod\":\"" + notice + "\",\"expectedSalary\":\"" + pay + "\"}}", JsonPath.<String>read(sent, "$.sent[0]"));
    }

    private int audited(String action) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action = ? AND details LIKE ?", Integer.class, action, "%" + app + "%");
    }

    @Test
    void whatTheTeamWroteIsKeptForThePersonInEveryOpening() throws Exception {
        String empty = shown(recruiter);
        for (String part : List.of("availableFrom", "noticePeriod", "currentPay", "expectedPay", "otherOffers", "goodToKnow", "savedAt")) {
            assertThat((Object) read(empty, part)).as(part).isNull();
        }
        assertThat(audited("JOINING_PAY_VIEWED")).as("no pay to see yet").isZero();

        ok(recruiter, put(at(app)), ALL);
        app = candidate(job("Join other " + tag)); // the same person in another opening
        String other = shown(admin);
        assertThat((String) read(other, "availableFrom.text")).isEqualTo("15 January");
        assertThat((Object) read(other, "availableFrom.from")).as("written by the team").isNull();
        assertThat((String) read(other, "currentPay.text")).isEqualTo("12 LPA");
        assertThat((String) read(other, "otherOffers.text")).isEqualTo("One, until Friday. They offered 17 LPA.");
        assertThat((String) read(other, "savedBy")).isEqualTo("recruiter@" + domain);
        assertThat(audited("JOINING_PAY_VIEWED")).isEqualTo(1);

        ok(recruiter, put(at(app)), "{\"noticePeriod\":\"Serving it\",\"currentPay\":\"  \"}");
        String changed = shown(recruiter);
        assertThat((String) read(changed, "noticePeriod.text")).isEqualTo("Serving it");
        assertThat((Object) read(changed, "currentPay")).isNull();
        assertThat(audited("JOINING_FACTS_SAVED")).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT details FROM audit_log WHERE action LIKE 'JOINING%' AND details LIKE ?", String.class, "%" + app + "%"))
                .as("pay stays out of the audit log").noneMatch(d -> d.contains("LPA"));
    }

    @Test
    void whatTheySaidElsewhereIsShownUntilSomebodyWritesItDown() throws Exception {
        jdbc.update("UPDATE application SET portal_profile = ? WHERE id = UUID_TO_BIN(?)", "{\"source\":\"Naukri\",\"noticePeriod\":\"3 Months\"}", app);
        assertThat((String) read(shown(recruiter), "noticePeriod.from")).isEqualTo("Naukri profile");

        saidInAiInterview("Not mentioned by the candidate", "20 LPA");
        String said = shown(recruiter);
        assertThat((String) read(said, "noticePeriod.text")).as("the AI heard nothing").isEqualTo("3 Months");
        assertThat((String) read(said, "expectedPay.text")).isEqualTo("20 LPA");
        assertThat((String) read(said, "expectedPay.from")).isEqualTo("AI interview");
        assertThat((String) read(said, "expectedPay.at")).startsWith("2026-12-18");

        LocalDate joins = LocalDate.now().plusDays(20);
        String hr = read(ok(recruiter, post("/api/v1/applications/" + app + "/interviews/log"), "{\"startAt\":\"" + Instant.now().minus(Duration.ofHours(1))
                + "\",\"durationMinutes\":30,\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\"people@" + domain + "\"],\"round\":\"HR\"}"), "id");
        ok(user("people@" + domain), put("/api/v1/interviews/" + hr + "/feedback"), "{\"attendance\":\"HELD\",\"ratings\":[{\"competency\":\"Communication\",\"rating\":3}],"
                + "\"recommendation\":\"YES\",\"reason\":\"Agreed\",\"hr\":{\"expectedPay\":\"19 LPA\",\"noticePeriod\":\"45 days\",\"canJoinOn\":\"" + joins + "\"}}");
        String after = shown(recruiter);
        assertThat((String) read(after, "expectedPay.text")).as("the HR round comes later").isEqualTo("19 LPA");
        assertThat((String) read(after, "noticePeriod.from")).isEqualTo("HR round");
        assertThat((String) read(after, "availableFrom.text")).isEqualTo(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).format(joins));

        ok(recruiter, put(at(app)), "{\"expectedPay\":\"18 LPA, agreed on the phone\"}");
        String written = shown(recruiter);
        assertThat((String) read(written, "expectedPay.text")).startsWith("18 LPA");
        assertThat((Object) read(written, "expectedPay.from")).isNull();
        assertThat((String) read(written, "noticePeriod.text")).as("a part nobody wrote down").isEqualTo("45 days");
    }

    @Test
    void salariesAreForThePeopleWhoHire() throws Exception {
        ok(recruiter, put(at(app)), ALL);
        String shown = shown(manager);
        assertThat((Boolean) read(shown, "seesPay")).isFalse();
        assertThat((String) read(shown, "noticePeriod.text")).isEqualTo("30 days");
        assertThat((Object) read(shown, "currentPay")).isNull();
        assertThat((Object) read(shown, "expectedPay")).isNull();
        assertThat((String) read(shown, "otherOffers.text")).startsWith("One, until Friday.").doesNotContain("17");
        assertThat(shown).doesNotContain("LPA");
        assertThat(audited("JOINING_PAY_VIEWED")).as("only the recruiter, who saved it").isEqualTo(1);
        call(manager, put(at(app)), ALL, 403);
        for (String who : List.of("panel", "people")) {
            call(user(who + "@" + domain), get(at(app)), null, 403);
            call(user(who + "@" + domain), put(at(app)), ALL, 403);
        }
    }

    /** The page behind the candidate's private link, without signing in. */
    private String page(MockHttpServletRequestBuilder request, String body, int expected) throws Exception {
        var result = mockMvc.perform((body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body)).with(csrf()));
        return result.andExpect(status().is(expected)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** Private links belong to CodeWalnut (ats.platform.home-company-id), so these candidates are its own. */
    private String ourCandidate(String title) throws Exception {
        String opening = JsonPath.read(ok(OUR_RECRUITER, post("/api/v1/jobs"), "{\"title\":\"" + title + " " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        return JsonPath.read(ok(OUR_RECRUITER, post("/api/v1/jobs/" + opening + "/applications"),
                "{\"name\":\"Tara Form\",\"email\":\"form." + tag + "@gmail.com\",\"stage\":\"SOURCED\"}"), "$.id");
    }

    private String askedForTimes(String application) throws Exception {
        ok(OUR_RECRUITER, post("/api/v1/interview-requests"), "{\"applicationIds\":[\"" + application + "\"],\"interviewerEmails\":[\"interviewer@codewalnut.test\"],"
                + "\"durationMinutes\":15,\"subject\":\"15 min call\",\"round\":\"SCREENING\"}");
        String link = JsonPath.<List<String>>read(ok(OUR_RECRUITER, get("/api/v1/interview-requests"), null), "$[?(@.applicationId=='" + application + "')].candidateLink").getFirst();
        return "/api/v1/public/interview-window/" + link.substring(link.lastIndexOf('/') + 1);
    }

    /** CAND-14: before the call the candidate says when they can join and what they expect, on the page where they give their free times. */
    @Test
    void theCandidateAnswersBeforeTheCall() throws Exception {
        String ours = ourCandidate("Form");
        String link = askedForTimes(ours);
        String asked = page(get(link), null, 200);
        assertThat((Boolean) read(asked, "asksJoining")).isTrue();
        assertThat((String) read(asked, "round")).isEqualTo("SCREENING");
        assertThat(page(post(link + "/joining"), "{\"availableFrom\":\"2027-02-01\",\"noticePeriod\":\"30 days\",\"otherOffers\":\"None\"}", 400)).contains("the salary you expect");

        String done = page(post(link + "/joining"), """
                {"availableFrom":"2027-02-01","noticePeriod":" 30 days ","currentPay":"12 LPA","expectedPay":"18 LPA","otherOffers":"None","goodToKnow":"Wants to work in Pune"}""", 200);
        assertThat((Boolean) read(done, "asksJoining")).isFalse();
        assertThat(done).as("the answers don't come back to the page").doesNotContain("LPA").doesNotContain("Pune");
        page(post(link + "/joining"), "{\"availableFrom\":\"2027-03-01\",\"noticePeriod\":\"0\",\"expectedPay\":\"1\",\"otherOffers\":\"No\"}", 400);

        String shown = ok(OUR_RECRUITER, get(at(ours)), null);
        assertThat((String) read(shown, "availableFrom.text")).isEqualTo("1 Feb 2027");
        assertThat((String) read(shown, "availableFrom.from")).isEqualTo("candidate's form");
        assertThat((String) read(shown, "noticePeriod.text")).isEqualTo("30 days");
        assertThat((String) read(shown, "currentPay.text")).isEqualTo("12 LPA");
        assertThat((String) read(shown, "expectedPay.text")).isEqualTo("18 LPA");
        assertThat((String) read(shown, "otherOffers.text")).isEqualTo("No other offers");
        assertThat((String) read(shown, "goodToKnow.text")).isEqualTo("Wants to work in Pune");
        assertThat(jdbc.queryForList("SELECT details FROM audit_log WHERE action LIKE 'JOINING%' AND details LIKE ?", String.class, "%" + ours + "%")).isNotEmpty().noneMatch(d -> d.contains("LPA"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action = 'JOINING_FACTS_ANSWERED' AND details LIKE ?", Integer.class, "%" + ours + "%")).isEqualTo(1);

        // The salaries are for the people who hire, wherever they came from, and the request itself never carries the answers.
        assertThat(ok(user("hiring.manager@codewalnut.test"), get(at(ours)), null)).contains("30 days").doesNotContain("LPA");
        call(user("interviewer@codewalnut.test"), get(at(ours)), null, 403);
        for (RequestPostProcessor who : List.of(OUR_RECRUITER, user("interviewer@codewalnut.test"))) {
            assertThat(ok(who, get("/api/v1/interview-requests"), null)).doesNotContain("Wants to work in Pune");
        }

        // What the hiring team writes down counts first.
        ok(OUR_RECRUITER, put(at(ours)), "{\"otherOffers\":\"One from Acme, until Friday\"}");
        assertThat((String) read(ok(OUR_RECRUITER, get(at(ours)), null), "otherOffers.text")).startsWith("One from Acme");
        assertThat((String) read(ok(OUR_RECRUITER, get(at(ours)), null), "noticePeriod.from")).isEqualTo("candidate's form");
    }

    /** CAND-14: once for each person, also when they are asked for times in another opening. */
    @Test
    void theCandidateIsAskedOnce() throws Exception {
        String ours = ourCandidate("Form");
        page(post(askedForTimes(ours) + "/joining"), "{\"availableFrom\":\"2027-02-01\",\"noticePeriod\":\"none\",\"expectedPay\":\"18 LPA\",\"otherOffers\":\"One, until Friday\"}", 200);
        String other = askedForTimes(ourCandidate("Form other"));
        assertThat((Boolean) read(page(get(other), null, 200), "asksJoining")).isFalse();
        assertThat((String) read(ok(OUR_RECRUITER, get(at(ours)), null), "noticePeriod.text")).isEqualTo("No notice period");
        page(post("/api/v1/public/interview-window/not-a-token/joining"), "{\"availableFrom\":\"2027-02-01\"}", 404);
    }

    @Test
    void anotherCompanyFindsNobody() throws Exception {
        String elsewhere = "els-" + tag + ".test";
        company("e" + tag, elsewhere);
        RequestPostProcessor stranger = user("admin@" + elsewhere);
        call(stranger, get(at(app)), null, 404);
        call(stranger, put(at(app)), ALL, 404);
        assertThat((Object) read(shown(recruiter), "noticePeriod")).isNull();
    }

    @Test
    void tooMuchTextIsRefused() throws Exception {
        call(recruiter, put(at(app)), "{\"noticePeriod\":\"" + "a".repeat(201) + "\"}", 400);
    }
}
