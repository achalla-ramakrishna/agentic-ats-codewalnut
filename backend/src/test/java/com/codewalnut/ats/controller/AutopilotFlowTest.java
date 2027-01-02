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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * PIPE-43: the hiring Autopilot moves candidates forward on its own: Coffee Chat, interview times and the Meet, soft
 * rejections after approval. Fake people, fake mail and calendar.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AutopilotFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MailClient mailClient;

    @Autowired
    private com.codewalnut.ats.repository.AssessmentInviteRepository inviteRepository;

    @Autowired
    private com.codewalnut.ats.repository.AiInterviewVerdictRepository verdictRepository;

    @Autowired
    private com.codewalnut.ats.repository.TakeHomeRepository takeHomeRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired
    private com.codewalnut.ats.repository.InterviewRepository interviewRepository;

    @Autowired
    private com.codewalnut.ats.repository.InterviewFeedbackRepository feedbackRepository;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);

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

    /** PIPE-50: the hiring team sees what the Autopilot read and can have it read again; interviewers can't. */
    @Test
    void theHiringTeamSeesTheInbox() throws Exception {
        String seen = ok(RECRUITER, get("/api/v1/autopilot/inbox"), null);
        assertThat((Boolean) JsonPath.read(seen, "$.canRead")).isFalse();
        assertThat((List<?>) JsonPath.read(seen, "$.items")).isNotNull();
        assertThat((String) JsonPath.read(ok(RECRUITER, post("/api/v1/autopilot/inbox/read"), null), "$.message")).contains("Connect it again");
        RequestPostProcessor interviewer = user("interviewer@codewalnut.test");
        call(get("/api/v1/autopilot/inbox").with(interviewer), null).andExpect(status().isForbidden());
        call(post("/api/v1/autopilot/inbox/read").with(interviewer), null).andExpect(status().isForbidden());
    }

    private void scoreChat(String app, int score) throws Exception {
        String tests = ok(RECRUITER, get("/api/v1/applications/" + app + "/tests"), null);
        String inviteId = JsonPath.read(tests, "$[0].id");
        var row = inviteRepository.findById(UUID.fromString(inviteId)).orElseThrow();
        row.setStatus(com.codewalnut.ats.domain.AssessmentInvite.Status.SUBMITTED);
        row.setSubmittedAt(java.time.Instant.now());
        row.setEvaluation(com.codewalnut.ats.domain.AssessmentInvite.Evaluation.DONE);
        row.setAiScore(score);
        inviteRepository.save(row);
    }

    /** A résumé on the candidate's file: nobody is asked to interview without one (INT-47). */
    private void resume(String job, String app) throws Exception {
        String candidate = JsonPath.<List<String>>read(ok(RECRUITER, get("/api/v1/jobs/" + job + "/applications"), null),
                "$[?(@.id=='" + app + "')].candidateId").get(0);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/candidates/" + candidate + "/documents")
                .file(new org.springframework.mock.web.MockMultipartFile("file", "resume.pdf", "application/pdf", "%PDF-1.4 resume".getBytes()))
                .param("kind", "ORIGINAL_RESUME").with(RECRUITER).with(csrf())).andExpect(status().is2xxSuccessful());
    }

    @Test
    void movesCandidatesForwardBooksTheMeetAndSendsSoftRejectionsAfterApproval() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"),
                "{\"title\":\"Java Developer " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String asha = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Asha Auto\",\"email\":\"asha.a." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        String ravi = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Ravi Auto\",\"email\":\"ravi.a." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        String rules = """
                {"enabled":%s,"resumeMin":0,"chatMin":70,"interviewMin":70,"rejectBelow":40,"coffeeChat":true,"aiInterview":false,
                 "needReviewer":false,"reviewers":[],"codingTemplate":null,"codingRevision":"main","codingReviewer":null,
                 "interviewers":%s,"schedulerEmail":null,"interviewMinutes":30,"interviewersPerInterview":1,"pickBySkill":true,"remindAfterDays":2,
                 "rejectEnabled":true,"rejectAsk":true,
                 "notifyEmails":["recruiter@codewalnut.test"]}""";

        // Only the hiring team; it needs interviewers before it can go on.
        call(put("/api/v1/jobs/" + job + "/autopilot").with(HM), rules.formatted("true", "[\"hiring.manager@codewalnut.test\"]"))
                .andExpect(status().isForbidden());
        call(put("/api/v1/jobs/" + job + "/autopilot").with(RECRUITER), rules.formatted("true", "[]")).andExpect(status().isBadRequest());
        // PIPE-44: interviewers are skill-specific; the pool has a Java and a React interviewer.
        ok(RECRUITER, put("/api/v1/interviewers/skills"), "{\"email\":\"hiring.manager@codewalnut.test\",\"skills\":[\"Java\",\"Spring Boot\"]}");
        ok(RECRUITER, put("/api/v1/interviewers/skills"), "{\"email\":\"lead@codewalnut.test\",\"skills\":[\"React\",\"Angular\"]}");
        call(put("/api/v1/interviewers/skills").with(user("interviewer@codewalnut.test")),
                "{\"email\":\"lead@codewalnut.test\",\"skills\":[\"Go\"]}").andExpect(status().isForbidden());
        String listed = ok(RECRUITER, get("/api/v1/interviewers?jobId=" + job), null);
        assertThat((String) JsonPath.read(listed, "$[0].email")).isEqualTo("hiring.manager@codewalnut.test");
        assertThat((List<String>) JsonPath.read(listed, "$[0].matches")).containsExactly("Java");
        assertThat((Boolean) JsonPath.read(ok(RECRUITER, put("/api/v1/jobs/" + job + "/autopilot"),
                rules.formatted("true", "[\"lead@codewalnut.test\",\"hiring.manager@codewalnut.test\"]")), "$.rules.enabled")).isTrue();

        // Run 1: both get the Coffee Chat; you get a digest. Running again does nothing new.
        int before = mail.sent().size();
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isEqualTo(2);
        assertThat(mail.sent().subList(before, mail.sent().size())).extracting(MailClient.Email::to)
                .contains("asha.a." + tag + "@gmail.com", "ravi.a." + tag + "@gmail.com", "recruiter@codewalnut.test");
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isZero();

        // PIPE-48: Ravi hasn't started three days later: one friendly reminder (and not twice).
        String raviInvite = JsonPath.read(ok(RECRUITER, get("/api/v1/applications/" + ravi + "/tests"), null), "$[0].id");
        var late = inviteRepository.findById(UUID.fromString(raviInvite)).orElseThrow();
        late.setDueAt(java.time.Instant.now().plusSeconds(3 * 86400));
        inviteRepository.save(late);
        java.nio.ByteBuffer idBytes = java.nio.ByteBuffer.allocate(16);
        idBytes.putLong(late.getId().getMostSignificantBits()).putLong(late.getId().getLeastSignificantBits());
        jdbc.update("UPDATE assessment_invite SET sent_at = ? WHERE id = ?",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(3 * 86400)), idBytes.array());
        int sentBefore = mail.sent().size();
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isEqualTo(1);
        assertThat(mail.sent().subList(sentBefore, mail.sent().size())).extracting(MailClient.Email::to).contains("ravi.a." + tag + "@gmail.com");
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isZero();

        // Asha scores 85: asked for interview times. Ravi scores 20: a soft rejection is proposed, not sent.
        resume(job, asha);
        scoreChat(asha, 85);
        scoreChat(ravi, 20);
        String run2 = ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        assertThat((Integer) JsonPath.read(run2, "$.done")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(run2, "$.proposed")).isEqualTo(1);
        String view = ok(RECRUITER, get("/api/v1/jobs/" + job + "/autopilot"), null);
        assertThat((List<String>) JsonPath.read(view, "$.proposals[*].candidateName")).containsExactly("Ravi Auto");
        assertThat((List<String>) JsonPath.read(view, "$.activity[*].kind")).contains("SEND_COFFEE_CHAT", "REQUEST_INTERVIEW");
        // Only the Java interviewer is asked for this Java opening.
        assertThat((List<String>) JsonPath.read(ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null), "$[0].interviewers[*].email"))
                .containsExactly("hiring.manager@codewalnut.test");

        // Approving sends the soft rejection and moves Ravi to Rejected.
        String proposal = JsonPath.<List<String>>read(view, "$.proposals[*].id").get(0);
        before = mail.sent().size();
        call(post("/api/v1/autopilot/actions/" + proposal + "/approve").with(RECRUITER), null).andExpect(status().isNoContent());
        MailClient.Email soft = mail.sent().get(before);
        assertThat(soft.to()).isEqualTo("ravi.a." + tag + "@gmail.com");
        assertThat(soft.body()).contains("won't be moving forward", "apply again");
        String apps = ok(RECRUITER, get("/api/v1/jobs/" + job + "/applications"), null);
        assertThat((List<String>) JsonPath.read(apps, "$..[?(@.id=='" + ravi + "')].stage")).containsExactly("REJECTED");
        assertThat((List<String>) JsonPath.read(apps, "$..[?(@.id=='" + asha + "')].stage")).containsExactly("SELECTED_FOR_INTERVIEW");

        // Asha gives her times; the Autopilot books the Meet in the first one.
        String link = JsonPath.read(ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null), "$[0].candidateLink");
        String token = link.substring(link.indexOf("interview-window/") + "interview-window/".length());
        String day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2).toString();
        call(post("/api/v1/public/interview-window/" + token), """
                {"windows":[{"date":"%s","from":"10:00","to":"12:00"}]}""".formatted(day)).andExpect(status().isOk());
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isEqualTo(1);
        String req = ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null);
        assertThat((String) JsonPath.read(req, "$[0].status")).isEqualTo("SCHEDULED");
        assertThat((String) JsonPath.read(req, "$[0].scheduledAt")).isNotNull();
    }

    private com.codewalnut.ats.domain.AssessmentInvite firstInvite(String app) throws Exception {
        String id = JsonPath.read(ok(RECRUITER, get("/api/v1/applications/" + app + "/tests"), null), "$[0].id");
        return inviteRepository.findById(UUID.fromString(id)).orElseThrow();
    }

    private void due(com.codewalnut.ats.domain.AssessmentInvite invite, long secondsFromNow) {
        invite.setDueAt(java.time.Instant.now().plusSeconds(secondsFromNow));
        inviteRepository.save(invite);
    }

    private String autopilotJob(String title, boolean coffeeChat) throws Exception {
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"" + title + " " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        ok(RECRUITER, put("/api/v1/jobs/" + job + "/autopilot"), """
                {"enabled":true,"resumeMin":0,"chatMin":70,"interviewMin":70,"rejectBelow":40,"coffeeChat":%s,"aiInterview":%s,
                 "needReviewer":false,"reviewers":[],"codingTemplate":null,"codingRevision":"main","codingReviewer":null,
                 "interviewers":["hiring.manager@codewalnut.test"],"schedulerEmail":null,"interviewMinutes":30,"interviewersPerInterview":1,
                 "pickBySkill":true,"remindAfterDays":2,"rejectEnabled":true,"rejectAsk":true,"notifyEmails":["recruiter@codewalnut.test"]}"""
                .formatted(coffeeChat, !coffeeChat));
        return job;
    }

    @Test
    void givesOneReminderAndOneSecondChanceThenClosesAsNotCompletedButNeverRejectsForAMissedCoffeeChat() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        // PIPE-51, AI interview: one reminder per link — a person's reminder yesterday counts, so none from the Autopilot.
        String job = autopilotJob("Second Chance Java", false);
        String kiran = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Kiran Late\",\"email\":\"kiran.l." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        var ai = firstInvite(kiran);
        ai.setReminderCount(1);
        due(ai, 10 * 3600);
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isZero();

        // Missed the deadline: one second chance — the same link open 2 more days, or a short live exercise on reply.
        due(firstInvite(kiran), -3600);
        int before = mail.sent().size();
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isEqualTo(1);
        MailClient.Email chance = mail.sent().subList(before, mail.sent().size()).stream()
                .filter(e -> e.to().equals("kiran.l." + tag + "@gmail.com")).findFirst().orElseThrow();
        assertThat(chance.body()).contains("isn't counted against you", "short live exercise", "only need to do one");
        assertThat(firstInvite(kiran).getDueAt()).isAfter(java.time.Instant.now().plusSeconds(86400));
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isZero();

        // Missed again: closing as "assessment not completed" is proposed (not "failed"), and only sent once approved.
        due(firstInvite(kiran), -2 * 86400);
        String run = ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        assertThat((Integer) JsonPath.read(run, "$.proposed")).isEqualTo(1);
        String view = ok(RECRUITER, get("/api/v1/jobs/" + job + "/autopilot"), null);
        assertThat(JsonPath.<List<String>>read(view, "$.proposals[*].detail").get(0)).contains("Assessment not completed");
        before = mail.sent().size();
        call(post("/api/v1/autopilot/actions/" + JsonPath.<List<String>>read(view, "$.proposals[*].id").get(0) + "/approve").with(RECRUITER), null)
                .andExpect(status().isNoContent());
        MailClient.Email closing = mail.sent().get(before);
        assertThat(closing.body()).contains("assessment not completed", "not a judgement of your technical ability").doesNotContain("won't be moving forward");

        // Coffee Chat: a second chance too, but a timeout alone never leads to a rejection — it's flagged for a person.
        String chatJob = autopilotJob("Second Chance Chat", true);
        String nila = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + chatJob + "/applications"),
                "{\"name\":\"Nila Late\",\"email\":\"nila.l." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        ok(RECRUITER, post("/api/v1/jobs/" + chatJob + "/autopilot/run"), null);
        due(firstInvite(nila), -3600);
        ok(RECRUITER, post("/api/v1/jobs/" + chatJob + "/autopilot/run"), null);
        due(firstInvite(nila), -2 * 86400);
        String chatRun = ok(RECRUITER, post("/api/v1/jobs/" + chatJob + "/autopilot/run"), null);
        assertThat((Integer) JsonPath.read(chatRun, "$.proposed")).isZero();
        String chatView = ok(RECRUITER, get("/api/v1/jobs/" + chatJob + "/autopilot"), null);
        assertThat((List<String>) JsonPath.read(chatView, "$.activity[*].kind")).contains("SECOND_CHANCE", "FLAG").doesNotContain("REJECT");
    }

    @Test
    void anEvaluationSheetOnDemandCarriesTeamNotesAndGoesToTheChosenPeople() throws Exception {
        FakeMailClient mail = (FakeMailClient) mailClient;
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Sheet Java " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String tahir = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Tahir Sample\",\"email\":\"tahir.s." + tag + "@gmail.com\",\"stage\":\"SHORTLISTED\"}"), "$.id");
        ok(RECRUITER, post("/api/v1/applications/" + tahir + "/notes"), "{\"text\":\"Meet feedback from Kaiser: strong on Spring, good system design.\"}");

        // PIPE-52: hiring team only; the preview shows everything so far, including feedback that arrived as a note.
        call(get("/api/v1/applications/" + tahir + "/evaluation-sheet").with(user("reviewer@codewalnut.test")), null).andExpect(status().isForbidden());
        String preview = ok(RECRUITER, get("/api/v1/applications/" + tahir + "/evaluation-sheet"), null);
        assertThat((String) JsonPath.read(preview, "$.body")).contains("Tahir Sample", "Team notes", "strong on Spring",
                "no interview recommendation recorded in Grove yet");
        assertThat((List<String>) JsonPath.read(preview, "$.to")).containsExactly("recruiter@codewalnut.test");

        int before = mail.sent().size();
        ok(RECRUITER, post("/api/v1/applications/" + tahir + "/evaluation-sheet"), "{\"to\":[\"admin@codewalnut.test\",\"lead@codewalnut.test\"]}");
        assertThat(mail.sent().subList(before, mail.sent().size())).extracting(MailClient.Email::to)
                .containsExactly("admin@codewalnut.test", "lead@codewalnut.test");
        call(post("/api/v1/applications/" + tahir + "/evaluation-sheet").with(RECRUITER), "{\"to\":[]}").andExpect(status().isBadRequest());
    }

    @Test
    void assignsTheAiInterviewToAReviewerThenSendsTheCodingAssignmentAfterSelect() throws Exception {
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"),
                "{\"title\":\"Senior Java Developer " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        String meera = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"),
                "{\"name\":\"Meera Auto\",\"email\":\"meera.a." + tag + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
        ok(RECRUITER, put("/api/v1/jobs/" + job + "/autopilot"), """
                {"enabled":true,"resumeMin":0,"chatMin":70,"interviewMin":70,"rejectBelow":40,"coffeeChat":false,"aiInterview":true,
                 "needReviewer":true,"reviewers":["hiring.manager@codewalnut.test"],"codingTemplate":"REPAIR","codingRevision":"e88c2ab",
                 "codingReviewer":"hiring.manager@codewalnut.test","interviewers":[],
                 "skillMap":[{"skill":"React","email":"lead@codewalnut.test"},{"skill":"Java","email":"hiring.manager@codewalnut.test"}],
                 "fallbackInterviewer":"lead@codewalnut.test","schedulerEmail":null,
                 "interviewMinutes":45,"interviewersPerInterview":1,"pickBySkill":true,"rejectEnabled":true,"rejectAsk":true,
                 "notifyEmails":["recruiter@codewalnut.test"],"evaluationTo":["recruiter@codewalnut.test"],
                 "hireTo":["lead@codewalnut.test","admin@codewalnut.test"]}""");

        // The AI interview first; once it's scored, it goes to the chosen reviewer.
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        scoreChat(meera, 82);
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        String inviteId = JsonPath.read(ok(RECRUITER, get("/api/v1/applications/" + meera + "/tests"), null), "$[0].id");
        var invite = inviteRepository.findById(UUID.fromString(inviteId)).orElseThrow();
        assertThat(invite.getAssignedReviewerEmail()).isEqualTo("hiring.manager@codewalnut.test");
        // Nothing more until the reviewer decides.
        assertThat((Integer) JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null), "$.done")).isZero();

        // The reviewer says Select: the coding assignment goes out.
        verdictRepository.save(com.codewalnut.ats.domain.AiInterviewVerdict.builder().inviteId(invite.getId())
                .reviewerEmail("hiring.manager@codewalnut.test").reviewerName("Hiring Manager")
                .decision(com.codewalnut.ats.domain.AiInterviewVerdict.Decision.SELECT).build());
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        String coding = ok(RECRUITER, get("/api/v1/take-homes?jobId=" + job), null);
        assertThat((List<String>) JsonPath.read(coding, "$[*].template")).containsExactly("REPAIR");
        assertThat((List<Integer>) JsonPath.read(coding, "$[*].effortHours")).containsExactly(6);
        String saved = ok(RECRUITER, get("/api/v1/jobs/" + job + "/autopilot"), null);
        assertThat((List<String>) JsonPath.read(saved, "$.activity[*].kind")).contains("SEND_AI_INTERVIEW", "ASSIGN_REVIEW", "SEND_CODING");
        assertThat((List<String>) JsonPath.read(saved, "$.rules.skillMap[*].skill")).containsExactly("React", "Java");

        // The coding review says Hire: interview times are asked; Meera gives hers; the Meet is booked.
        var th = takeHomeRepository.findAll().stream().filter(h -> h.getApplicationId().toString().equals(meera)).findFirst().orElseThrow();
        th.setStatus(com.codewalnut.ats.domain.TakeHome.REVIEWED);
        th.setSubmittedAt(java.time.Instant.now());
        th.setVerdict("HIRE");
        takeHomeRepository.save(th);
        // INT-47: without a résumé nobody is asked to interview; a person is told once, and adding it is enough.
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        assertThat((List<?>) JsonPath.read(ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null), "$")).isEmpty();
        assertThat((List<String>) JsonPath.read(ok(RECRUITER, get("/api/v1/jobs/" + job + "/autopilot"), null),
                "$.activity[?(@.kind == 'FLAG')].detail")).singleElement().asString().contains("no résumé on file");
        resume(job, meera);
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        String requests = ok(RECRUITER, get("/api/v1/interview-requests?jobId=" + job), null);
        // PIPE-47: the Java row of the Skill → Interviewer table decides who interviews a Java candidate.
        assertThat((List<String>) JsonPath.read(requests, "$[0].interviewers[*].email")).containsExactly("hiring.manager@codewalnut.test");
        String link = JsonPath.read(requests, "$[0].candidateLink");
        String token = link.substring(link.indexOf("interview-window/") + "interview-window/".length());
        String day = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2).toString();
        call(post("/api/v1/public/interview-window/" + token), """
                {"windows":[{"date":"%s","from":"10:00","to":"12:00"}]}""".formatted(day)).andExpect(status().isOk());
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);

        // After the interview the panel says yes: the evaluation sheet goes to you, and (hire) to HR and the final round.
        var interview = interviewRepository.findByApplicationIdOrderByStartAtDesc(UUID.fromString(meera)).get(0);
        interview.setStartAt(java.time.Instant.now().minusSeconds(7200));
        interview.setEndAt(java.time.Instant.now().minusSeconds(3600));
        interviewRepository.save(interview);
        // INT-41: first the interviewer is asked for feedback, once.
        assertThat(interview.getRound()).isEqualTo(com.codewalnut.ats.domain.InterviewRound.IN_PERSON);
        int asks = ((FakeMailClient) mailClient).sent().size();
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        List<MailClient.Email> asked = ((FakeMailClient) mailClient).sent().stream().skip(asks)
                .filter(m -> m.subject().startsWith("Your feedback on Meera Auto")).toList();
        assertThat(asked).extracting(MailClient.Email::to).containsExactly("hiring.manager@codewalnut.test");
        assertThat(asked.get(0).body()).contains("interviews/" + interview.getId() + "/feedback");
        feedbackRepository.save(com.codewalnut.ats.domain.InterviewFeedback.builder().interviewId(interview.getId())
                .authorEmail("hiring.manager@codewalnut.test").authorName("Hiring Manager")
                .attendance(com.codewalnut.ats.domain.InterviewFeedback.Attendance.HELD)
                .recommendation(com.codewalnut.ats.domain.InterviewFeedback.Recommendation.YES)
                .strengths("Clear on Spring transactions").draft(false).submittedAt(java.time.Instant.now()).build());
        FakeMailClient mail = (FakeMailClient) mailClient;
        int before = mail.sent().size();
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        List<MailClient.Email> sheets = mail.sent().subList(before, mail.sent().size()).stream()
                .filter(m -> m.subject().contains("Recommended to hire")).toList();
        assertThat(sheets).extracting(MailClient.Email::to)
                .containsExactly("recruiter@codewalnut.test", "lead@codewalnut.test", "admin@codewalnut.test");
        assertThat(sheets.get(0).body()).contains("EVALUATION SHEET", "Meera Auto", "AI interview: 82/100", "Coding assignment",
                "Personal interview", "Clear on Spring transactions", "recommend HIRING");
        // Sent once.
        before = mail.sent().size();
        ok(RECRUITER, post("/api/v1/jobs/" + job + "/autopilot/run"), null);
        assertThat(mail.sent().subList(before, mail.sent().size())).noneMatch(m -> m.subject().contains("Recommended to hire"));

        // PIPE-49: the opening's dashboard and Meera's journey show every step.
        String dash = ok(RECRUITER, get("/api/v1/jobs/" + job + "/dashboard"), null);
        assertThat((Integer) JsonPath.read(dash, "$.total")).isEqualTo(1);
        assertThat((List<Integer>) JsonPath.read(dash, "$.funnel[?(@.key=='recommend')].count")).containsExactly(1);
        assertThat((List<Integer>) JsonPath.read(dash, "$.funnel[?(@.key=='codingHire')].count")).containsExactly(1);
        assertThat((String) JsonPath.read(dash, "$.rows[0].interview")).isEqualTo("Accepted");
        assertThat((String) JsonPath.read(dash, "$.rows[0].waitingOn")).isEqualTo("You (book the HR round)");
        String journey = ok(RECRUITER, get("/api/v1/applications/" + meera + "/journey"), null);
        assertThat((List<String>) JsonPath.read(journey, "$.events[*].title")).contains("AI interview sent", "AI interview taken: AI score 82",
                "Coding assignment sent", "Asked for in person interview times", "In person interview booked");
        call(get("/api/v1/jobs/" + job + "/dashboard").with(user("reviewer@codewalnut.test")), null).andExpect(status().isForbidden());
    }
}
