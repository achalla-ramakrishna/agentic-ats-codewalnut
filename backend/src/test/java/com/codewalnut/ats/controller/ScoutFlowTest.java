package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.MailClient;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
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

/**
 * INT-61: Scout runs the hiring process (INT-60) up to the 15 min call without anybody: the résumé match and the two scores move people
 * on, and nobody is ever rejected. INT-62: the résumé the ATS makes for who sent none. Made-up people, fake mail and calendar.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ScoutFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final String RULES = """
            {"enabled":%s,"fixedProcess":true,"resumeMin":60,"chatMin":70,"interviewMin":70,"rejectBelow":40,"coffeeChat":true,"aiInterview":true,
             "needReviewer":true,"interviewMinutes":45,"interviewersPerInterview":1,"pickBySkill":true,"remindAfterDays":2,"rejectEnabled":true,
             "rejectAsk":false,"notifyEmails":["recruiter@codewalnut.test"]}""";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MailClient mailClient;

    @Autowired
    private JdbcTemplate jdbc;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private String job;

    private String call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body, int expected) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        if (who != null) {
            request = request.with(who);
        }
        var result = mockMvc.perform(request.with(csrf()));
        return (expected == 200 ? result.andExpect(status().is2xxSuccessful()) : result.andExpect(status().is(expected)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String ok(MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(RECRUITER, request, body, 200);
    }

    @BeforeEach
    void anOpening() throws Exception {
        // The database may outlive a run: what Scout sent in earlier ones doesn't count towards today's 200 emails.
        jdbc.update("UPDATE autopilot_action SET created_at = created_at - INTERVAL 2 DAY WHERE created_at > UTC_TIMESTAMP(6) - INTERVAL 1 DAY");
        job = JsonPath.read(ok(post("/api/v1/jobs"), "{\"title\":\"Java Scout " + tag + "\",\"hiringType\":\"INTERNAL\",\"mustHaves\":\"Java, Spring Boot, React\"}"), "$.id");
    }

    private void on() throws Exception {
        ok(put("/api/v1/jobs/" + job + "/autopilot"), RULES.formatted("true"));
    }

    private int run() throws Exception {
        String done = ok(post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        assertThat((Integer) JsonPath.read(done, "$.failed")).as(done).isZero();
        assertThat((Integer) JsonPath.read(done, "$.proposed")).isZero();
        return JsonPath.read(done, "$.done");
    }

    private String candidate(String name) throws Exception {
        return JsonPath.read(ok(post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"" + name + "\",\"email\":\"" + email(name) + "\",\"stage\":\"SOURCED\"}"), "$.id");
    }

    private String email(String name) {
        return name.toLowerCase() + ".scout." + tag + "@gmail.com";
    }

    private void profile(String app, Integer percent, String skills) {
        jdbc.update("UPDATE application SET portal_profile = ? WHERE id = UUID_TO_BIN(?)", "{\"source\":\"Naukri\",\"experience\":\"6 Years\",\"currentRole\":"
                + "\"Java Developer\",\"headline\":\"Backend developer\",\"location\":\"Pune\",\"skills\":[" + skills + "],\"noticePeriod\":\"15 Days or less\",\"matchPercent\":"
                + percent + ",\"summary\":\"Ranked by the import\"}", app);
    }

    private void fit(String app, int percent) {
        jdbc.update("INSERT INTO candidate_insight (id, application_id, status, fit_percent, company_id) SELECT UUID_TO_BIN(UUID()), id, 'DONE', ?, "
                + "company_id FROM application WHERE id = UUID_TO_BIN(?)", percent, app);
    }

    private void mark(String app, String step, String how) throws Exception {
        ok(put("/api/v1/applications/" + app + "/steps/" + step), "{\"status\":\"" + how + "\",\"note\":\"Said so\"}");
    }

    private void scored(String app, int score) {
        assertThat(jdbc.update("UPDATE assessment_invite SET status = 'SUBMITTED', submitted_at = UTC_TIMESTAMP(6), evaluation = 'DONE', ai_score = ? "
                + "WHERE application_id = UUID_TO_BIN(?)", score, app)).isEqualTo(1);
    }

    private void codeScored(String app, int score) {
        assertThat(jdbc.update("UPDATE code_review c JOIN take_home t ON t.id = c.take_home_id SET c.score = ?, c.most = 100 WHERE t.application_id = UUID_TO_BIN(?)", score, app)).isEqualTo(1);
    }

    /** Hands in with the link from the email, as a candidate does; the example reviewer reads it at once. */
    private void handsIn(String app) throws Exception {
        String token = jdbc.queryForObject("SELECT token FROM take_home WHERE application_id = UUID_TO_BIN(?)", String.class, app);
        call(null, post("/api/v1/public/assignment/" + token), "{\"prUrl\":\"https://github.com/example/work" + tag + "/pull/3\"}", 200);
    }

    private void wrote(String app) {
        jdbc.update("INSERT INTO message (id, application_id, channel, author_type, author_email, body, emailed, created_at, company_id) SELECT UUID_TO_BIN(UUID()), id, "
                + "'CANDIDATE', 'CANDIDATE', 'candidate@gmail.com', 'Sorry, I was travelling', FALSE, UTC_TIMESTAMP(6), company_id FROM application WHERE id = UUID_TO_BIN(?)", app);
    }

    private String stage(String app) throws Exception {
        return JsonPath.read(ok(get("/api/v1/applications/" + app), null), "$.stage");
    }

    /** What Scout did for them, oldest first. */
    private List<String> did(String app) {
        return jdbc.queryForList("SELECT CONCAT(kind, IF(status = 'DONE', '', CONCAT(' ', status))) FROM autopilot_action WHERE application_id = UUID_TO_BIN(?) ORDER BY created_at, id", String.class, app);
    }

    private String said(String app, String kind) {
        return jdbc.queryForObject("SELECT detail FROM autopilot_action WHERE application_id = UUID_TO_BIN(?) AND kind = ? ORDER BY created_at DESC LIMIT 1", String.class, app, kind);
    }

    private List<MailClient.Email> mails(String name) {
        return ((FakeMailClient) mailClient).sent().stream().filter(m -> m.to().equals(email(name))).toList();
    }

    private List<String> files(String app) {
        return jdbc.queryForList("SELECT d.kind FROM candidate_document d JOIN application a ON a.candidate_id = d.candidate_id WHERE a.id = UUID_TO_BIN(?)", String.class, app);
    }

    // ---- who may see and start it ----

    @Test
    void theHiringTeamSeesWhatScoutWouldDoBeforeItIsOnAndNothingHappens() throws Exception {
        String app = candidate("Asha");
        fit(app, 84);
        String low = candidate("Lena");
        fit(low, 31);
        String seen = ok(get("/api/v1/jobs/" + job + "/autopilot/preview"), null);
        assertThat((List<String>) JsonPath.read(seen, "$.doing[*].kind")).containsExactlyInAnyOrder("SEND_AI_INTERVIEW", "HOLD");
        assertThat((List<String>) JsonPath.read(seen, "$.doing[*].who[*].name")).containsExactlyInAnyOrder("Asha", "Lena");
        assertThat((List<String>) JsonPath.read(seen, "$.doing[*].who[*].applicationId")).containsExactlyInAnyOrder(app, low);
        assertThat((List<String>) JsonPath.read(seen, "$.doing[*].who[*].why")).containsExactlyInAnyOrder("résumé match 84%", "Résumé match 31%, below 75%");
        assertThat((List<String>) JsonPath.read(seen, "$.doing[*].label")).containsExactlyInAnyOrder("Send the AI interview", "Move to the talent pool");
        assertThat((Integer) JsonPath.read(seen, "$.emails")).isEqualTo(1);
        assertThat((List<String>) JsonPath.read(seen, "$.rules[*].step")).containsExactly("RESUME", "AI_INTERVIEW", "CODING", "CALL", "IN_PERSON", "HR", "OFFER");
        assertThat((String) JsonPath.read(seen, "$.rules[1].text")).contains("60 or more passes", "At most 3 days");
        assertThat(did(app)).isEmpty();
        assertThat(mails("Asha")).isEmpty();
        assertThat(stage(low)).isEqualTo("SOURCED");
        // Off until somebody turns it on.
        assertThat((String) JsonPath.read(ok(post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.message")).contains("off");

        for (RequestPostProcessor other : List.of(HM, INTERVIEWER)) {
            call(other, get("/api/v1/jobs/" + job + "/autopilot/preview"), null, 403);
            call(other, get("/api/v1/autopilot/today"), null, 403);
            call(other, put("/api/v1/jobs/" + job + "/autopilot"), RULES.formatted("true"), 403);
        }
        call(null, get("/api/v1/jobs/" + job + "/autopilot/preview"), null, 401);
    }

    @Test
    void anotherCompanySeesNothingOfIt() throws Exception {
        on();
        fit(candidate("Asha"), 84);
        run();
        String elsewhere = "scout-" + tag + ".test";
        call(user("admin@codewalnut.test"), post("/api/v1/platform/companies"), "{\"name\":\"Scout " + tag + "\",\"slug\":\"scoutrun-" + tag + "\",\"modules\":[\"HIRE\"],\"domains\":[\""
                + elsewhere + "\"],\"adminEmail\":\"admin@" + elsewhere + "\",\"adminName\":\"Scout Admin\"}", 200);
        RequestPostProcessor stranger = user("admin@" + elsewhere);
        call(stranger, get("/api/v1/jobs/" + job + "/autopilot/preview"), null, 404);
        call(stranger, post("/api/v1/jobs/" + job + "/autopilot/run"), null, 404);
        assertThat((List<?>) JsonPath.read(call(stranger, get("/api/v1/autopilot/today"), null, 200), "$")).isEmpty();
        assertThat((List<String>) JsonPath.read(ok(get("/api/v1/autopilot/today"), null), "$[*].kind")).contains("SEND_AI_INTERVIEW");
    }

    /** What the older rules proposed (PIPE-43) ends where Scout takes over: nobody can send it by mistake. */
    @Test
    void proposedRejectionsAreWithdrawn() throws Exception {
        String app = candidate("Lena");
        fit(app, 80);
        jdbc.update("INSERT INTO autopilot_action (id, job_id, application_id, kind, ref_key, status, detail, created_at, company_id) SELECT UUID_TO_BIN(UUID()), job_id, id, "
                + "'REJECT', 'x', 'PROPOSED', 'Proposed: Coffee Chat score 20', UTC_TIMESTAMP(6), company_id FROM application WHERE id = UUID_TO_BIN(?)", app);
        assertThat((List<?>) JsonPath.read(ok(get("/api/v1/jobs/" + job + "/autopilot"), null), "$.proposals")).hasSize(1);
        on();
        assertThat((List<?>) JsonPath.read(ok(get("/api/v1/jobs/" + job + "/autopilot"), null), "$.proposals")).isEmpty();
        assertThat(said(app, "REJECT")).isEqualTo("Withdrawn when Scout took over: Proposed: Coffee Chat score 20");
        run();
        assertThat(did(app)).contains("SEND_AI_INTERVIEW");
        assertThat(stage(app)).isEqualTo("SOURCED");
        assertThat(mails("Lena")).hasSize(1); // the interview, not a rejection
    }

    // ---- the résumé check ----

    @Test
    void theResumeMatchDecidesWhoGetsTheAiInterviewAndNobodyIsRejected() throws Exception {
        on();
        String fits = candidate("Asha");
        fit(fits, 75);
        String not = candidate("Lena");
        fit(not, 74);
        String weak = candidate("Nora");
        profile(weak, 30, "\"PHP\"");
        String bare = candidate("Omar");
        assertThat(run()).isEqualTo(4);

        assertThat(did(fits)).containsExactly("SEND_AI_INTERVIEW");
        assertThat(mails("Asha")).hasSize(1);
        for (String app : List.of(not, weak)) {
            assertThat(stage(app)).isEqualTo("ON_HOLD");
        }
        assertThat(said(not, "HOLD")).isEqualTo("Résumé match 74%, below 75%");
        assertThat(said(weak, "HOLD")).isEqualTo("Naukri match 30%, below 75%");
        assertThat(mails("Lena")).isEmpty(); // a hold is ours to know
        assertThat(mails("Nora")).isEmpty();
        assertThat(did(bare)).containsExactly("ASK_RESUME");
        assertThat(mails("Omar")).singleElement().satisfies(m -> assertThat(m.body()).contains("your latest résumé (PDF)", "notice period", "7 days"));
        // INT-63: the coding assignment follows the AI interview straight away, so either can be done first.
        assertThat(run()).isEqualTo(1);
        assertThat(did(fits)).containsExactly("SEND_AI_INTERVIEW", "SEND_CODING");
        assertThat(said(fits, "SEND_CODING")).isEqualTo("Sent the coding assignment alongside the AI interview");
        assertThat(run()).isZero(); // once is enough

        // No résumé and no details to make one from: a person looks, nobody goes on hold for it.
        jdbc.update("UPDATE application SET created_at = created_at - INTERVAL 9 DAY WHERE id = UUID_TO_BIN(?)", bare);
        jdbc.update("UPDATE message SET created_at = created_at - INTERVAL 8 DAY WHERE application_id = UUID_TO_BIN(?)", bare);
        jdbc.update("UPDATE application_event SET created_at = created_at - INTERVAL 8 DAY WHERE application_id = UUID_TO_BIN(?)", bare);
        run();
        assertThat(did(bare)).containsExactly("ASK_RESUME", "FLAG");
        assertThat(stage(bare)).isEqualTo("SOURCED");
    }

    /** INT-62: a good Naukri profile goes on without waiting for a résumé. */
    @Test
    void whoSentNoResumeGetsOneMadeFromNaukriAndGoesOn() throws Exception {
        on();
        String app = candidate("Ravi");
        profile(app, 82, "\"Java\",\"Spring Boot\"");
        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).containsExactly("MAKE_RESUME");
        assertThat(mails("Ravi")).isEmpty();
        assertThat(files(app)).containsExactly("GENERATED_RESUME"); // never as their own

        String candidate = JsonPath.read(ok(get("/api/v1/applications/" + app), null), "$.candidateId");
        String listed = ok(get("/api/v1/candidates/" + candidate + "/documents"), null);
        assertThat((String) JsonPath.read(listed, "$[0].fileName")).isEqualTo("ATS Generated - Ravi.pdf");
        byte[] pdf = mockMvc.perform(get("/api/v1/documents/" + JsonPath.<String>read(listed, "$[0].id")).with(RECRUITER)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(doc).replaceAll("\\s+", " ")).contains("ATS GENERATED RÉSUMÉ / FROM THE NAUKRI PROFILE", "Ravi", "Backend developer",
                    "Java, Spring Boot", "Java Developer", "6 Years", "Notice period: 15 Days or less", "did not write or send this document", "Not the candidate's own résumé")
                    .doesNotContain(email("Ravi"), "Ranked by the import", "TALENT PROFILE");
        }
        assertThat(ok(get("/api/v1/applications/" + app + "/history"), null)).contains("ATS Generated résumé made from the Naukri profile");

        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).containsExactly("MAKE_RESUME", "SEND_AI_INTERVIEW");
        assertThat(said(app, "SEND_AI_INTERVIEW")).contains("Naukri match 82%");
        assertThat(mails("Ravi")).hasSize(1);
        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).containsExactly("MAKE_RESUME", "SEND_AI_INTERVIEW", "SEND_CODING");
        assertThat(run()).isZero();

        // Nobody passes off a file as one the ATS made.
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/candidates/" + candidate + "/documents")
                .file(new org.springframework.mock.web.MockMultipartFile("file", "resume.pdf", "application/pdf", "%PDF-1.4 resume".getBytes()))
                .param("kind", "GENERATED_RESUME").with(RECRUITER).with(csrf())).andExpect(status().isBadRequest());
    }

    // ---- the two tests ----

    @Test
    void theScoresMovePeopleOnOrPutThemOnHold() throws Exception {
        on();
        String good = candidate("Asha");
        String low = candidate("Lena");
        for (String app : List.of(good, low)) {
            fit(app, 80);
        }
        assertThat(run()).isEqualTo(2);
        scored(good, 60);
        scored(low, 59);
        assertThat(run()).isEqualTo(2);
        assertThat(did(good)).containsExactly("SEND_AI_INTERVIEW", "SEND_CODING");
        assertThat(jdbc.queryForObject("SELECT template FROM take_home WHERE application_id = UUID_TO_BIN(?)", String.class, good)).isEqualTo("GREENFIELD");
        assertThat(stage(low)).isEqualTo("ON_HOLD");
        assertThat(said(low, "HOLD")).isEqualTo("AI interview 59, below 60");
        assertThat(mails("Lena")).hasSize(1); // only the interview
        String dash = ok(get("/api/v1/jobs/" + job + "/dashboard"), null);
        assertThat((List<Integer>) JsonPath.read(dash, "$.funnel[?(@.key=='aiDone')].count")).containsExactly(2);
        assertThat((List<Integer>) JsonPath.read(dash, "$.funnel[?(@.key=='select')].count")).containsExactly(1); // the score is enough

        handsIn(good);
        codeScored(good, 69);
        assertThat(run()).isEqualTo(1);
        assertThat(stage(good)).isEqualTo("ON_HOLD");
        assertThat(said(good, "HOLD")).isEqualTo("Coding score 69, below 70");
        wrote(good);
        assertThat(run()).as("a low score isn't undone by an email").isZero();
        for (String app : List.of(good, low)) {
            assertThat(did(app)).doesNotContain("REJECT");
        }
    }

    /** A hold is never told, so they ask: Home says so, although nothing else is to do about them. */
    @Test
    void whoAsksWhileOnHoldIsAnswered() throws Exception {
        on();
        String app = candidate("Lena");
        fit(app, 31);
        run();
        assertThat(stage(app)).isEqualTo("ON_HOLD");
        assertThat((List<?>) JsonPath.read(ok(get("/api/v1/home/progress"), null), "$.closest.people[?(@.applicationId=='" + app + "')]")).isEmpty();
        jdbc.update("INSERT INTO autopilot_action (id, job_id, application_id, kind, ref_key, status, detail, created_at, company_id) SELECT UUID_TO_BIN(UUID()), job_id, id, "
                + "'ASKED', 'mail-1', 'DONE', 'Asked: what is the status of my application?', UTC_TIMESTAMP(6) + INTERVAL 1 SECOND, company_id FROM application WHERE id = UUID_TO_BIN(?)", app);
        run();
        assertThat(stage(app)).as("a question isn't a résumé that fits").isEqualTo("ON_HOLD");
        String day = ok(get("/api/v1/home/progress"), null);
        assertThat((List<Boolean>) JsonPath.read(day, "$..people[?(@.applicationId=='" + app + "')].asked")).containsExactly(true);
        assertThat((List<String>) JsonPath.read(day, "$..people[?(@.applicationId=='" + app + "')].turn")).containsExactly("US");
    }

    /** The first time a person is needed is the 15 min call, which Scout books in the times they gave. */
    @Test
    void whoPassesBothTestsIsAskedForTimesAndTheCallIsBooked() throws Exception {
        on();
        String app = candidate("Asha");
        fit(app, 80);
        run();
        scored(app, 75);
        run();
        handsIn(app);
        codeScored(app, 70);
        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).containsExactly("SEND_AI_INTERVIEW", "SEND_CODING", "ASK_FOR_CALL");
        String asked = ok(get("/api/v1/interview-requests?jobId=" + job), null);
        assertThat((Integer) JsonPath.read(asked, "$[0].durationMinutes")).isEqualTo(15);
        assertThat((List<String>) JsonPath.read(asked, "$[0].interviewers[*].email")).containsExactly("recruiter@codewalnut.test");

        String link = JsonPath.read(asked, "$[0].candidateLink");
        LocalDate day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2);
        while (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY) {
            day = day.plusDays(1);
        }
        call(null, post("/api/v1/public/interview-window/" + link.substring(link.indexOf("interview-window/") + 17)),
                "{\"windows\":[{\"date\":\"" + day + "\",\"from\":\"07:00\",\"to\":\"12:00\"}]}", 200);
        assertThat(run()).isEqualTo(1);
        assertThat(said(app, "BOOK_CALL")).contains("for " + day + " 09:00"); // not at 7, although they could
        assertThat((String) JsonPath.read(ok(get("/api/v1/interview-requests?jobId=" + job), null), "$[0].status")).isEqualTo("SCHEDULED");
        assertThat(run()).isZero();
    }

    private void writeByHand(String app) throws Exception {
        ok(post("/api/v1/applications/" + app + "/messages"), "{\"channel\":\"CANDIDATE\",\"subject\":\"A short call\",\"body\":\"When can we talk?\",\"sendEmail\":true,\"sendWhatsApp\":false}");
    }

    private void overdue(String app) {
        jdbc.update("UPDATE assessment_invite SET sent_at = UTC_TIMESTAMP(6) - INTERVAL 5 DAY, due_at = UTC_TIMESTAMP(6) - INTERVAL 30 HOUR WHERE application_id = UUID_TO_BIN(?)", app);
    }

    /** Somebody of the team asked them something after the result: no test and no hold crosses that, for three working days. */
    @Test
    void whoWasWrittenToByHandIsLeftToThatPerson() throws Exception {
        on();
        String good = candidate("Asha");
        String low = candidate("Lena");
        for (String app : List.of(good, low)) {
            fit(app, 80);
        }
        run();
        scored(good, 75);
        scored(low, 40);
        jdbc.update("UPDATE assessment_invite SET submitted_at = submitted_at - INTERVAL 1 MINUTE WHERE application_id IN (UUID_TO_BIN(?), UUID_TO_BIN(?))", good, low);
        jdbc.update("UPDATE autopilot_action SET created_at = created_at - INTERVAL 1 HOUR WHERE application_id IN (UUID_TO_BIN(?), UUID_TO_BIN(?))", good, low);
        writeByHand(good);
        writeByHand(low);
        assertThat(run()).isZero();
        assertThat(stage(low)).isEqualTo("SOURCED");
        // Nothing came of it: Scout goes on.
        jdbc.update("UPDATE assessment_invite SET submitted_at = submitted_at - INTERVAL 9 DAY WHERE application_id IN (UUID_TO_BIN(?), UUID_TO_BIN(?))", good, low);
        jdbc.update("UPDATE application SET created_at = created_at - INTERVAL 20 DAY WHERE id IN (UUID_TO_BIN(?), UUID_TO_BIN(?))", good, low);
        jdbc.update("UPDATE message SET created_at = created_at - INTERVAL 8 DAY WHERE application_id IN (UUID_TO_BIN(?), UUID_TO_BIN(?))", good, low);
        jdbc.update("UPDATE application_event SET created_at = created_at - INTERVAL 8 DAY WHERE application_id IN (UUID_TO_BIN(?), UUID_TO_BIN(?))", good, low);
        assertThat(run()).isEqualTo(2);
        assertThat(did(good)).contains("SEND_CODING");
        assertThat(stage(low)).isEqualTo("ON_HOLD");
    }

    /** A call the team asked for before the tests is booked and kept: nobody goes on hold the night before it, nor after a person passed them. */
    @Test
    void whoHasACallOrWasPassedIsNotPutOnHold() throws Exception {
        on();
        String app = candidate("Asha");
        fit(app, 80);
        run();
        ok(post("/api/v1/interview-requests"), "{\"applicationIds\":[\"" + app + "\"],\"interviewerEmails\":[\"hiring.manager@codewalnut.test\"],\"durationMinutes\":20,"
                + "\"subject\":\"A short call\",\"round\":\"SCREENING\"}");
        overdue(app);
        assertThat(run()).isZero(); // asked today
        String link = JsonPath.read(ok(get("/api/v1/interview-requests?jobId=" + job), null), "$[0].candidateLink");
        LocalDate day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2);
        while (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY) {
            day = day.plusDays(1);
        }
        call(null, post("/api/v1/public/interview-window/" + link.substring(link.indexOf("interview-window/") + 17)),
                "{\"windows\":[{\"date\":\"" + day + "\",\"from\":\"10:00\",\"to\":\"12:00\"}]}", 200);
        assertThat(run()).isEqualTo(1);
        assertThat(said(app, "BOOK_CALL")).contains("for " + day + " 10:00");
        String booked = ok(get("/api/v1/interview-requests?jobId=" + job), null);
        assertThat((List<String>) JsonPath.read(booked, "$[0].interviewers[*].email")).containsExactly("hiring.manager@codewalnut.test");
        assertThat(run()).isZero();
        assertThat(stage(app)).isEqualTo("SOURCED");

        jdbc.update("UPDATE interview SET start_at = UTC_TIMESTAMP(6) - INTERVAL 2 HOUR, end_at = UTC_TIMESTAMP(6) - INTERVAL 1 HOUR WHERE application_id = UUID_TO_BIN(?)", app);
        assertThat(run()).isEqualTo(1); // nobody said yet how it went: only the reminder about their test (INT-65)
        assertThat(did(app)).endsWith("REOPEN");
        mark(app, "CALL", "PASSED");
        assertThat(run()).isZero();
        overdue(app);
        assertThat(run()).isEqualTo(1);
        assertThat(said(app, "FLAG")).isEqualTo("Needs a person: you passed them, but there was no answer before the deadline of the AI interview");
        assertThat(stage(app)).isEqualTo("SOURCED");
    }

    /** Times on a weekend or in the past: Scout books none of them, says so once, and doesn't try again and again. */
    @Test
    void timesNobodyWorksAreLeftToAPerson() throws Exception {
        on();
        String app = candidate("Asha");
        fit(app, 80);
        mark(app, "AI_INTERVIEW", "PASSED");
        mark(app, "CODING", "PASSED");
        run();
        assertThat(did(app)).containsExactly("ASK_FOR_CALL");
        String link = JsonPath.read(ok(get("/api/v1/interview-requests?jobId=" + job), null), "$[0].candidateLink");
        LocalDate sunday = LocalDate.now(ZoneId.of("Asia/Kolkata")).with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.SUNDAY));
        call(null, post("/api/v1/public/interview-window/" + link.substring(link.indexOf("interview-window/") + 17)),
                "{\"windows\":[{\"date\":\"" + sunday + "\",\"from\":\"10:00\",\"to\":\"12:00\"}]}", 200);
        assertThat(run()).isEqualTo(1);
        assertThat(said(app, "FLAG")).isEqualTo("Needs a person: none of the times they gave for the 15 min call is still ahead on a working day");
        assertThat(run()).isZero();
        assertThat(did(app)).containsExactly("ASK_FOR_CALL", "FLAG");
    }

    /** INT-63: both tests go out while both can be taken: who let the deadline of the AI interview pass isn't sent the next test for it. */
    @Test
    void whoMissedTheAiInterviewGoesOnHoldAndIsNotSentTheAssignment() throws Exception {
        on();
        String app = candidate("Asha");
        fit(app, 80);
        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).containsExactly("SEND_AI_INTERVIEW");
        jdbc.update("UPDATE assessment_invite SET sent_at = UTC_TIMESTAMP(6) - INTERVAL 4 DAY, due_at = UTC_TIMESTAMP(6) - INTERVAL 1 HOUR WHERE application_id = UUID_TO_BIN(?)", app);
        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).as("a reminder first (INT-65)").containsExactly("SEND_AI_INTERVIEW", "REOPEN");
        assertThat(run()).as("no assignment on top of it, and no second reminder").isZero();
        jdbc.update("UPDATE assessment_invite SET due_at = UTC_TIMESTAMP(6) - INTERVAL 1 HOUR WHERE application_id = UUID_TO_BIN(?)", app);
        assertThat(run()).as("a day late is still fine").isZero();
        jdbc.update("UPDATE assessment_invite SET due_at = UTC_TIMESTAMP(6) - INTERVAL 2 DAY WHERE application_id = UUID_TO_BIN(?)", app);
        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).containsExactly("SEND_AI_INTERVIEW", "REOPEN", "HOLD");
        assertThat(said(app, "HOLD")).isEqualTo("No answer before the deadline of the AI interview");
        assertThat(mails("Asha")).hasSize(2);
    }

    private void bothEnded(String app, int days) {
        assertThat(jdbc.update("UPDATE assessment_invite SET sent_at = UTC_TIMESTAMP(6) - INTERVAL 20 DAY, due_at = UTC_TIMESTAMP(6) - INTERVAL ? DAY WHERE application_id = UUID_TO_BIN(?)", days, app)).isEqualTo(1);
        jdbc.update("UPDATE take_home SET sent_at = UTC_TIMESTAMP(6) - INTERVAL 20 DAY, due_at = UTC_TIMESTAMP(6) - INTERVAL ? DAY WHERE application_id = UUID_TO_BIN(?)", days, app);
    }

    /** INT-65: the deadlines had passed before Scout came: both tests are open again, with one email about both. Only then the talent pool. */
    @Test
    void whoeverMissedBothTestsIsRemindedOnceBeforeTheTalentPool() throws Exception {
        on();
        String app = candidate("Asha");
        fit(app, 80);
        run();
        run();
        bothEnded(app, 12);
        jdbc.update("UPDATE take_home SET outside = TRUE WHERE application_id = UUID_TO_BIN(?)", app); // sent from somebody's own mailbox
        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).containsExactly("SEND_AI_INTERVIEW", "SEND_CODING", "REOPEN");
        assertThat(said(app, "REOPEN")).isEqualTo("Reminded, and open for 3 more days (AI interview and coding assignment)");
        assertThat(stage(app)).isEqualTo("SOURCED");
        assertThat(mails("Asha")).hasSize(3);
        MailClient.Email mail = mails("Asha").getLast();
        String token = jdbc.queryForObject("SELECT token FROM take_home WHERE application_id = UUID_TO_BIN(?)", String.class, app);
        assertThat(mail.subject()).startsWith("Reminder: your AI interview and coding assignment");
        assertThat(mail.body()).contains("/tests/").contains("/assignment/" + token).contains("Both are open for you until").doesNotContain("engineer");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM assessment_invite i JOIN take_home t ON t.application_id = i.application_id WHERE i.application_id = UUID_TO_BIN(?) "
                + "AND i.status = 'SENT' AND i.due_at > UTC_TIMESTAMP(6) + INTERVAL 2 DAY AND t.due_at > UTC_TIMESTAMP(6) + INTERVAL 2 DAY AND NOT t.outside", Integer.class, app)).isEqualTo(1);
        assertThat(run()).isZero();

        // What they hand in now counts like any other.
        handsIn(app);
        scored(app, 72);
        codeScored(app, 81);
        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).containsExactly("SEND_AI_INTERVIEW", "SEND_CODING", "REOPEN", "ASK_FOR_CALL");
    }

    /** INT-65: only the assignment is missing. Who was reminded of it while there was time has had their reminder. */
    @Test
    void aMissedAssignmentIsOpenedAgainUnlessScoutRemindedInTime() throws Exception {
        on();
        String late = candidate("Lena");
        String told = candidate("Tara");
        for (String app : List.of(late, told)) {
            fit(app, 80);
            mark(app, "AI_INTERVIEW", "PASSED");
        }
        run();
        jdbc.update("UPDATE take_home SET due_at = UTC_TIMESTAMP(6) + INTERVAL 10 HOUR WHERE application_id = UUID_TO_BIN(?)", told);
        assertThat(run()).isEqualTo(1);
        for (String app : List.of(late, told)) {
            jdbc.update("UPDATE take_home SET sent_at = UTC_TIMESTAMP(6) - INTERVAL 9 DAY, due_at = UTC_TIMESTAMP(6) - INTERVAL 6 DAY WHERE application_id = UUID_TO_BIN(?)", app);
        }
        jdbc.update("UPDATE hiring_step_mark SET marked_at = UTC_TIMESTAMP(6) - INTERVAL 10 DAY WHERE application_id IN (UUID_TO_BIN(?), UUID_TO_BIN(?))", late, told);
        assertThat(run()).isEqualTo(2);
        assertThat(did(late)).containsExactly("SEND_CODING", "REOPEN");
        assertThat(mails("Lena").getLast().subject()).startsWith("Reminder: your coding assignment");
        assertThat(mails("Lena").getLast().body()).doesNotContain("/tests/").contains("It is open for you until");
        assertThat(did(told)).containsExactly("SEND_CODING", "REMIND_CODING", "HOLD");
        assertThat(stage(told)).isEqualTo("ON_HOLD");
    }

    /** INT-65: a person moved them on, or nobody wrote how their call went: the reminder goes out, and the rest stays with that person. */
    @Test
    void whoAPersonMovedOnIsRemindedAndStaysWhereTheyAre() throws Exception {
        on();
        String picked = candidate("Pia");
        String called = candidate("Cara");
        String held = candidate("Hanna");
        for (String app : List.of(picked, called, held)) {
            fit(app, 80);
        }
        run();
        run();
        for (String app : List.of(picked, called, held)) {
            bothEnded(app, 12);
        }
        ok(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/applications/" + picked + "/stage"), "{\"stage\":\"SELECTED_FOR_INTERVIEW\"}");
        ok(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/applications/" + held + "/stage"), "{\"stage\":\"ON_HOLD\",\"note\":\"Back in March\"}");
        ok(post("/api/v1/applications/" + called + "/interviews/log"), "{\"startAt\":\"" + java.time.Instant.now().minusSeconds(3600)
                + "\",\"durationMinutes\":15,\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\"recruiter@codewalnut.test\"],\"round\":\"SCREENING\"}");
        assertThat(run()).isEqualTo(2);
        for (String app : List.of(picked, called)) {
            assertThat(did(app)).containsExactly("SEND_AI_INTERVIEW", "SEND_CODING", "REOPEN");
            bothEnded(app, 3);
        }
        assertThat(did(held)).containsExactly("SEND_AI_INTERVIEW", "SEND_CODING");
        assertThat(run()).as("no second reminder, and nobody is moved").isZero();
        assertThat(stage(picked)).isEqualTo("SELECTED_FOR_INTERVIEW");
        assertThat(stage(called)).isEqualTo("SOURCED");
    }

    /** INT-65: no reminder once the in person interview is arranged, or the team said the tests can be skipped. */
    @Test
    void nobodyIsRemindedOfTestsThatNoLongerMatter() throws Exception {
        on();
        String arranged = candidate("Arun");
        String skipped = candidate("Sita");
        for (String app : List.of(arranged, skipped)) {
            fit(app, 80);
        }
        run();
        run();
        for (String app : List.of(arranged, skipped)) {
            bothEnded(app, 12);
            ok(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"SELECTED_FOR_INTERVIEW\"}");
        }
        ok(post("/api/v1/interview-requests"), "{\"applicationIds\":[\"" + arranged + "\"],\"interviewerEmails\":[\"hiring.manager@codewalnut.test\"],\"durationMinutes\":45,"
                + "\"subject\":\"Interview\",\"round\":\"IN_PERSON\"}");
        mark(skipped, "AI_INTERVIEW", "SKIPPED");
        mark(skipped, "CODING", "SKIPPED");
        assertThat(run()).isZero();
    }

    /** Code that is already known to be too low: no AI interview for that. */
    @Test
    void whoseCodeIsTooLowIsNotSentTheAiInterview() throws Exception {
        on();
        String app = candidate("Asha");
        fit(app, 80);
        mark(app, "AI_INTERVIEW", "PASSED");
        run();
        handsIn(app);
        codeScored(app, 69);
        ok(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/applications/" + app + "/steps/AI_INTERVIEW"), null);
        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).containsExactly("SEND_CODING", "HOLD");
        assertThat(said(app, "HOLD")).isEqualTo("Coding score 69, below 70");
    }

    /** A low AI interview, or a reviewer's no, and still a meeting arranged after it: the coding assignment is for a person to send. */
    @Test
    void aMeetingAfterALowInterviewDoesNotSendTheAssignment() throws Exception {
        on();
        String low = candidate("Lena");
        String no = candidate("Nora");
        for (String app : List.of(low, no)) {
            fit(app, 80);
        }
        run();
        scored(low, 39);
        scored(no, 64);
        jdbc.update("INSERT INTO ai_interview_verdict (id, invite_id, reviewer_email, decision, created_at, updated_at, company_id) SELECT UUID_TO_BIN(UUID()), id, "
                + "'reviewer@codewalnut.test', 'REJECT', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), company_id FROM assessment_invite WHERE application_id = UUID_TO_BIN(?)", no);
        for (String app : List.of(low, no)) {
            ok(post("/api/v1/interview-requests"), "{\"applicationIds\":[\"" + app + "\"],\"interviewerEmails\":[\"hiring.manager@codewalnut.test\"],\"durationMinutes\":20,"
                    + "\"subject\":\"A short call\",\"round\":\"SCREENING\"}");
        }
        assertThat(run()).isZero(); // somebody asked them today

        for (String app : List.of(low, no)) {
            jdbc.update("UPDATE assessment_invite SET sent_at = sent_at - INTERVAL 10 DAY, submitted_at = submitted_at - INTERVAL 9 DAY WHERE application_id = UUID_TO_BIN(?)", app);
            jdbc.update("UPDATE interview_request SET created_at = created_at - INTERVAL 8 DAY WHERE application_id = UUID_TO_BIN(?)", app);
            jdbc.update("UPDATE application_event SET created_at = created_at - INTERVAL 8 DAY WHERE application_id = UUID_TO_BIN(?)", app);
            jdbc.update("UPDATE message SET created_at = created_at - INTERVAL 8 DAY WHERE application_id = UUID_TO_BIN(?)", app);
        }
        assertThat(run()).isEqualTo(2);
        assertThat(said(low, "FLAG")).isEqualTo("Needs a person: AI interview 39, below 60, but a meeting was arranged after it");
        assertThat(said(no, "FLAG")).isEqualTo("Needs a person: the reviewer of the AI interview said no, but a meeting was arranged after it");
        for (String app : List.of(low, no)) {
            assertThat(did(app)).containsExactly("SEND_AI_INTERVIEW", "FLAG");
            assertThat(stage(app)).isEqualTo("SOURCED");
        }
        assertThat(run()).isZero();
    }

    /** Good code and a low interview score, or the other way round: that isn't Scout's to settle. */
    @Test
    void aPersonDecidesWhenTheScoresDisagree() throws Exception {
        on();
        String app = candidate("Asha");
        fit(app, 80);
        run();
        ok(post("/api/v1/take-homes"), "{\"applicationIds\":[\"" + app + "\"],\"template\":\"GREENFIELD\",\"revision\":\"main\",\"effortHours\":6,\"dueDays\":2,\"email\":false}");
        handsIn(app);
        codeScored(app, 88);
        scored(app, 41);
        run();
        assertThat(did(app)).containsExactly("SEND_AI_INTERVIEW", "FLAG");
        assertThat(said(app, "FLAG")).isEqualTo("Needs a person: AI interview 41, below 60, but the coding score is 88");
        assertThat(stage(app)).isEqualTo("SOURCED");
    }

    @Test
    void oneReminderThenOnHoldAndBackWhenTheyAnswer() throws Exception {
        on();
        String app = candidate("Asha");
        fit(app, 80);
        run();
        assertThat(run()).isEqualTo(1); // INT-63: the coding assignment goes out alongside
        jdbc.update("UPDATE assessment_invite SET sent_at = UTC_TIMESTAMP(6) - INTERVAL 2 DAY - INTERVAL 1 HOUR, due_at = UTC_TIMESTAMP(6) + INTERVAL 20 HOUR WHERE application_id = UUID_TO_BIN(?)", app);
        assertThat(run()).isEqualTo(1);
        assertThat(run()).isZero();
        assertThat(did(app)).containsExactly("SEND_AI_INTERVIEW", "SEND_CODING", "REMIND");

        // A day late is still fine.
        jdbc.update("UPDATE assessment_invite SET sent_at = sent_at - INTERVAL 2 DAY, due_at = UTC_TIMESTAMP(6) - INTERVAL 12 HOUR WHERE application_id = UUID_TO_BIN(?)", app);
        assertThat(run()).isZero();
        jdbc.update("UPDATE assessment_invite SET due_at = UTC_TIMESTAMP(6) - INTERVAL 30 HOUR WHERE application_id = UUID_TO_BIN(?)", app);
        assertThat(run()).isEqualTo(1);
        assertThat(stage(app)).isEqualTo("ON_HOLD");
        assertThat(said(app, "HOLD")).isEqualTo("No answer before the deadline of the AI interview");
        assertThat(mails("Asha")).hasSize(3);

        wrote(app);
        assertThat(run()).isEqualTo(1);
        assertThat(stage(app)).isEqualTo("SOURCED");
        assertThat(run()).isEqualTo(1);
        assertThat(did(app)).containsExactly("SEND_AI_INTERVIEW", "SEND_CODING", "REMIND", "HOLD", "BACK", "SECOND_CHANCE");
    }

    /** Who a person put on hold stays there; who a person said no to, or whose call nobody wrote about, is left alone. */
    @Test
    void whatPeopleDecidedStays() throws Exception {
        on();
        String held = candidate("Hanna");
        fit(held, 80);
        ok(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/applications/" + held + "/stage"), "{\"stage\":\"ON_HOLD\",\"note\":\"Back in March\"}");
        wrote(held);
        String called = candidate("Cara");
        fit(called, 80);
        ok(post("/api/v1/applications/" + called + "/interviews/log"), "{\"startAt\":\"" + java.time.Instant.now().minusSeconds(3600)
                + "\",\"durationMinutes\":15,\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\"recruiter@codewalnut.test\"],\"round\":\"SCREENING\"}");
        assertThat(run()).isZero();
        assertThat(stage(held)).isEqualTo("ON_HOLD");
        // Somebody said how the call went: Scout goes on.
        mark(called, "CALL", "PASSED");
        assertThat(run()).isEqualTo(1);
        assertThat(did(called)).containsExactly("SEND_AI_INTERVIEW");
    }

    @Test
    void codeThatCannotBeOpenedIsAskedForOnce() throws Exception {
        on();
        String app = candidate("Asha");
        fit(app, 80);
        mark(app, "AI_INTERVIEW", "PASSED");
        run();
        assertThat(did(app)).containsExactly("SEND_CODING");
        jdbc.update("UPDATE take_home SET due_at = UTC_TIMESTAMP(6) + INTERVAL 10 HOUR WHERE application_id = UUID_TO_BIN(?)", app);
        run();
        run();
        assertThat(did(app)).containsExactly("SEND_CODING", "REMIND_CODING");
        handsIn(app);
        jdbc.update("UPDATE code_review c JOIN take_home t ON t.id = c.take_home_id SET c.status = 'BLOCKED', c.sheet_json = NULL, c.score = NULL WHERE t.application_id = UUID_TO_BIN(?)", app);
        run();
        run();
        assertThat(did(app)).containsExactly("SEND_CODING", "REMIND_CODING", "ASK_ACCESS");
        assertThat(mails("Asha").getLast().body()).contains("make the repository public");
    }

    /** Whom Scout goes on with by itself isn't asked of anybody on Home. */
    @Test
    void homeOnlyAsksForWhatScoutLeavesToPeople() throws Exception {
        String app = candidate("Asha");
        fit(app, 80);
        assertThat((List<String>) JsonPath.read(ok(get("/api/v1/home/start-of-day").param("jobId", job), null), "$.fresh.people[*].name")).containsExactly("Asha");
        on();
        assertThat((List<String>) JsonPath.read(ok(get("/api/v1/home/start-of-day").param("jobId", job), null), "$.fresh.people[*].name")).isEmpty();
        run();
        scored(app, 41);
        assertThat((List<String>) JsonPath.read(ok(get("/api/v1/home/start-of-day").param("jobId", job), null), "$.closest.people[*].name")).isEmpty();
        scored(app, 90);
        mark(app, "CODING", "PASSED");
        mark(app, "CALL", "PASSED");
        jdbc.update("UPDATE application_event SET created_at = created_at - INTERVAL 3 DAY WHERE application_id = UUID_TO_BIN(?)", app); // who just heard from us rests two days
        assertThat((List<String>) JsonPath.read(ok(get("/api/v1/home/start-of-day").param("jobId", job), null), "$.closest.people[*].action")).containsExactly("Book interview");
    }
}
