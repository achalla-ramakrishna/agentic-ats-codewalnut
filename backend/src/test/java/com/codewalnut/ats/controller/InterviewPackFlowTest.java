package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeCalendarClient;
import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.InterviewCallTurn;
import com.codewalnut.ats.domain.InterviewVideo;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.repository.AiInterviewVerdictRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.InterviewCallTurnRepository;
import com.codewalnut.ats.repository.InterviewVideoRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
 * INT-46 to INT-49, INT-57: the interviewer gets one page with everything the earlier rounds produced; the candidate gets only
 * the Google Meet invite. Fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class InterviewPackFlowTest {

    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final RequestPostProcessor AI_REVIEWER = user("reviewer@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MailClient mailClient;

    @Autowired
    private FakeCalendarClient calendar;

    @Autowired
    private AssessmentInviteRepository inviteRepository;

    @Autowired
    private InterviewCallTurnRepository callTurns;

    @Autowired
    private InterviewVideoRepository videos;

    @Autowired
    private AiInterviewVerdictRepository verdicts;

    @Autowired
    private TakeHomeRepository takeHomes;

    @Autowired
    private com.codewalnut.ats.repository.CodeReviewRepository codeReviews;

    @Autowired
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final String email = "asha.p." + tag + "@gmail.com";
    /** Its own number each time: people with the same phone are one candidate. */
    private final String phone = "9" + String.format("%09d", java.util.concurrent.ThreadLocalRandom.current().nextInt(1_000_000_000));
    private String app;

    @BeforeEach
    void opening() throws Exception {
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Java Developer " + tag
                + "\",\"hiringType\":\"INTERNAL\",\"description\":\"Must have:\\n- Java and Spring Boot\\n- React with TypeScript\"}"), "$.id");
        app = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"Asha Pack\",\"email\":\"" + email
                + "\",\"phone\":\"+91" + phone + "\",\"stage\":\"SCREENING\"}"), "$.id");
    }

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

    private List<MailClient.Email> mails() {
        return ((FakeMailClient) mailClient).sent();
    }

    /** Books it and returns the whole answer. */
    private String book(String round, String interviewer, int inDays) throws Exception {
        Instant start = Instant.now().plus(Duration.ofDays(inDays)).truncatedTo(ChronoUnit.MINUTES);
        return ok(RECRUITER, post("/api/v1/applications/" + app + "/interviews"), """
                {"title":"CodeWalnut interview","startAt":"%s","durationMinutes":45,"timeZone":"Asia/Kolkata",
                 "interviewerEmails":["%s"],"message":"Hello Asha","round":"%s"}""".formatted(start, interviewer, round));
    }

    /** A résumé, a finished AI call (with a salary question and its video) that was selected, and a reviewed pull request. */
    private AssessmentInvite earlierRounds() throws Exception {
        String candidate = JsonPath.<List<String>>read(ok(RECRUITER, get("/api/v1/jobs/" + job() + "/applications"), null),
                "$[?(@.id=='" + app + "')].candidateId").get(0);
        mockMvc.perform(multipart("/api/v1/candidates/" + candidate + "/documents")
                .file(new MockMultipartFile("file", "asha.pdf", "application/pdf", "%PDF-1.4 resume".getBytes()))
                .param("kind", "ORIGINAL_RESUME").with(RECRUITER).with(csrf())).andExpect(status().is2xxSuccessful());

        String sent = ok(RECRUITER, post("/api/v1/ai-interviews/coffee-chats"), "{\"applicationIds\":[\"" + app + "\"],\"dueDays\":2,\"sendEmail\":false}");
        AssessmentInvite invite = inviteRepository.findById(UUID.fromString(JsonPath.read(sent, "$.sent[0]"))).orElseThrow();
        invite.setStatus(AssessmentInvite.Status.SUBMITTED);
        invite.setSubmittedAt(Instant.now());
        invite.setEvaluation(AssessmentInvite.Evaluation.DONE);
        invite.setAiScore(78);
        invite.setEvaluationJson("""
                {"usesAi":true,"model":"fake","review":{"areas":[],"phases":[],"summary":"Clear on transactions. Expects 25 LPA.",
                 "strengths":["REST design"],"toCheck":["Testing was not evident"],"noticePeriod":"30 days","expectedSalary":"25 LPA"}}""");
        inviteRepository.save(invite);
        turn(invite, 1, "TECHNICAL", "How does a transaction roll back?", "On a runtime exception");
        turn(invite, 2, "READINESS", "What are your current and expected salary?", "Eighteen now, twenty five expected");
        verdicts.save(AiInterviewVerdict.builder().inviteId(invite.getId()).reviewerEmail("reviewer@codewalnut.test").reviewerName("Dev AI Reviewer")
                .decision(AiInterviewVerdict.Decision.SELECT).feedback("Good depth, ask about scale").notes("Wants 25 LPA").build());
        takeHomes.save(TakeHome.builder().applicationId(UUID.fromString(app)).token("t" + tag + UUID.randomUUID()).template("REPAIR")
                .repoUrl("https://github.com/example/repo").revision("main").effortHours(6).dueAt(Instant.now()).status(TakeHome.REVIEWED)
                .sentBy("recruiter@codewalnut.test").sentAt(Instant.now()).submittedAt(Instant.now())
                .prUrl("https://github.com/example/repo/pull/7").scoresJson("{\"Code quality\":4,\"Tests\":3}")
                .reviewNotes("Clean commits").verdict("HIRE").reviewedBy("hiring.manager@codewalnut.test").build());
        return invite;
    }


    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    private String job() {
        return jdbc.queryForObject("SELECT BIN_TO_UUID(job_id) FROM application WHERE BIN_TO_UUID(id) = ?", String.class, app);
    }

    private void turn(AssessmentInvite invite, int position, String phase, String question, String answer) {
        InterviewCallTurn t = callTurns.save(InterviewCallTurn.builder().inviteId(invite.getId()).position(position).phase(phase)
                .question(question).answer(answer).seconds(30).answeredAt(Instant.now()).build());
        videos.save(InterviewVideo.builder().inviteId(invite.getId()).questionId(t.getId()).storageKey("interviews/none-" + t.getId() + ".webm")
                .contentType("video/webm").sizeBytes(10).durationSeconds(30).build());
    }

    @Test
    void theInterviewerGetsEverythingOnOnePageAndNoContactDetailsOrSalary() throws Exception {
        earlierRounds();
        assertThat((List<?>) JsonPath.read(ok(RECRUITER, get("/api/v1/interview-readiness?round=IN_PERSON&applicationIds=" + app), null),
                "$[0].missing")).isEmpty();
        String id = JsonPath.read(book("IN_PERSON", "interviewer@codewalnut.test", 1), "$.id");

        String pack = ok(INTERVIEWER, get("/api/v1/interviews/" + id + "/pack"), null);
        assertThat((List<?>) JsonPath.read(pack, "$.missing")).isEmpty();
        assertThat((String) JsonPath.read(pack, "$.meetLink")).startsWith("https://");
        assertThat((String) JsonPath.read(pack, "$.resume.fileName")).isEqualTo("asha.pdf");
        assertThat((Integer) JsonPath.read(pack, "$.aiInterviews[0].score")).isEqualTo(78);
        assertThat((String) JsonPath.read(pack, "$.aiInterviews[0].summary")).isEqualTo("Clear on transactions.");
        assertThat((List<String>) JsonPath.read(pack, "$.aiInterviews[0].strengths")).containsExactly("REST design");
        assertThat((List<String>) JsonPath.read(pack, "$.aiInterviews[0].toCheck")).containsExactly("Testing was not evident");
        assertThat((String) JsonPath.read(pack, "$.aiInterviews[0].verdicts[0].feedback")).isEqualTo("Good depth, ask about scale");
        assertThat((String) JsonPath.read(pack, "$.coding.prUrl")).isEqualTo("https://github.com/example/repo/pull/7");
        assertThat((String) JsonPath.read(pack, "$.coding.verdict")).isEqualTo("Accepted");
        assertThat((List<Integer>) JsonPath.read(pack, "$.coding.scores[*].score")).containsExactly(4, 3);
        assertThat((String) JsonPath.read(pack, "$.coding.reviewNotes")).isEqualTo("Clean commits");
        assertThat(pack).doesNotContain(email, phone, "LPA", "salary");

        mockMvc.perform(get("/api/v1/interviews/" + id + "/pack/resume").with(INTERVIEWER)).andExpect(status().isOk())
                .andExpect(r -> assertThat(r.getResponse().getContentAsString()).startsWith("%PDF"));
        // The form beside it: the JD, its skills, and a decision that can't be skipped (INT-44, INT-45).
        String form = ok(INTERVIEWER, get("/api/v1/interviews/" + id + "/feedback"), null);
        assertThat((List<String>) JsonPath.read(form, "$.competencies[*].name")).contains("Java", "Spring Boot", "React");
        assertThat((String) JsonPath.read(form, "$.jobDescription")).contains("React with TypeScript");
        String refused = call(put("/api/v1/interviews/" + id + "/feedback").with(INTERVIEWER),
                "{\"attendance\":\"HELD\",\"ratings\":[{\"competency\":\"Java\",\"rating\":3}]}").andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();
        assertThat(refused).contains("Accepted or Rejected");
    }

    @Test
    void onlyTheInterviewerIsEmailedThePageAndTheCandidateGetsTheMeetInviteAlone() throws Exception {
        int before = mails().size();
        String booked = book("IN_PERSON", "interviewer@codewalnut.test", 1);
        String page = "interviews/" + JsonPath.read(booked, "$.id") + "/feedback";
        assertThat((String) JsonPath.read(booked, "$.notice")).startsWith("Emailed the link to the candidate's details");

        List<MailClient.Email> sent = List.copyOf(mails().subList(before, mails().size()));
        List<MailClient.Email> withPage = sent.stream().filter(m -> m.body().contains(page)).toList();
        assertThat(withPage).extracting(MailClient.Email::to).containsExactly("interviewer@codewalnut.test");
        assertThat(withPage.get(0).subject()).contains("Asha Pack");
        assertThat(withPage.get(0).body()).contains("https://example.com/fake-meet/", "Not there yet: Résumé, AI interview, Coding pull request",
                "Sign in with Google as interviewer@codewalnut.test", "Candidate's email: " + email + "\n").doesNotContain(phone);
        // INT-43: both are on the Meet invite, so it says nothing of the page.
        var invite = calendar.created().stream().filter(i -> i.attendees().contains(email)).findFirst().orElseThrow();
        assertThat(invite.attendees()).contains("interviewer@codewalnut.test");
        assertThat(invite.title() + invite.description()).doesNotContain("/interviews/", "/feedback", "/pack", "ai-reviews");
        assertThat(sent.stream().filter(m -> m.to().equals(email))).noneMatch(m -> m.body().contains("interviews/"));

        // Sent again by the hiring team only.
        String again = "/api/v1/interviews/" + JsonPath.read(booked, "$.id") + "/pack/email";
        call(post(again).with(INTERVIEWER), null).andExpect(status().isForbidden());
        assertThat((List<String>) JsonPath.read(ok(RECRUITER, post(again), null), "$.sent")).hasSize(1);
        // Someone who isn't on the team can't open it, so they aren't sent it, and the recruiter is told.
        assertThat((String) JsonPath.read(book("IN_PERSON", "stranger." + tag + "@example.com", 2), "$.notice"))
                .contains("No interviewer was emailed", "stranger." + tag + "@example.com can't open the page");
    }

    /** The AI's finished score sheet for the handed in pull request. */
    private void scoreSheet() throws Exception {
        TakeHome work = takeHomes.findByApplicationIdIn(List.of(UUID.fromString(app))).get(0);
        var sheet = new com.codewalnut.ats.dto.CodeReviewDtos.ScoreSheet("Repair", work.getRepoUrl(), work.getPrUrl(), "Pull request", "0123456789abcdef0123456789abcdef01234567", 3, "passed", 12,
                List.of(), null, 71, "Careful fixes, few tests.", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), null, List.of(), List.of(),
                List.of(), 100, null, null, null, null, false, null);
        codeReviews.save(com.codewalnut.ats.domain.CodeReview.builder().takeHomeId(work.getId()).version(1)
                .status(com.codewalnut.ats.domain.CodeReview.DONE).requestedAt(Instant.now()).finishedAt(Instant.now()).score(71)
                .sheetJson(objectMapper.writeValueAsString(sheet)).build());
    }

    @Test
    void theInterviewersEmailCarriesTheWorkAndTheCandidateGetsNoneOfIt() throws Exception {
        earlierRounds();
        scoreSheet();
        assertThat((List<String>) JsonPath.read(ok(RECRUITER, get("/api/v1/interview-readiness?round=IN_PERSON&applicationIds=" + app), null), "$[0].has"))
                .containsExactly("Résumé", "AI interview", "Coding pull request", "AI code review");
        int before = mails().size();
        String booked = book("IN_PERSON", "interviewer@codewalnut.test", 1);
        assertThat((String) JsonPath.read(booked, "$.notice")).contains("with 2 files attached");

        List<MailClient.Email> sent = List.copyOf(mails().subList(before, mails().size()));
        MailClient.Email mail = sent.stream().filter(m -> m.to().equals("interviewer@codewalnut.test")).findFirst().orElseThrow();
        assertThat(mail.attachments()).hasSize(2).allMatch(a -> a.contentType().equals("application/pdf")
                && new String(a.content(), StandardCharsets.ISO_8859_1).startsWith("%PDF"));
        assertThat(mail.attachments().get(0).fileName()).isEqualTo("asha.pdf");
        assertThat(mail.body()).contains("Résumé: attached", "78/100. Clear on transactions.", "/ai-reviews/", "https://github.com/example/repo/pull/7 (Accepted)",
                "AI code review: 71/100, score sheet attached. Careful fixes, few tests.").doesNotContain("LPA", "Not there yet", phone);
        // The candidate gets the Meet invite, with none of it.
        assertThat(sent.stream().filter(m -> !m.to().endsWith("@codewalnut.test"))).allMatch(m -> m.attachments().isEmpty()
                && !m.body().contains("score") && !m.body().contains("ai-reviews"));
        var invite = calendar.created().stream().filter(i -> i.attendees().contains(email)).findFirst().orElseThrow();
        assertThat(invite.title() + invite.description()).doesNotContain("pull/7", "71/100", "78/100", "asha.pdf");
        // Nobody who can't open the page is sent the files.
        int next = mails().size();
        book("IN_PERSON", "stranger." + tag + "@example.com", 2);
        assertThat(mails().subList(next, mails().size())).noneMatch(m -> !m.attachments().isEmpty());
    }

    private String userId(String of) throws Exception {
        return JsonPath.<List<String>>read(ok(ADMIN, get("/api/v1/users"), null), "$[?(@.email=='" + of + "')].id").get(0);
    }

    /** INT-58: whoever books, and the people an admin ticked under Users, are copied; never the candidate. */
    @Test
    void whoeverBooksAndTheChosenPeopleAreCopied() throws Exception {
        String chosen = "/api/v1/users/" + userId("hiring.manager@codewalnut.test");
        String interviewer = "/api/v1/users/" + userId("interviewer@codewalnut.test");
        // Only for someone who may see candidates, and only an admin decides.
        call(patch(interviewer).with(ADMIN), "{\"interviewCopies\":true}").andExpect(status().isBadRequest());
        call(patch(chosen).with(RECRUITER), "{\"interviewCopies\":true}").andExpect(status().isForbidden());
        assertThat((Boolean) JsonPath.read(ok(ADMIN, patch(chosen), "{\"interviewCopies\":true}"), "$.interviewCopies")).isTrue();
        try {
            assertThat((List<String>) JsonPath.read(ok(RECRUITER, get("/api/v1/interview-readiness?round=IN_PERSON&applicationIds=" + app), null),
                    "$[0].copied")).containsExactly("Dev Recruiter", "Dev Hiring Manager");
            int before = mails().size();
            assertThat((String) JsonPath.read(book("IN_PERSON", "interviewer@codewalnut.test", 1), "$.notice"))
                    .contains("Copied: Dev Recruiter, Dev Hiring Manager.");
            List<MailClient.Email> sent = List.copyOf(mails().subList(before, mails().size()));
            assertThat(sent.stream().filter(m -> m.to().equals("interviewer@codewalnut.test")).findFirst().orElseThrow().cc())
                    .containsExactly("recruiter@codewalnut.test", "hiring.manager@codewalnut.test");
            assertThat(sent).noneMatch(m -> m.cc().contains(email));
            assertThat(sent.stream().filter(m -> m.to().equals(email))).allMatch(m -> m.cc().isEmpty());
            // Someone who interviews isn't copied on their own email.
            int next = mails().size();
            book("IN_PERSON", "hiring.manager@codewalnut.test", 2);
            assertThat(mails().subList(next, mails().size()).stream().filter(m -> m.to().equals("hiring.manager@codewalnut.test")).findFirst()
                    .orElseThrow().cc()).containsExactly("recruiter@codewalnut.test");
        } finally {
            ok(ADMIN, patch(chosen), "{\"interviewCopies\":false}");
        }
    }

    @Test
    void withoutAnAiInterviewTheEmailStillGoesAndSaysSo() throws Exception {
        String candidate = JsonPath.<List<String>>read(ok(RECRUITER, get("/api/v1/jobs/" + job() + "/applications"), null),
                "$[?(@.id=='" + app + "')].candidateId").get(0);
        mockMvc.perform(multipart("/api/v1/candidates/" + candidate + "/documents")
                .file(new MockMultipartFile("file", "asha.pdf", "application/pdf", "%PDF-1.4 resume".getBytes()))
                .param("kind", "ORIGINAL_RESUME").with(RECRUITER).with(csrf())).andExpect(status().is2xxSuccessful());
        int before = mails().size();
        assertThat((String) JsonPath.read(book("IN_PERSON", "interviewer@codewalnut.test", 1), "$.notice")).contains("with 1 file attached");
        MailClient.Email mail = mails().subList(before, mails().size()).stream().filter(m -> m.to().equals("interviewer@codewalnut.test")).findFirst()
                .orElseThrow();
        assertThat(mail.attachments()).extracting(MailClient.Attachment::fileName).containsExactly("asha.pdf");
        assertThat(mail.body()).contains("Not there yet: AI interview, Coding pull request").doesNotContain("AI code review");
    }

    /** INT-46, ASMT-56: sent from someone's own mailbox and not answered yet is not the same as never sent. */
    @Test
    void anAssignmentSentByEmailShowsAsSentUntilTheWorkComesIn() throws Exception {
        String pack = "/api/v1/interviews/" + JsonPath.read(book("IN_PERSON", "interviewer@codewalnut.test", 3), "$.id") + "/pack";
        assertThat((Object) JsonPath.read(ok(INTERVIEWER, get(pack), null), "$.coding")).isNull();

        String sent = "{\"template\":\"GREENFIELD\",\"assignments\":[{\"applicationId\":\"" + app + "\",\"sentAt\":\"2026-01-05T04:00:00Z\"";
        ok(RECRUITER, post("/api/v1/take-homes/recorded"), sent + "}]}");
        String waiting = ok(INTERVIEWER, get(pack), null);
        assertThat((String) JsonPath.read(waiting, "$.coding.status")).isEqualTo("Sent by email on 5 Jan, nothing handed in yet");
        assertThat((Object) JsonPath.read(waiting, "$.coding.prUrl")).isNull();
        assertThat((Object) JsonPath.read(waiting, "$.coding.codeReview")).isNull();
        assertThat((List<String>) JsonPath.read(waiting, "$.missing")).contains("Coding pull request"); // still nothing to look at

        ok(RECRUITER, post("/api/v1/take-homes/recorded"), sent + ",\"handedInAt\":\"2026-01-07T04:00:00Z\",\"url\":\"https://github.com/example/search/pull/1\"}]}");
        String in = ok(INTERVIEWER, get(pack), null);
        assertThat((String) JsonPath.read(in, "$.coding.status")).isEqualTo("Handed in, not reviewed yet");
        assertThat((String) JsonPath.read(in, "$.coding.prUrl")).isEqualTo("https://github.com/example/search/pull/1");
    }

    @Test
    void nobodyElseCanOpenIt() throws Exception {
        earlierRounds();
        String id = JsonPath.read(book("IN_PERSON", "interviewer@codewalnut.test", 1), "$.id");
        String others = JsonPath.read(book("IN_PERSON", "hiring.manager@codewalnut.test", 2), "$.id");
        String pack = "/api/v1/interviews/" + id + "/pack";

        // The candidate, signed in with the address the invite went to; someone signed out; an AI reviewer.
        MockHttpSession candidate = (MockHttpSession) call(post("/api/v1/auth/dev-login"), "{\"email\":\"" + email + "\"}").andReturn()
                .getRequest().getSession(false);
        for (String url : List.of(pack, pack + "/resume", "/api/v1/interviews/" + id + "/feedback")) {
            mockMvc.perform(get(url).session(candidate)).andExpect(status().isForbidden());
            mockMvc.perform(get(url)).andExpect(status().is4xxClientError());
            mockMvc.perform(get(url).with(AI_REVIEWER)).andExpect(status().is4xxClientError());
        }
        // An interviewer who isn't on that interview, and one whose interview was cancelled.
        mockMvc.perform(get("/api/v1/interviews/" + others + "/pack").with(INTERVIEWER)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/interviews/" + others + "/pack/resume").with(INTERVIEWER)).andExpect(status().isNotFound());
        ok(HM, get("/api/v1/interviews/" + others + "/pack"), null);
        call(get("/api/v1/interview-readiness?applicationIds=" + app).with(INTERVIEWER), null).andExpect(status().isForbidden());
        ok(RECRUITER, post("/api/v1/interviews/" + id + "/cancel"), "{\"reason\":null}");
        mockMvc.perform(get(pack).with(INTERVIEWER)).andExpect(status().isNotFound());
    }

    @Test
    void theInterviewerOpensTheAiReviewWithoutSalaryAndGivesNoVerdict() throws Exception {
        AssessmentInvite invite = earlierRounds();
        String review = "/api/v1/ai-reviews/" + invite.getId();
        mockMvc.perform(get(review).with(INTERVIEWER)).andExpect(status().isForbidden()); // not on an interview with them yet

        String id = JsonPath.read(book("IN_PERSON", "interviewer@codewalnut.test", 1), "$.id");
        assertThat((Boolean) JsonPath.read(ok(INTERVIEWER, get("/api/v1/interviews/" + id + "/pack"), null), "$.aiInterviews[0].canOpen")).isTrue();
        String page = ok(INTERVIEWER, get(review), null);
        assertThat((Boolean) JsonPath.read(page, "$.forInterviewer")).isTrue();
        assertThat((List<String>) JsonPath.read(page, "$.detail.answers[*].prompt")).containsExactly("How does a transaction roll back?");
        assertThat((String) JsonPath.read(page, "$.detail.review.noticePeriod")).isEqualTo("30 days");
        assertThat(page).doesNotContain("LPA", "twenty five", email);
        call(put(review).with(INTERVIEWER), "{\"decision\":\"SELECT\"}").andExpect(status().isForbidden());

        // The videos follow: the shown answer's is served (this fake one has no file), the salary answer's isn't there at all.
        String full = ok(RECRUITER, get(review), null);
        assertThat((Boolean) JsonPath.read(full, "$.forInterviewer")).isFalse();
        assertThat((String) JsonPath.read(full, "$.detail.review.expectedSalary")).isEqualTo("25 LPA");
        String shown = JsonPath.read(full, "$.detail.answers[0].given[0]");
        String salary = JsonPath.read(full, "$.detail.answers[1].given[0]");
        assertThat(videoError(shown)).contains("video file is missing");
        assertThat(videoError(salary)).contains("Video not found");
        assertThat(videoError(salary + "?as=mp4")).contains("Video not found");

        ok(RECRUITER, post("/api/v1/interviews/" + id + "/cancel"), "{\"reason\":null}");
        mockMvc.perform(get(review).with(INTERVIEWER)).andExpect(status().isForbidden());
    }

    private String videoError(String video) throws Exception {
        UUID invite = videos.findById(UUID.fromString(video.substring(0, 36))).orElseThrow().getInviteId();
        return mockMvc.perform(get("/api/v1/tests/" + invite + "/videos/" + video).with(INTERVIEWER)).andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void aRecordingAndTheFeedbackReachTheNextInterviewer() throws Exception {
        String first = JsonPath.read(book("IN_PERSON", "hiring.manager@codewalnut.test", 1), "$.id");
        String recording = "/api/v1/interviews/" + first + "/recording";
        call(put(recording).with(INTERVIEWER), "{\"recordingUrl\":\"https://fathom.video/share/x\"}").andExpect(status().isNotFound());
        call(put(recording).with(HM), "{\"recordingUrl\":\"javascript:alert(1)\"}").andExpect(status().isBadRequest());
        ok(HM, put(recording), "{\"recordingUrl\":\"https://fathom.video/share/x\",\"transcript\":\"Asha: I split the service.\"}");
        ok(HM, put("/api/v1/interviews/" + first + "/feedback"), "{\"attendance\":\"HELD\",\"recommendation\":\"YES\",\"reason\":\"Checked against the JD\","
                + "\"strengths\":\"Designs well\",\"ratings\":[{\"competency\":\"Java\",\"rating\":4},"
                + "{\"competency\":\"Spring Boot\",\"notDiscussed\":true},{\"competency\":\"React\",\"notDiscussed\":true},"
                + "{\"competency\":\"TypeScript\",\"notDiscussed\":true}],"
                + "\"detail\":{\"forHr\":\"Check the notice period\"}}");

        String hr = book("HR", "interviewer@codewalnut.test", 2);
        String pack = ok(INTERVIEWER, get("/api/v1/interviews/" + JsonPath.read(hr, "$.id") + "/pack"), null);
        assertThat((String) JsonPath.read(pack, "$.earlier[0].recordingUrl")).isEqualTo("https://fathom.video/share/x");
        assertThat((String) JsonPath.read(pack, "$.earlier[0].transcript")).contains("I split the service");
        assertThat((String) JsonPath.read(pack, "$.earlier[0].feedback[0].decision")).isEqualTo("Accepted");
        assertThat((String) JsonPath.read(pack, "$.earlier[0].feedback[0].strengths")).isEqualTo("Designs well");
        assertThat((String) JsonPath.read(pack, "$.earlier[0].feedback[0].reason")).isEqualTo("Checked against the JD");
        // What HR should check is for HR and the hiring team, not the next interviewer (INT-50).
        assertThat((Object) JsonPath.read(pack, "$.earlier[0].feedback[0].forHr")).isNull();
        assertThat((String) JsonPath.read(ok(HM, get("/api/v1/interviews/" + JsonPath.read(hr, "$.id") + "/pack"), null),
                "$.earlier[0].feedback[0].forHr")).isEqualTo("Check the notice period");
    }
}
