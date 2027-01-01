package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.security.Members;
import com.codewalnut.ats.service.AskLookups;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** PIPE-62…PIPE-64, ASK-10: finding candidates, what is happening with each, PDFs and sharing. Made-up people only. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(AskLookups.class)
class CandidateSearchFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final RequestPostProcessor HR = user("people@codewalnut.test");
    private static final RequestPostProcessor FINANCE = user("approver@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MailClient mail;
    @Autowired
    private AskLookups lookups;
    @Autowired
    private Members members;
    @Autowired
    private AppUserRepository users;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private String job;

    @BeforeEach
    void opening() throws Exception {
        job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Find " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
    }

    @AfterEach
    void mailWorksAgain() {
        fake().setConnected(true);
        fake().setFailing(false);
    }

    private FakeMailClient fake() {
        return (FakeMailClient) mail;
    }

    private MockHttpServletResponse call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body, int expected) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var result = mockMvc.perform((who == null ? request : request.with(who)).with(csrf()));
        return (expected == 200 ? result.andExpect(status().is2xxSuccessful()) : result.andExpect(status().is(expected))).andReturn().getResponse();
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(who, request, body, 200).getContentAsString(StandardCharsets.UTF_8);
    }

    private String candidate(String name) throws Exception {
        return JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"" + name + " " + tag + "\",\"email\":\""
                + name.toLowerCase().replace(' ', '.') + "." + tag + "@gmail.com\",\"stage\":\"SOURCED\"}"), "$.id");
    }

    private String find(RequestPostProcessor who, String filters) throws Exception {
        return ok(who, get("/api/v1/candidates?jobId=" + job + filters), null);
    }

    private List<String> names(String filters) throws Exception {
        return JsonPath.<List<String>>read(find(RECRUITER, filters), "$.rows[*].name").stream().map(n -> n.replace(" " + tag, "")).toList();
    }

    private String happening(String app) throws Exception {
        return JsonPath.<List<String>>read(find(RECRUITER, "&status=ANY"), "$.rows[?(@.applicationId=='" + app + "')].happening").getFirst();
    }

    private String waitingOn(String app) throws Exception {
        return JsonPath.<List<String>>read(find(RECRUITER, "&status=ANY"), "$.rows[?(@.applicationId=='" + app + "')].waitingOn").getFirst();
    }

    private void mark(String app, String step, String how) throws Exception {
        ok(RECRUITER, put("/api/v1/applications/" + app + "/steps/" + step), "{\"status\":\"" + how + "\"}");
    }

    /** A meeting that was two hours ago. */
    private String held(String app, String round) throws Exception {
        return JsonPath.read(ok(RECRUITER, post("/api/v1/applications/" + app + "/interviews/log"), "{\"startAt\":\"" + Instant.now().minus(Duration.ofHours(2))
                + "\",\"durationMinutes\":15,\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\"interviewer@codewalnut.test\"],\"round\":\"" + round + "\"}"), "$.id");
    }

    private void joined(String interview, String who) {
        jdbc.update("UPDATE interview SET joined = ? WHERE id = UUID_TO_BIN(?)", who, interview);
    }

    /** A coding assignment that is with the candidate; its public address. */
    private String sent(String app) throws Exception {
        ok(RECRUITER, post("/api/v1/take-homes"), """
                {"applicationIds":["%s"],"template":"GREENFIELD","revision":"main","effortHours":8,"dueDays":5,
                 "reviewerEmail":"hiring.manager@codewalnut.test","email":false}""".formatted(app));
        String link = JsonPath.<List<String>>read(ok(RECRUITER, get("/api/v1/take-homes?jobId=" + job), null), "$[?(@.applicationId=='" + app + "')].link").getFirst();
        return "/api/v1/public/assignment/" + link.substring(link.indexOf("assignment/") + "assignment/".length());
    }

    /** One that was handed in and read by the example reviewer: 78 of 100. */
    private void handedIn(String app) throws Exception {
        handIn(sent(app));
    }

    private void handIn(String assignment) throws Exception {
        ok(null, post(assignment), "{\"prUrl\":\"https://github.com/asha/repo/pull/3\"}");
    }

    private String text(MockHttpServletResponse pdf) throws Exception {
        assertThat(pdf.getContentType()).isEqualTo("application/pdf");
        assertThat(pdf.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        return text(pdf.getContentAsByteArray());
    }

    private static String text(byte[] pdf) throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
        }
    }

    // ---- PIPE-62 ----

    @Test
    void saysInOnePlainLineWhatIsHappening() throws Exception {
        String app = candidate("Asha Line");
        assertThat(happening(app)).isEqualTo("Step 1 - Résumé check: no résumé read yet");
        assertThat(waitingOn(app)).isEqualTo("Us");
        String early = candidate("Asha Early");
        held(early, "SCREENING"); // INT-60: called before the tests, so both are said
        assertThat(happening(early)).startsWith("Step 2 - AI interview: not sent yet; 15 min call it was booked for ").endsWith(", no feedback yet");
        mark(app, "AI_INTERVIEW", "PASSED");
        mark(app, "CODING", "SKIPPED");
        assertThat(happening(app)).isEqualTo("Step 4 - 15 min call: not booked yet (AI interview passed)");

        String call = held(app, "SCREENING");
        assertThat(happening(app)).startsWith("Step 4 - 15 min call: it was booked for ").endsWith(", no feedback yet");
        joined(call, "Asha and interviewer@codewalnut.test joined");
        assertThat(happening(app)).startsWith("Step 4 - 15 min call: took place on ");

        // INT-55: Google saw nobody in the call, so nobody waits for feedback.
        joined(call, "Nobody joined the Google Meet");
        assertThat(happening(app)).startsWith("Step 4 - 15 min call: nobody joined on ").endsWith(", no new time booked");
        assertThat(waitingOn(app)).isEqualTo("Us (new time)");
        String journey = ok(RECRUITER, get("/api/v1/applications/" + app + "/journey"), null);
        assertThat((List<String>) JsonPath.read(journey, "$.steps[?(@.key=='CALL')].result")).containsExactly("Nobody joined");

        mark(app, "CALL", "PASSED");
        assertThat(happening(app)).isEqualTo("Step 5 - In person interview: not booked yet (15 min call passed)");

        String coder = candidate("Asha Coder");
        mark(coder, "AI_INTERVIEW", "PASSED");
        assertThat(happening(coder)).isEqualTo("Step 3 - Coding assignment: not sent yet (AI interview passed)");
        handedIn(coder);
        assertThat(happening(coder)).isEqualTo("Step 4 - 15 min call: not booked yet (coding assignment handed in, coding score 78)");
        jdbc.update("UPDATE code_review c JOIN take_home t ON t.id = c.take_home_id SET c.score = 52, c.sheet_json = JSON_SET(c.sheet_json, '$.score', 52) WHERE t.application_id = UUID_TO_BIN(?)", coder);
        assertThat(happening(coder)).isEqualTo("Step 3 - Coding assignment: handed in, coding score 52/100, below 70, someone has to decide");

        ok(RECRUITER, patch("/api/v1/applications/" + coder + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Not enough tests\"}");
        assertThat(happening(coder)).isEqualTo("Rejected at Step 3 - Coding assignment");
        assertThat(waitingOn(coder)).isEqualTo("—");
    }

    /** An AI interview nobody took is no reason someone is at a later step, and once they were picked for it the booking is ours. */
    @Test
    void anInterviewThatWasOnlySentIsNotCalledTaken() throws Exception {
        String app = candidate("Asha Picked");
        mark(app, "CALL", "PASSED");
        String test = JsonPath.read(ok(RECRUITER, post("/api/v1/ai-interviews"), "{\"jobId\":\"" + job + "\"}"), "$.interview.summary.id");
        ok(RECRUITER, post("/api/v1/assessments/" + test + "/publish"), "");
        ok(RECRUITER, post("/api/v1/applications/" + app + "/tests"), "{\"assessmentId\":\"" + test + "\",\"dueDays\":3,\"sendEmail\":false,\"sendWhatsApp\":false}");
        assertThat(happening(app)).startsWith("Step 2 - AI interview: sent, not started yet, due ");
        assertThat(waitingOn(app)).isEqualTo("Candidate");

        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"SELECTED_FOR_INTERVIEW\"}");
        assertThat(happening(app)).isEqualTo("Step 5 - In person interview: not booked yet (15 min call passed)");
        assertThat(waitingOn(app)).isEqualTo("Us (book it)");
        assertThat(names("&waitingOn=US")).contains("Asha Picked");
        assertThat(names("&waitingOn=CANDIDATE")).doesNotContain("Asha Picked");
    }

    /** INT-56: they were sent the assignment instead of a new time, so that is what we wait for; once it is in, we owe them the time. */
    @Test
    void anInterviewThatDidNotTakePlaceHoldsNobodyWhoHasTheAssignment() throws Exception {
        String app = candidate("Asha Missed");
        mark(app, "AI_INTERVIEW", "PASSED");
        mark(app, "CALL", "PASSED");
        String interview = held(app, "IN_PERSON");
        ok(INTERVIEWER, put("/api/v1/interviews/" + interview + "/feedback"), "{\"attendance\":\"INTERVIEWER_COULD_NOT_JOIN\"}");
        assertThat(happening(app)).startsWith("Step 5 - In person interview: it didn't take place on ").endsWith(", no new time booked");
        assertThat(waitingOn(app)).isEqualTo("Us (new time)");

        String assignment = sent(app);
        assertThat(happening(app)).startsWith("Step 3 - Coding assignment: sent, not handed in yet, due ");
        assertThat(waitingOn(app)).isEqualTo("Candidate");
        assertThat(names("&step=CODING")).containsExactly("Asha Missed");
        assertThat(names("&step=IN_PERSON")).isEmpty();
        assertThat(names("&waitingOn=CANDIDATE")).containsExactly("Asha Missed");
        // Their page still says what became of the interview.
        String journey = ok(RECRUITER, get("/api/v1/applications/" + app + "/journey"), null);
        assertThat((List<String>) JsonPath.read(journey, "$.steps[?(@.key=='IN_PERSON')].result")).containsExactly("Didn't take place");

        handIn(assignment);
        assertThat(happening(app)).startsWith("Step 5 - In person interview: it didn't take place on ").endsWith(", no new time booked");
        assertThat(waitingOn(app)).isEqualTo("Us (new time)");
    }

    @Test
    void theFiltersAddUp() throws Exception {
        String asha = candidate("Asha Filter");
        candidate("Ravi Filter");
        String meena = candidate("Meena Filter");
        mark(asha, "CALL", "PASSED");
        handedIn(asha);
        ok(RECRUITER, patch("/api/v1/applications/" + meena + "/stage"), "{\"stage\":\"ON_HOLD\",\"note\":\"Later\"}");

        assertThat(names("")).containsExactlyInAnyOrder("Asha Filter", "Ravi Filter");
        assertThat(names("&status=ON_HOLD")).containsExactly("Meena Filter");
        assertThat(names("&status=REJECTED")).isEmpty();
        assertThat(names("&status=ANY")).hasSize(3);
        assertThat(names("&step=AI_INTERVIEW")).containsExactly("Asha Filter");
        assertThat(names("&step=RESUME")).containsExactly("Ravi Filter");
        assertThat(names("&waitingOn=US")).contains("Ravi Filter");
        assertThat(names("&waitingOn=CANDIDATE")).isEmpty();
        assertThat(names("&minScore=70")).containsExactly("Asha Filter");
        assertThat(names("&minScore=80")).isEmpty();
        assertThat(names("&step=RESUME&minScore=70")).isEmpty();
        call(RECRUITER, get("/api/v1/candidates?step=NOPE"), null, 400);

        // Someone left out by the filters isn't lost: the page says so.
        String typed = find(RECRUITER, "&q=Meena Filter " + tag);
        assertThat((Integer) JsonPath.read(typed, "$.total")).isZero();
        assertThat((Integer) JsonPath.read(typed, "$.others")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(find(RECRUITER, "&q=meena.filter." + tag + "@gmail.com&status=ANY"), "$.total")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(find(RECRUITER, ""), "$.others")).isZero();
    }

    @Test
    void quietMeansNobodyWasInTouch() throws Exception {
        String fresh = candidate("Fresh Quiet");
        String old = candidate("Old Quiet");
        String wrote = candidate("Wrote Quiet");
        jdbc.update("UPDATE application SET created_at = ? WHERE id IN (UUID_TO_BIN(?), UUID_TO_BIN(?))",
                java.sql.Timestamp.from(Instant.now().minus(8, ChronoUnit.DAYS)), old, wrote);
        assertThat(names("&quietDays=7")).containsExactlyInAnyOrder("Old Quiet", "Wrote Quiet"); // never in touch: since they were added
        String rows = find(RECRUITER, "");
        assertThat((List<Object>) JsonPath.read(rows, "$.rows[?(@.applicationId=='" + fresh + "')].lastContact")).containsExactly((Object) null);

        // A message counts, whoever wrote it; a note of the team doesn't.
        ok(RECRUITER, post("/api/v1/applications/" + old + "/notes"), "{\"text\":\"Looks good\"}");
        ok(RECRUITER, post("/api/v1/applications/" + wrote + "/contacts"), "{\"how\":\"CALL\",\"note\":\"Spoke to them\"}");
        assertThat(names("&quietDays=7")).containsExactly("Old Quiet");
        assertThat(names("&quietDays=3")).containsExactly("Old Quiet");
    }

    /** ASMT-59: only those who may open the score sheets see a score, here and everywhere it is repeated. */
    @Test
    void scoresAreForThoseWhoMaySeeThem() throws Exception {
        String app = candidate("Scored One");
        mark(app, "AI_INTERVIEW", "SKIPPED");
        handedIn(app);
        jdbc.update("UPDATE code_review c JOIN take_home t ON t.id = c.take_home_id SET c.score = 66, c.sheet_json = JSON_SET(c.sheet_json, '$.score', 66) WHERE t.application_id = UUID_TO_BIN(?)", app);
        assertThat((List<Integer>) JsonPath.read(find(RECRUITER, ""), "$.rows[*].score")).containsExactly(66);
        String seen = find(HM, "");
        assertThat((List<Object>) JsonPath.read(seen, "$.rows[*].score")).containsExactly((Object) null);
        assertThat(seen).contains("handed in, waiting for review").doesNotContain("66/100", "coding score");
        assertThat((Integer) JsonPath.read(find(HM, "&minScore=60"), "$.total")).isZero();
        String view = "{\"kind\":\"CANDIDATE\",\"applicationId\":\"" + app + "\"}";
        assertThat(text(call(HM, post("/api/v1/candidates/pdf"), view, 200))).doesNotContain("66/100", "coding score");
        assertThat(text(call(RECRUITER, post("/api/v1/candidates/pdf"), view, 200))).contains("66/100", "21/30");
    }

    @Test
    void onlyTheHiringTeamSearchesDownloadsAndShares() throws Exception {
        String app = candidate("Team Only");
        for (RequestPostProcessor other : List.of(INTERVIEWER, HR, FINANCE)) {
            call(other, get("/api/v1/candidates"), null, 403);
            call(other, get("/api/v1/candidates/colleagues"), null, 403);
            for (String view : List.of("{\"kind\":\"LIST\"}", "{\"kind\":\"CANDIDATE\",\"applicationId\":\"" + app + "\"}")) {
                call(other, post("/api/v1/candidates/pdf"), view, 403);
                call(other, post("/api/v1/candidates/share"), "{\"view\":" + view + ",\"to\":[\"admin@codewalnut.test\"]}", 403);
            }
        }
        call(null, get("/api/v1/candidates"), null, 401);
    }

    // ---- PIPE-63 ----

    @Test
    void thePdfOfAListSaysWhatWasAskedFor() throws Exception {
        candidate("Asha Print");
        String view = "{\"kind\":\"LIST\",\"search\":{\"jobId\":\"" + job + "\",\"step\":\"RESUME\",\"waitingOn\":\"US\",\"quietDays\":\"\"}}";
        MockHttpServletResponse pdf = call(RECRUITER, post("/api/v1/candidates/pdf"), view, 200);
        assertThat(pdf.getHeader("Content-Disposition")).startsWith("attachment").contains("Candidates.pdf");
        assertThat(text(pdf)).contains("Opening: Find " + tag, "Step 1 - Résumé check", "Waiting on us", "In the process", "1 candidate |", "Asha Print " + tag, "no résumé read yet",
                "Not yet").doesNotContain("@gmail.com");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action = 'DOCUMENT_DOWNLOADED' AND details LIKE '%CANDIDATES_LIST%'", Integer.class)).isPositive();
    }

    @Test
    void aCandidatesPdfHasTheWholeStoryWithoutPayOrContactDetails() throws Exception {
        String app = candidate("Whole Story");
        ok(RECRUITER, post("/api/v1/applications/" + app + "/notes"), "{\"text\":\"Clear on Spring <b>Boot</b>. Expects 25 LPA. Can join in 30 days.\",\"step\":\"CALL\"}");
        mark(app, "CALL", "PASSED");
        String pdf = text(call(RECRUITER, post("/api/v1/candidates/pdf"), "{\"kind\":\"CANDIDATE\",\"applicationId\":\"" + app + "\"}", 200));
        assertThat(pdf).contains("Whole Story " + tag, "Step 2 - AI interview: not sent yet", "Hiring steps", "Passed", "Clear on Spring <b>Boot</b>.", "Can join in 30 days.")
                .doesNotContain("LPA", "@gmail.com");
        call(RECRUITER, post("/api/v1/candidates/pdf"), "{\"kind\":\"CANDIDATE\"}", 400);
        call(RECRUITER, post("/api/v1/candidates/pdf"), "{\"kind\":\"CANDIDATE\",\"applicationId\":\"" + UUID.randomUUID() + "\"}", 404);
    }

    // ---- PIPE-64 ----

    private static String share(String view, String... to) {
        return "{\"view\":" + view + ",\"to\":[\"" + String.join("\",\"", to) + "\"]}";
    }

    @Test
    void sharesWithColleaguesWhoCanSeeCandidatesAndNobodyElse() throws Exception {
        String app = candidate("Shared Person");
        String people = ok(RECRUITER, get("/api/v1/candidates/colleagues"), null);
        assertThat((List<String>) JsonPath.read(people, "$.people[*].email")).contains("admin@codewalnut.test", "hiring.manager@codewalnut.test")
                .doesNotContain("recruiter@codewalnut.test", "interviewer@codewalnut.test", "people@codewalnut.test", "approver@codewalnut.test");
        assertThat((Boolean) JsonPath.read(people, "$.mailConnected")).isTrue();

        String view = "{\"kind\":\"CANDIDATE\",\"applicationId\":\"" + app + "\"}";
        int before = fake().sent().size();
        // One who may not see them stops it for all; an outside address too.
        call(RECRUITER, post("/api/v1/candidates/share"), share(view, "admin@codewalnut.test", "interviewer@codewalnut.test"), 400);
        call(RECRUITER, post("/api/v1/candidates/share"), share(view, "someone@example.com"), 400);
        call(RECRUITER, post("/api/v1/candidates/share"), "{\"view\":" + view + ",\"to\":[]}", 400);
        fake().setConnected(false);
        call(RECRUITER, post("/api/v1/candidates/share"), share(view, "admin@codewalnut.test"), 428);
        fake().setConnected(true);
        assertThat(fake().sent()).hasSize(before);

        ok(RECRUITER, post("/api/v1/candidates/share"), share(view, "admin@codewalnut.test", "hiring.manager@codewalnut.test"));
        List<MailClient.Email> sent = fake().sent().subList(before, fake().sent().size());
        assertThat(sent).extracting(MailClient.Email::to).containsExactly("admin@codewalnut.test", "hiring.manager@codewalnut.test");
        assertThat(sent.getFirst().subject()).contains("Shared Person " + tag);
        assertThat(sent.getFirst().body()).contains("/candidates/" + app).doesNotContain("@gmail.com");
        assertThat(text(sent.getFirst().attachments().getFirst().content())).contains("Shared Person " + tag);

        ok(RECRUITER, post("/api/v1/candidates/share"), share("{\"kind\":\"LIST\",\"search\":{\"jobId\":\"" + job + "\",\"q\":\"Shared & co\",\"minScore\":\"80\"}}", "admin@codewalnut.test"));
        assertThat(fake().sent().getLast().body()).contains("/candidates?q=Shared%20%26%20co&jobId=" + job + "&minScore=80");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action = 'CANDIDATES_SHARED' AND entity_id = ?", Integer.class, app)).isEqualTo(1);
    }

    /** Nobody reads the other interviewers' feedback before giving their own, in a PDF neither. */
    @Test
    void feedbackStaysHiddenFromAnInterviewerWhoStillOwesTheirs() throws Exception {
        String app = candidate("Panel Person");
        String interview = JsonPath.read(ok(RECRUITER, post("/api/v1/applications/" + app + "/interviews/log"), "{\"startAt\":\"" + Instant.now().minus(Duration.ofHours(2))
                + "\",\"durationMinutes\":45,\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\"interviewer@codewalnut.test\",\"lead@codewalnut.test\"],\"round\":\"IN_PERSON\"}"), "$.id");
        ok(INTERVIEWER, put("/api/v1/interviews/" + interview + "/feedback"), "{\"attendance\":\"HELD\",\"recommendation\":\"YES\",\"reason\":\"Knows the job\","
                + "\"strengths\":\"Explained the HashMap internals well\",\"ratings\":[{\"competency\":\"Java\",\"rating\":3}]}");
        String view = "{\"kind\":\"CANDIDATE\",\"applicationId\":\"" + app + "\"}";
        RequestPostProcessor lead = user("lead@codewalnut.test");
        assertThat(text(call(RECRUITER, post("/api/v1/candidates/pdf"), view, 200))).contains("HashMap internals");
        assertThat(text(call(lead, post("/api/v1/candidates/pdf"), view, 200))).contains("Panel Person " + tag).doesNotContain("HashMap internals");
        ok(RECRUITER, post("/api/v1/candidates/share"), share(view, "admin@codewalnut.test"));
        assertThat(text(fake().sent().getLast().attachments().getFirst().content())).contains("HashMap internals");
        ok(RECRUITER, post("/api/v1/candidates/share"), share(view, "admin@codewalnut.test", "lead@codewalnut.test"));
        assertThat(text(fake().sent().getLast().attachments().getFirst().content())).doesNotContain("HashMap internals");
    }

    @Test
    void aSharedAnswerIsACopyForThePeopleItWasSentTo() throws Exception {
        candidate("Answer Person");
        String chat = JsonPath.read(ok(RECRUITER, post("/api/v1/ask"), "{\"question\":\"Answer Person " + tag + "\"}"), "$.id");
        String view = "{\"kind\":\"ANSWER\",\"conversationId\":\"" + chat + "\"}";
        assertThat(text(call(RECRUITER, post("/api/v1/candidates/pdf"), view, 200))).contains("Scout's answer", "Answer Person " + tag, "no résumé read yet");
        // The chat itself stays private (ASK-04).
        call(ADMIN, post("/api/v1/candidates/pdf"), view, 404);
        call(ADMIN, post("/api/v1/candidates/share"), share(view, "recruiter@codewalnut.test"), 404);

        ok(RECRUITER, post("/api/v1/candidates/share"), share(view, "admin@codewalnut.test"));
        String body = fake().sent().getLast().body();
        String id = body.replaceAll("(?s).*candidates\\?answer=([0-9a-f-]{36}).*", "$1");
        for (RequestPostProcessor reader : List.of(ADMIN, RECRUITER)) {
            String copy = ok(reader, get("/api/v1/shared-answers/" + id), null);
            assertThat((String) JsonPath.read(copy, "$.question")).isEqualTo("Answer Person " + tag);
            assertThat((String) JsonPath.read(copy, "$.answer")).contains("no résumé read yet");
            assertThat((String) JsonPath.read(copy, "$.sharedBy")).isEqualTo("Dev Recruiter");
        }
        call(HM, get("/api/v1/shared-answers/" + id), null, 404); // on the team, but it wasn't sent to them
        call(INTERVIEWER, get("/api/v1/shared-answers/" + id), null, 403);
        assertThat(text(call(ADMIN, post("/api/v1/candidates/pdf"), "{\"kind\":\"ANSWER\",\"sharedAnswerId\":\"" + id + "\"}", 200))).contains("Answer Person " + tag);

        // When nothing could be sent, nothing is kept or said to be sent.
        fake().setFailing(true);
        call(RECRUITER, post("/api/v1/candidates/share"), share(view, "admin@codewalnut.test"), 502);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shared_answer WHERE question = ?", Integer.class, "Answer Person " + tag)).isEqualTo(1);
    }

    // ---- ASK-10 ----

    @Test
    void theAiSeesTheStepsScoresAndNotesButNeverPay() throws Exception {
        String app = candidate("Known Person");
        ok(RECRUITER, post("/api/v1/applications/" + app + "/notes"), "{\"text\":\"Good on SQL. Current CTC 12 LPA. Notice 15 days.\",\"step\":\"CALL\"}");
        mark(app, "CALL", "PASSED");
        mark(app, "AI_INTERVIEW", "SKIPPED");
        handedIn(app);
        var recruiter = members.withRoles(users.findByEmail("recruiter@codewalnut.test").orElseThrow());
        String all = lookups.run(recruiter, "search_candidates", Map.of("jobId", job, "minScore", 70, "waitingOn", "us"));
        assertThat((List<String>) JsonPath.read(all, "$.candidates[*].applicationId")).containsExactly(app);
        assertThat((List<String>) JsonPath.read(all, "$.candidates[*].codingScore")).containsExactly("78/100");
        assertThat((List<String>) JsonPath.read(all, "$.candidates[*].happening")).containsExactly("Step 5 - In person interview: not booked yet (15 min call passed)");

        String one = lookups.run(recruiter, "get_candidate", Map.of("applicationId", app));
        assertThat((List<String>) JsonPath.read(one, "$.steps[?(@.step=='15 min call')].stands")).containsExactly("Passed");
        assertThat((List<String>) JsonPath.read(one, "$.steps[?(@.step=='15 min call')].notes[*].text")).containsExactly("Good on SQL. [pay left out] Notice 15 days.");
        assertThat((String) JsonPath.read(one, "$.codingReview.total")).isEqualTo("78/100");
        assertThat(one).doesNotContain("CTC", "LPA", "@gmail.com");

        var manager = members.withRoles(users.findByEmail("hiring.manager@codewalnut.test").orElseThrow());
        assertThat(lookups.run(manager, "get_candidate", Map.of("applicationId", app))).doesNotContain("codingReview", "78/100");
        var interviewer = members.withRoles(users.findByEmail("interviewer@codewalnut.test").orElseThrow());
        for (String lookup : List.of("search_candidates", "get_candidate")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> lookups.run(interviewer, lookup, Map.of("applicationId", app))).hasMessageContaining("Not allowed");
        }
    }
}
