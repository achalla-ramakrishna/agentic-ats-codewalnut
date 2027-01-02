package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.MailClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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

/** PIPE-68: the daily updates by email. Every test has a company of its own. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class DailyUpdateFlowTest {

    private static final String UPDATES = "/api/v1/daily-updates";
    private static final String READERS = "/api/v1/daily-update-readers";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MailClient mail;
    @Autowired
    private ObjectMapper json;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final String domain = "upd-" + tag + ".test";
    private final RequestPostProcessor admin = user("admin@" + domain);
    private final RequestPostProcessor recruiter = user("recruiter@" + domain);
    private String job;

    @BeforeEach
    void company() throws Exception {
        company(tag, domain);
        ok(admin, post("/api/v1/users"), "{\"email\":\"recruiter@" + domain + "\",\"roles\":[\"RECRUITER\"]}");
        ok(admin, post("/api/v1/users"), "{\"email\":\"panel@" + domain + "\",\"roles\":[\"INTERVIEWER\"]}");
        String client = JsonPath.read(ok(admin, post("/api/v1/clients"), "{\"name\":\"Orchid" + tag + " Corporation\"}"), "$.id");
        job = JsonPath.read(ok(recruiter, post("/api/v1/jobs"), "{\"title\":\"Upd " + tag + "\",\"hiringType\":\"CLIENT_DEPLOYED\",\"clientId\":\"" + client + "\"}"), "$.id");
    }

    @AfterEach
    void mailWorksAgain() {
        ((FakeMailClient) mail).setFailing(false);
        ((FakeMailClient) mail).setConnected(true);
    }

    private void company(String slug, String at) throws Exception {
        ok(user("admin@codewalnut.test"), post("/api/v1/platform/companies"), """
                {"name":"Upd %s","slug":"upd-%s","modules":["HIRE"],"domains":["%s"],"adminEmail":"admin@%s","adminName":"Upd Admin"}"""
                .formatted(slug, slug, at, at));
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
                + name.toLowerCase() + "." + tag + "@gmail.com\",\"phone\":\"9" + Math.abs((name + tag).hashCode() % 900000000 + 1000000000) % 1000000000 + "\",\"stage\":\"SOURCED\"}"), "$.id");
    }

    private void called(String app) throws Exception {
        ok(recruiter, post("/api/v1/applications/" + app + "/interviews/log"), "{\"startAt\":\"" + Instant.now().minus(Duration.ofMinutes(15)).minusMillis(50)
                + "\",\"durationMinutes\":15,\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\"admin@" + domain + "\"],\"round\":\"SCREENING\"}");
    }

    private String colleague() throws Exception {
        return JsonPath.read(ok(admin, post(READERS), "{\"name\":\"Asha\",\"email\":\"admin@" + domain + "\",\"cc\":[],\"everyone\":true}"), "$.id");
    }

    private String agency(String name) throws Exception {
        return JsonPath.read(ok(admin, post(READERS), "{\"name\":\"" + name + "\",\"email\":\"" + name.toLowerCase() + "@agency-" + tag + ".test\",\"cc\":[\"Admin@" + domain
                + "\"],\"everyone\":false}"), "$.id");
    }

    private String sentBy(String agency, String app) throws Exception {
        return ok(recruiter, put(UPDATES + "/" + agency + "/candidates/" + app), null);
    }

    private Map<String, Object> update(String reader) throws Exception {
        return JsonPath.<List<Map<String, Object>>>read(ok(recruiter, get(UPDATES), null), "$.updates[?(@.recipient.id=='" + reader + "')]").getFirst();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> update) {
        return (List<Map<String, Object>>) update.get("rows");
    }

    private static List<Object> each(Map<String, Object> update, String what) {
        return rows(update).stream().map(r -> r.get(what)).toList();
    }

    /** The update as the page sends it back, with one row's part changed. */
    private String body(Map<String, Object> update, String app, String part, String value) throws Exception {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : rows(update)) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (String key : List.of("applicationId", "status", "next", "notes")) {
                row.put(key, r.get("applicationId").equals(app) && key.equals(part) ? value : r.get(key));
            }
            rows.add(row);
        }
        return json.writeValueAsString(Map.of("subject", update.get("subject"), "intro", update.get("intro"), "closing", update.get("closing"), "rows", rows));
    }

    private int save(String reader, String body) throws Exception {
        return JsonPath.read(ok(recruiter, put(UPDATES + "/" + reader), body), "$.revision");
    }

    private String send(String reader, int revision, int expected) throws Exception {
        return call(recruiter, post(UPDATES + "/" + reader + "/send"), "{\"revision\":" + revision + "}", expected);
    }

    private List<MailClient.Email> mails(String to) {
        return ((FakeMailClient) mail).sent().stream().filter(m -> m.to().equals(to)).toList();
    }

    private static String error(String body) {
        return JsonPath.read(body, "$.error");
    }

    @Test
    void aColleagueHearsAboutEveryoneOfTheDayAndWhatWasAddedIsKept() throws Exception {
        String asha = candidate("Tara");
        called(asha);
        ok(recruiter, post("/api/v1/applications/" + asha + "/notes"), "{\"text\":\"Clear and keen. Expects 20 LPA.\"}");
        candidate("Quiet"); // nothing happened to them today
        String reader = colleague();

        Map<String, Object> made = update(reader);
        assertThat(made).containsEntry("revision", 0).containsEntry("html", null);
        assertThat((String) made.get("subject")).matches("Hiring update \\| \\d{1,2} \\w+ \\d{4}");
        assertThat((String) made.get("intro")).startsWith("Today we held 1 call or interview, sent 0 coding assignments and got 0 back.");
        assertThat(each(made, "name")).containsExactly("Tara");
        assertThat(rows(made).getFirst()).containsEntry("status", "15 min call done").containsEntry("next", "Hiring team decides: AI interview or reject")
                .containsEntry("jobTitle", "Upd " + tag);
        assertThat((String) rows(made).getFirst().get("phone")).isNotBlank();
        assertThat((String) rows(made).getFirst().get("notes")).contains("Clear and keen").doesNotContain("20");
        assertThat(mails("admin@" + domain)).isEmpty();

        String notes = (String) rows(made).getFirst().get("notes");
        int first = save(reader, body(made, asha, "notes", notes + " Call her <b>tomorrow</b>."));
        Map<String, Object> saved = update(reader);
        assertThat((String) saved.get("html")).contains("Tara").contains("Call her &lt;b&gt;tomorrow&lt;/b&gt;.").doesNotContain("<b>");
        assertThat(saved).containsEntry("savedBy", "recruiter@" + domain).containsEntry("sentAt", null);
        int second = save(reader, body(saved, asha, "status", "On hold"));
        assertThat(second).isGreaterThan(first);
        assertThat(mails("admin@" + domain)).as("saving sends nothing").isEmpty();

        // What goes out is what was looked at, once.
        assertThat(error(send(reader, first, 409))).contains("Somebody changed this update");
        assertThat(mails("admin@" + domain)).isEmpty();
        String sent = send(reader, second, 200);
        assertThat((String) JsonPath.read(sent, "$.sentBy")).isEqualTo("recruiter@" + domain);
        assertThat(mails("admin@" + domain)).singleElement().satisfies(m -> {
            assertThat(m.html()).isEqualTo(JsonPath.<String>read(sent, "$.html")).contains(">1</td>").contains("🟠 On hold").contains("font-size:16px;\">Tara")
                    .as("what the colours mean").contains("🔵 Under way").contains("🔴 Rejected");
            assertThat(m.body()).contains("1. Tara (").contains("Status: On hold").contains("Call her <b>tomorrow</b>.");
            assertThat(m.cc()).isEmpty();
        });
        assertThat(error(send(reader, second, 409))).contains("already went to Asha");
        assertThat(error(call(recruiter, put(UPDATES + "/" + reader), body(saved, asha, "status", "x"), 409))).contains("already went");
        assertThat(mails("admin@" + domain)).hasSize(1);
        String journey = ok(recruiter, get("/api/v1/home/progress"), null);
        assertThat(JsonPath.<List<String>>read(journey, "$..people[?(@.name=='Tara')].note.text")).as("only what was added").containsExactly("Call her <b>tomorrow</b>.");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action = 'DAILY_UPDATE_SENT' AND entity_id = ?", Integer.class, reader)).isEqualTo(1);
    }

    @Test
    void anAgencyHearsOnlyAboutItsOwnCandidatesInWordsForIt() throws Exception {
        String mine = candidate("Mira");
        called(mine);
        ok(recruiter, post("/api/v1/applications/" + mine + "/notes"), "{\"text\":\"Weak in SQL\"}");
        String gone = candidate("Gopal");
        String other = candidate("Omar");
        String lotus = agency("Lotus");
        String maple = agency("Maple");
        assertThat(rows(update(lotus))).isEmpty();
        assertThat((String) JsonPath.read(sentBy(lotus, mine), "$.name")).isEqualTo("Mira");
        sentBy(lotus, gone);
        sentBy(maple, other);
        ok(recruiter, patch("/api/v1/applications/" + gone + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Not enough depth\"}");

        Map<String, Object> made = update(lotus);
        assertThat(each(made, "name")).containsExactly("Mira", "Gopal");
        assertThat(each(made, "status")).containsExactly("15 min call done", "Rejected");
        assertThat(each(made, "next")).containsExactly("CodeWalnut: send the AI interview", "None"); // INT-60: the tests come next
        assertThat(each(made, "notes")).as("our notes stay with us").containsExactly("", "");
        assertThat(each(made, "phone")).containsOnlyNulls();
        assertThat(each(made, "jobTitle")).containsOnlyNulls();
        assertThat(each(update(maple), "name")).containsExactly("Omar");

        // Somebody else's candidate can't get in, whatever the page sends.
        String withOther = body(made, mine, "applicationId", other);
        assertThat(error(call(recruiter, put(UPDATES + "/" + lotus), withOther, 409))).contains("Omar didn't come from Lotus");
        assertThat(error(call(recruiter, put(UPDATES + "/" + lotus + "/candidates/" + other), null, 409))).contains("Omar came from Maple");

        // Neither pay nor the client's name goes to an agency.
        assertThat(error(call(recruiter, put(UPDATES + "/" + lotus), body(made, mine, "notes", "Expects 20 LPA"), 400))).contains("about pay");
        assertThat(error(call(recruiter, put(UPDATES + "/" + lotus), body(made, mine, "notes", "For orchid" + tag + ", from Monday"), 400))).contains("names the client");

        int revision = save(lotus, body(made, mine, "notes", "Good call"));
        send(lotus, revision, 200);
        assertThat(mails("lotus@agency-" + tag + ".test")).singleElement().satisfies(m -> {
            assertThat(m.cc()).containsExactly("admin@" + domain);
            assertThat(m.html()).contains("Mira").contains("Gopal").contains("Good call").doesNotContain("Omar").doesNotContain("Weak in SQL").doesNotContain("Upd " + tag);
        });
        assertThat(mails("maple@agency-" + tag + ".test")).isEmpty();
        assertThat(JsonPath.<List<String>>read(ok(recruiter, get("/api/v1/home/progress"), null), "$..people[?(@.name=='Mira')].note.text"))
                .as("what an agency reads isn't our note").containsExactly("Weak in SQL");

        // Who left is named once: tomorrow's update is about the others.
        jdbc.update("UPDATE daily_update SET update_day = update_day - INTERVAL 1 DAY WHERE recipient_id = UUID_TO_BIN(?)", lotus);
        assertThat(each(update(lotus), "name")).containsExactly("Mira");
        assertThat(update(lotus).get("closing")).isEqualTo("Please continue to share good profiles.");
    }

    /** They were taken off the agency after the update was saved: it can't go out with them in it. */
    @Test
    void whoTheyBelongToIsCheckedAgainWhenItGoesOut() throws Exception {
        String app = candidate("Mira");
        String lotus = agency("Lotus");
        sentBy(lotus, app);
        int revision = save(lotus, body(update(lotus), app, "notes", "Good"));
        ok(recruiter, delete(UPDATES + "/" + lotus + "/candidates/" + app), null);
        assertThat(error(send(lotus, revision, 409))).contains("Mira didn't come from Lotus");
        assertThat(mails("lotus@agency-" + tag + ".test")).isEmpty();
        ok(recruiter, delete(UPDATES + "/" + lotus), null);
        assertThat(rows(update(lotus))).isEmpty();
        assertThat(update(lotus)).containsEntry("revision", 0);
        assertThat(error(send(lotus, 0, 409))).contains("Look at the email first");
    }

    @Test
    void whenGmailDoesNotSendItNothingIsMarkedAsSent() throws Exception {
        String app = candidate("Tara");
        called(app);
        String reader = colleague();
        int revision = save(reader, body(update(reader), app, "notes", "Call her tomorrow"));
        ((FakeMailClient) mail).setFailing(true);
        call(recruiter, post(UPDATES + "/" + reader + "/send"), "{\"revision\":" + revision + "}", 502);
        ((FakeMailClient) mail).setFailing(false);
        assertThat(update(reader)).containsEntry("sentAt", null);
        assertThat(ok(recruiter, get("/api/v1/home/progress"), null)).doesNotContain("Call her tomorrow");
        send(reader, revision, 200);
        assertThat(mails("admin@" + domain)).hasSize(1);
    }

    @Test
    void onlyTheHiringTeamWritesThemAndOnlyAnAdminSaysWhoGetsThem() throws Exception {
        String app = candidate("Tara");
        String reader = agency("Lotus");
        RequestPostProcessor panel = user("panel@" + domain);
        call(panel, get(UPDATES), null, 403);
        call(panel, put(UPDATES + "/" + reader), "{\"subject\":\"x\",\"rows\":[]}", 403);
        call(panel, post(UPDATES + "/" + reader + "/send"), "{\"revision\":1}", 403);
        call(panel, delete(UPDATES + "/" + reader), null, 403);
        call(panel, put(UPDATES + "/" + reader + "/candidates/" + app), null, 403);
        call(panel, delete(UPDATES + "/" + reader + "/candidates/" + app), null, 403);
        String body = "{\"name\":\"Mia\",\"email\":\"mia@agency-" + tag + ".test\",\"everyone\":false}";
        call(recruiter, post(READERS), body, 403);
        call(recruiter, put(READERS + "/" + reader), body, 403);
        call(recruiter, delete(READERS + "/" + reader), null, 403);
        assertThat((Boolean) JsonPath.read(ok(recruiter, get(UPDATES), null), "$.mayManage")).isFalse();
        assertThat((Boolean) JsonPath.read(ok(admin, get(UPDATES), null), "$.mayManage")).isTrue();

        ok(admin, put(READERS + "/" + reader), body);
        assertThat(error(call(admin, post(READERS), body, 409))).contains("gets an update already");
        assertThat(error(call(admin, put(READERS + "/" + reader), body.replace("false", "true"), 400))).contains("Remove them");
        call(admin, post(READERS), "{\"name\":\"Bad\",\"email\":\"a@b.test, c@d.test\",\"everyone\":false}", 400);
        ok(admin, delete(READERS + "/" + reader), null);
        assertThat(JsonPath.<List<Object>>read(ok(recruiter, get(UPDATES), null), "$.updates")).isEmpty();
        call(recruiter, put(UPDATES + "/" + reader + "/candidates/" + app), null, 404);
    }

    /** An update about everyone has phones and scores in it: it never leaves the people who can see candidates. */
    @Test
    void onlyColleaguesWhoSeeCandidatesHearAboutEveryone() throws Exception {
        for (String email : List.of("someone@agency-" + tag + ".test", "panel@" + domain)) {
            assertThat(error(call(admin, post(READERS), "{\"name\":\"X\",\"email\":\"" + email + "\",\"everyone\":true}", 400))).contains("can't see candidates");
            assertThat(error(call(admin, post(READERS), "{\"name\":\"X\",\"email\":\"admin@" + domain + "\",\"cc\":[\"" + email + "\"],\"everyone\":true}", 400)))
                    .contains("can't see candidates");
        }
        String app = candidate("Tara");
        called(app);
        String reader = JsonPath.read(ok(admin, post(READERS), "{\"name\":\"Ria\",\"email\":\"recruiter@" + domain + "\",\"everyone\":true}"), "$.id");
        int revision = JsonPath.read(ok(admin, put(UPDATES + "/" + reader), body(update(reader), app, "notes", "Good")), "$.revision");
        jdbc.update("UPDATE company_member SET active = FALSE WHERE user_id = (SELECT id FROM app_user WHERE email = ?)", "recruiter@" + domain);
        assertThat(error(call(admin, post(UPDATES + "/" + reader + "/send"), "{\"revision\":" + revision + "}", 400))).contains("can't see candidates");
        assertThat(mails("recruiter@" + domain)).isEmpty();
    }

    @Test
    void anotherCompanyFindsNothingOfIt() throws Exception {
        String app = candidate("Tara");
        String reader = agency("Lotus");
        sentBy(reader, app);
        String elsewhere = "els-" + tag + ".test";
        company("e" + tag, elsewhere);
        RequestPostProcessor stranger = user("admin@" + elsewhere);
        assertThat(JsonPath.<List<Object>>read(ok(stranger, get(UPDATES), null), "$.updates")).isEmpty();
        call(stranger, put(UPDATES + "/" + reader), "{\"subject\":\"x\",\"rows\":[]}", 404);
        call(stranger, post(UPDATES + "/" + reader + "/send"), "{\"revision\":1}", 404);
        call(stranger, delete(READERS + "/" + reader), null, 404);
        String theirs = JsonPath.read(ok(stranger, post(READERS), "{\"name\":\"Mia\",\"email\":\"mia@agency-" + tag + ".test\",\"everyone\":false}"), "$.id");
        call(stranger, put(UPDATES + "/" + theirs + "/candidates/" + app), null, 404);
        call(stranger, put(UPDATES + "/" + theirs), "{\"subject\":\"x\",\"rows\":[{\"applicationId\":\"" + app + "\"}]}", 404);
    }
}
