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
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** ASMT-58: the AI's score sheet for a coding assignment: when it is made, who gets it, and as a PDF. Made-up people and code only. */
@SpringBootTest
@AutoConfigureMockMvc
class CodeReviewFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor LEAD = user("lead@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MailClient mailClient;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private String job;

    @BeforeEach
    void opening() throws Exception {
        job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Reviewed " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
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
        return JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"" + name + "\",\"email\":\""
                + name.toLowerCase().replace(' ', '.') + "." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
    }

    /** Sent by the app, reviewer hiring.manager; returns the candidate's token. */
    private String send(String app) throws Exception {
        ok(RECRUITER, post("/api/v1/take-homes"), """
                {"applicationIds":["%s"],"template":"GREENFIELD","revision":"main","effortHours":8,"dueDays":5,
                 "reviewerEmail":"hiring.manager@codewalnut.test","email":false}""".formatted(app));
        String link = row(app, "link");
        return link.substring(link.indexOf("assignment/") + "assignment/".length());
    }

    private <T> T row(String app, String field) throws Exception {
        return JsonPath.<List<T>>read(ok(RECRUITER, get("/api/v1/take-homes?jobId=" + job), null), "$[?(@.applicationId=='" + app + "')]." + field).getFirst();
    }

    private void handIn(String token, String url) throws Exception {
        ok(null, post("/api/v1/public/assignment/" + token), "{\"prUrl\":\"" + url + "\"}");
    }

    private String book(String app, String interviewer, int inDays) throws Exception {
        Instant start = Instant.now().plus(Duration.ofDays(inDays)).truncatedTo(ChronoUnit.MINUTES);
        return JsonPath.read(ok(RECRUITER, post("/api/v1/applications/" + app + "/interviews"), """
                {"title":"CodeWalnut interview","startAt":"%s","durationMinutes":45,"timeZone":"Asia/Kolkata",
                 "interviewerEmails":["%s"],"message":"Hello","round":"IN_PERSON"}""".formatted(start, interviewer)), "$.id");
    }

    private static String text(byte[] pdf) throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isGreaterThanOrEqualTo(4);
            return new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
        }
    }

    @Test
    void workIsReadAsSoonAsItComesInAndTheSheetOpensAsAPdf() throws Exception {
        String app = candidate("Asha Sheet");
        String token = send(app);
        String id = row(app, "id");
        int mails = ((FakeMailClient) mailClient).sent().size();
        call(RECRUITER, post("/api/v1/take-homes/" + id + "/code-review"), "{}", 400); // nothing to read yet
        call(RECRUITER, get("/api/v1/take-homes/" + id + "/score-sheet.pdf"), null, 404);

        handIn(token, "https://github.com/asha/repo/pull/3");

        String review = "$[?(@.id=='" + id + "')].codeReview.";
        String list = ok(RECRUITER, get("/api/v1/take-homes?jobId=" + job), null);
        assertThat((List<String>) JsonPath.read(list, review + "status")).containsExactly("DONE");
        // The areas' points, added up by the app: 21 + 14 + 10 + 14 + 10.
        assertThat((List<Integer>) JsonPath.read(list, review + "score")).containsExactly(69);
        assertThat((List<Integer>) JsonPath.read(list, review + "scores[*].most")).containsExactly(30, 20, 15, 20, 15);
        // It prepares; the assignment still waits for a person, and nobody was emailed.
        assertThat((String) row(app, "status")).isEqualTo("SUBMITTED");
        assertThat(((FakeMailClient) mailClient).sent()).hasSize(mails);

        String url = "/api/v1/take-homes/" + id + "/score-sheet.pdf";
        MockHttpServletResponse preview = call(RECRUITER, get(url), null, 200);
        assertThat(preview.getContentType()).isEqualTo("application/pdf");
        assertThat(preview.getHeader("Content-Disposition")).startsWith("inline").contains("CodeWalnut_Asha_Sheet_Greenfield_Scorecard.pdf");
        assertThat(preview.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(call(RECRUITER, get(url + "?download=true"), null, 200).getHeader("Content-Disposition")).startsWith("attachment");
        String pdf = text(preview.getContentAsByteArray());
        assertThat(pdf).contains("Greenfield coding assessment", "Asha Sheet | Reviewed " + tag, "69/100", "Score breakdown", "21/30", "A10 | Admin page and failures",
                "Pull request 3", "README.md:1", "Suggested 45-minute technical pairing", "No final hiring decision should be made on this score alone")
                // A file the AI made up is taken out, and contact details aren't on a sheet interviewers open.
                .doesNotContain("NotThere", tag + "@gmail.com");

        String steps = ok(RECRUITER, get("/api/v1/applications/" + app + "/journey"), null);
        assertThat((List<String>) JsonPath.read(steps, "$.steps[?(@.key=='CODING')].links[*].label")).containsExactly("Pull request", "Score sheet: 69/100");
    }

    @Test
    void theHiringTeamAndTheReviewerGetTheSheetAndNobodyElse() throws Exception {
        String app = candidate("Private Sheet");
        String token = send(app);
        handIn(token, "https://github.com/asha/repo/pull/4");
        String at = "/api/v1/take-homes/" + row(app, "id");
        call(HM, get(at + "/score-sheet.pdf"), null, 200);
        call(HM, post(at + "/code-review"), "{\"note\":\"Four hours, no sign-in\"}", 200);
        call(LEAD, get(at + "/score-sheet.pdf"), null, 403);
        call(LEAD, post(at + "/code-review"), "{}", 403);
        call(null, get(at + "/score-sheet.pdf"), null, 401);
        call(HM, post("/api/v1/take-homes/code-reviews"), null, 403);
        // What was asked instead is on the sheet, so the points can be understood.
        assertThat(text(call(HM, get(at + "/score-sheet.pdf"), null, 200).getContentAsByteArray())).contains("Assessment scope: Four hours, no sign-in");
        call(HM, post(at + "/code-review"), "{\"note\":\"" + "x".repeat(1001) + "\"}", 400);
    }

    @Test
    void theInterviewerOpensItFromTheirInterviewOnly() throws Exception {
        String app = candidate("Interview Sheet");
        handIn(send(app), "https://github.com/asha/repo/pull/5");
        String interview = book(app, "interviewer@codewalnut.test", 1);
        String others = book(app, "hiring.manager@codewalnut.test", 2);
        assertThat((Integer) JsonPath.read(ok(INTERVIEWER, get("/api/v1/interviews/" + interview + "/pack"), null), "$.coding.codeReview.score")).isEqualTo(69);
        call(INTERVIEWER, get("/api/v1/interviews/" + interview + "/score-sheet.pdf"), null, 200);
        call(INTERVIEWER, get("/api/v1/interviews/" + others + "/score-sheet.pdf"), null, 404);
        call(user("reviewer@codewalnut.test"), get("/api/v1/interviews/" + interview + "/score-sheet.pdf"), null, 403);
        // Not by the assignment's own address: that is for its reviewer and the hiring team.
        call(INTERVIEWER, get("/api/v1/take-homes/" + row(app, "id") + "/score-sheet.pdf"), null, 403);
    }

    @Test
    void workThatCantBeReadSaysWhyAndANewLinkIsTriedAgain() throws Exception {
        String app = candidate("Closed Repo");
        String token = send(app);
        handIn(token, "https://github.com/asha/private-repo/pull/1");
        assertThat((String) row(app, "codeReview.status")).isEqualTo("FAILED");
        assertThat((String) row(app, "codeReview.problem")).contains("private");
        call(RECRUITER, get("/api/v1/take-homes/" + row(app, "id") + "/score-sheet.pdf"), null, 404);

        handIn(token, "https://github.com/asha/repo/pull/2");
        assertThat((String) row(app, "codeReview.status")).isEqualTo("DONE");
        assertThat((Boolean) row(app, "codeReview.outdated")).isFalse();
        // Another link after a finished sheet doesn't cost another review by itself; the page says the sheet is of older work.
        handIn(token, "https://github.com/asha/private-repo/pull/9");
        assertThat((Boolean) row(app, "codeReview.outdated")).isTrue();
        // Asked for by hand, and it can't be read: the earlier sheet stays.
        call(RECRUITER, post("/api/v1/take-homes/" + row(app, "id") + "/code-review"), "{}", 200);
        assertThat((String) row(app, "codeReview.status")).isEqualTo("FAILED");
        assertThat((Integer) row(app, "codeReview.score")).isEqualTo(69);
        call(RECRUITER, get("/api/v1/take-homes/" + row(app, "id") + "/score-sheet.pdf"), null, 200);
    }

    /** Work that was already recorded isn't read by itself: that would cost money for everyone at once. */
    @Test
    void everyoneWaitingIsReadInOneGoWhenTheTeamAsks() throws Exception {
        String app = candidate("Waiting Work");
        Instant now = Instant.now();
        ok(RECRUITER, post("/api/v1/take-homes/recorded"), "{\"template\":\"GREENFIELD\",\"assignments\":[{\"applicationId\":\"" + app + "\",\"sentAt\":\""
                + now.minus(Duration.ofDays(9)) + "\",\"handedInAt\":\"" + now.minus(Duration.ofDays(2)) + "\",\"url\":\"https://github.com/asha/waiting\"}]}");
        assertThat((Object) row(app, "codeReview")).isNull();

        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/take-homes/code-reviews"), null), "$.started")).isPositive();
        assertThat((String) row(app, "codeReview.status")).isEqualTo("DONE");
        // Asking again starts nothing that has a sheet already.
        Instant finished = Instant.parse(row(app, "codeReview.finishedAt"));
        ok(RECRUITER, post("/api/v1/take-homes/code-reviews"), null);
        assertThat(Instant.parse(row(app, "codeReview.finishedAt"))).isEqualTo(finished);
    }
}
