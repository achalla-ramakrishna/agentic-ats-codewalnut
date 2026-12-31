package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.CalendarClient.Guest;
import com.codewalnut.ats.client.CalendarClient.Meeting;
import com.codewalnut.ats.client.FakeCalendarClient;
import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.FakeMailReader;
import com.codewalnut.ats.client.FakeMeetRecords;
import com.codewalnut.ats.client.MeetRecords.Person;
import com.codewalnut.ats.domain.AutopilotAccount;
import com.codewalnut.ats.repository.AutopilotAccountRepository;
import com.codewalnut.ats.repository.HiringCheckRepository;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** PIPE-60, ASMT-57, INT-55: the app brings itself up to date from the connected mailbox and calendar. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class HiringSyncFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final String SYNC = "/api/v1/hiring-sync";
    private static final String ORGANIZER = "hiring-bot@codewalnut.test";
    private static final String ASKED = "interviewer@codewalnut.test";
    private static final String SUBJECT = "CodeWalnut | Java Full Stack coding exercise";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private FakeMailReader inbox;
    @Autowired
    private FakeMailClient outbox;
    @Autowired
    private FakeCalendarClient calendar;
    @Autowired
    private FakeMeetRecords meets;
    @Autowired
    private AutopilotAccountRepository accounts;
    @Autowired
    private HiringCheckRepository checks;
    @Autowired
    private com.codewalnut.ats.repository.AutopilotMailRepository mails;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
    private String job;
    private AutopilotAccount account;

    @BeforeEach
    void connected() throws Exception {
        inbox.clear();
        calendar.clearMeetings();
        checks.deleteAll();
        accounts.deleteAll();
        account = accounts.save(AutopilotAccount.builder().email(ORGANIZER).refreshToken("not-used-in-tests").connectedBy("recruiter@codewalnut.test")
                .connectedAt(Instant.now().minus(Duration.ofDays(1))).canRead(true).canSeeMeets(true).build());
        job = JsonPath.read(ok(post("/api/v1/jobs"), "{\"title\":\"Sync " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
    }

    @AfterEach
    void disconnected() {
        inbox.clear();
        calendar.clearMeetings();
        checks.deleteAll();
        accounts.deleteAll();
    }

    private String call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body, int expected) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var result = mockMvc.perform(request.with(who).with(csrf()));
        return (expected == 200 ? result.andExpect(status().is2xxSuccessful()) : result.andExpect(status().is(expected)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String ok(MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(RECRUITER, request, body, 200);
    }

    private String email(String name) {
        return name.toLowerCase() + ".sync." + tag + "@gmail.com";
    }

    private String candidate(String name) throws Exception {
        return JsonPath.read(ok(post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"" + name + "\",\"email\":\"" + email(name)
                + "\",\"stage\":\"SOURCED\"}"), "$.id");
    }

    /** As if the last check was long ago. */
    private String check() throws Exception {
        checks.deleteAll();
        return ok(post(SYNC), null);
    }

    private static List<String> texts(String state) {
        return JsonPath.read(state, "$.changes[*].text");
    }

    private Meeting meeting(String id, String title, Instant start, int minutes, String reply, String candidate, String... colleagues) {
        List<Guest> guests = new java.util.ArrayList<>(List.of(new Guest(ORGANIZER, "accepted", false), new Guest(candidate, reply, false)));
        for (String c : colleagues) {
            guests.add(new Guest(c, "accepted", false));
        }
        return new Meeting(id + tag, title, false, start, start.plus(Duration.ofMinutes(minutes)), "Asia/Kolkata", "https://meet.google.com/" + id + tag,
                "https://calendar.google.com/" + id, ORGANIZER, now, guests);
    }

    private String interviews(String app) throws Exception {
        return ok(get("/api/v1/applications/" + app + "/interviews"), null);
    }

    private String stage(String app) throws Exception {
        return JsonPath.read(ok(get("/api/v1/applications/" + app), null), "$.stage");
    }

    /** PIPE-76: whoever came from a job portal has no résumé here; the one they answer with goes on their page. Letters and identity papers don't. */
    @Test
    void theResumeACandidateSendsBackIsKept() throws Exception {
        String sent = candidate("Resume");
        String papers = candidate("Papers");
        byte[] pdf = "%PDF-1.4 example".getBytes(StandardCharsets.UTF_8);
        inbox.add("r1" + tag, email("Resume"), "Re: Your application at CodeWalnut", "Please find my résumé attached.", now, Map.of("Resume_Sample.pdf", pdf));
        inbox.add("r2" + tag, email("Papers"), "Re: Your application at CodeWalnut", "Here you are.", now, Map.of("Aadhaar.pdf", pdf));
        assertThat(texts(check())).contains("Resume sent their résumé; it is on their page.").noneMatch(t -> t.startsWith("Papers sent their résumé"));
        assertThat((List<String>) JsonPath.read(ok(get("/api/v1/applications/" + sent), null), "$.documents")).containsExactly("ORIGINAL_RESUME");
        assertThat((List<String>) JsonPath.read(ok(get("/api/v1/applications/" + papers), null), "$.documents")).isEmpty();

        // The first one stays; a newer one is for a person to choose.
        inbox.add("r3" + tag, email("Resume"), "My new CV", "A newer one.", now, Map.of("cv.pdf", pdf));
        assertThat(texts(check())).anyMatch(t -> t.startsWith("Resume wrote")).noneMatch(t -> t.startsWith("Resume sent their résumé"));
        String candidate = JsonPath.read(ok(get("/api/v1/applications/" + sent), null), "$.candidateId");
        assertThat((List<String>) JsonPath.read(ok(get("/api/v1/candidates/" + candidate + "/documents"), null), "$[*].fileName")).containsExactly("Resume_Sample.pdf");
    }

    @Test
    void assignmentsSentByHandAndWorkHandedInAreRecordedOnceAndNobodyIsEmailed() throws Exception {
        candidate("Quiet");
        candidate("Pull");
        candidate("Older");
        int mails = outbox.sent().size();
        inbox.addSent("s1" + tag, "Quiet <" + email("Quiet") + ">, " + email("Pull"), SUBJECT, "Please build the search.", now.minus(Duration.ofDays(6)));
        inbox.addSent("s2" + tag, email("Older"), "CodeWalnut | Brownfield coding assignment", "Please repair the app.", now.minus(Duration.ofDays(9)));
        inbox.addSent("s3" + tag, email("Pull"), "CodeWalnut | Coding assignment feedback", "Thank you.", now.minus(Duration.ofDays(1)));
        inbox.add("i1" + tag, "Pull <" + email("Pull") + ">", "Re: " + SUBJECT, "Done: https://github.com/example/catalog-" + tag + "/pull/1\n\nOn Mon, 21 Dec 2026 at 9:00, HR <hr@example.com> wrote:\n> Please",
                now.minus(Duration.ofHours(5)), Map.of());
        inbox.add("i2" + tag, "Older <" + email("Older") + ">", "Re: CodeWalnut | Brownfield coding assignment", "My repository: https://github.com/example/older-" + tag,
                now.minus(Duration.ofDays(6)), Map.of());
        inbox.add("i3" + tag, "Someone <someone." + tag + "@example.com>", "Re: " + SUBJECT, "https://github.com/example/else-" + tag + "/pull/2", now, Map.of());

        String state = check();
        assertThat(texts(state)).contains("Quiet was sent the coding assignment by email.", "Pull was sent the coding assignment by email.",
                "Pull handed in the coding assignment by email.", "Older handed in the coding assignment by email.",
                "someone." + tag + "@example.com sent their coding assignment, but no candidate has this email address.");
        assertThat((String) JsonPath.read(state, "$.problem")).isNull();
        assertThat(outbox.sent()).hasSize(mails);

        String flow = ok(get("/api/v1/hiring-flow").param("jobId", job), null);
        assertThat((Integer) JsonPath.read(flow, "$.coding.sent")).isEqualTo(3);
        assertThat((Integer) JsonPath.read(flow, "$.coding.handedIn")).isEqualTo(2);
        String list = ok(get("/api/v1/take-homes").param("jobId", job), null);
        assertThat(JsonPath.<List<String>>read(list, "$[?(@.candidateName=='Older')].template")).containsExactly("REPAIR");
        assertThat(JsonPath.<List<String>>read(list, "$[?(@.candidateName=='Pull')].prUrl")).containsExactly("https://github.com/example/catalog-" + tag + "/pull/1");
        assertThat(Instant.parse(JsonPath.<List<String>>read(list, "$[?(@.candidateName=='Older')].submittedAt").get(0))).isEqualTo(now.minus(Duration.ofDays(6)));

        // Each email once; a repository never replaces the pull request, a newer pull request does.
        inbox.add("i4" + tag, email("Pull"), "Re: " + SUBJECT, "My solution https://github.com/example/copy-" + tag, now.minus(Duration.ofHours(4)), Map.of());
        assertThat(texts(check())).noneMatch(t -> t.contains("handed in") || t.contains("was sent"));
        inbox.add("i5" + tag, email("Pull"), "Re: " + SUBJECT, "Sorry, this one: https://github.com/example/catalog-" + tag + "/pull/2", now.minus(Duration.ofHours(3)), Map.of());
        check();
        list = ok(get("/api/v1/take-homes").param("jobId", job), null);
        assertThat(JsonPath.<List<String>>read(list, "$[?(@.candidateName=='Pull')].prUrl")).containsExactly("https://github.com/example/catalog-" + tag + "/pull/2");
        assertThat(outbox.sent()).hasSize(mails);
    }

    @Test
    void anAssignmentTheAppSentIsHandedInByReplyingToo() throws Exception {
        String app = candidate("Replier");
        ok(post("/api/v1/take-homes"), "{\"applicationIds\":[\"" + app + "\"],\"template\":\"GREENFIELD\",\"effortHours\":4,\"dueDays\":2,\"email\":true}");
        inbox.add("r1" + tag, email("Replier"), "Re: Coding assignment from CodeWalnut", "Here: https://github.com/example/r-" + tag + "/pull/1", Instant.now().plusSeconds(5), Map.of());
        check();
        String list = ok(get("/api/v1/take-homes").param("jobId", job), null);
        assertThat(JsonPath.<List<String>>read(list, "$[*].status")).containsExactly("SUBMITTED");
        assertThat(JsonPath.<List<Boolean>>read(list, "$[*].outside")).containsExactly(false);
    }

    @Test
    void askingForMoreTimeIsFlaggedButNotAnsweredWhileTheAutopilotIsOff() throws Exception {
        String app = candidate("Busy");
        int mails = outbox.sent().size();
        inbox.add("t1" + tag, email("Busy"), "Re: Your AI Coffee Chat", "Could I please get a couple of days more to finish?", Map.of());
        assertThat(texts(check())).contains("Busy asks for more time.");
        assertThat(outbox.sent()).hasSize(mails);
        assertThat(ok(get("/api/v1/applications/" + app + "/history"), null)).contains("Email from Busy");
    }

    /** PIPE-71: what a candidate asks by email is the first thing on Home until somebody has answered them. */
    @Test
    void whoAsksSomethingByEmailIsFirstOnHomeUntilTheyAreAnswered() throws Exception {
        String app = candidate("Asker");
        String day = "/api/v1/home/start-of-day";
        inbox.add("q1" + tag, email("Asker"), "Re: Your AI Coffee Chat", "Could I please get a couple of days more to finish?", now.minus(Duration.ofHours(3)), Map.of());
        check();
        String home = ok(get(day).param("jobId", job), null);
        assertThat((String) JsonPath.read(home, "$.closest.people[0].why[0]")).isEqualTo("Asks for more time.");
        assertThat((String) JsonPath.read(home, "$.closest.people[0].action")).isEqualTo("Answer");
        assertThat((String) JsonPath.read(home, "$.closest.people[0].link")).isEqualTo("/candidates/" + app);

        // Written before they asked: that is no answer. Then one from the mailbox, after it.
        inbox.addSent("a1" + tag, email("Asker"), "Your AI Coffee Chat", "Please take it this week.", now.minus(Duration.ofHours(5)));
        check();
        assertThat(JsonPath.<List<String>>read(ok(get(day).param("jobId", job), null), "$.closest.people[*].name")).containsExactly("Asker");
        inbox.addSent("a2" + tag, email("Asker"), "Re: Your AI Coffee Chat", "You have until Monday.", now.minus(Duration.ofHours(1)));
        check();
        assertThat(JsonPath.<List<String>>read(ok(get(day).param("jobId", job), null), "$.closest.people[*].name")).isEmpty();
    }

    @Test
    void interviewsBookedInTheCalendarAreBookedMovedDeclinedAndCancelledHereToo() throws Exception {
        String app = candidate("Tara");
        int invites = calendar.created().size();
        int changed = calendar.updated().size();
        int removed = calendar.cancelled().size();
        int mails = outbox.sent().size();
        Instant start = now.plus(Duration.ofDays(2));
        calendar.put(meeting("tech", "CodeWalnut | Technical interview with Tara", start, 45, "needsAction", email("Tara"), "interviewer@codewalnut.test"));
        calendar.put(meeting("team", "Team huddle", start, 30, "accepted", "outsider@example.com"));

        assertThat(texts(check())).anyMatch(t -> t.startsWith("Tara: In person interview booked for "));
        String list = interviews(app);
        assertThat(JsonPath.<List<String>>read(list, "$[*].round")).containsExactly("IN_PERSON");
        assertThat(JsonPath.<List<String>>read(list, "$[0].interviewers")).containsExactly("interviewer@codewalnut.test"); // not whoever arranged it
        assertThat(stage(app)).isEqualTo("SELECTED_FOR_INTERVIEW");
        assertThat(call(INTERVIEWER, get("/api/v1/interviews"), null, 200)).contains("Tara");

        // The same meeting again changes nothing; moved, it moves here.
        assertThat(texts(check())).isEmpty();
        calendar.put(meeting("tech", "CodeWalnut | Technical interview with Tara", start.plus(Duration.ofDays(1)), 45, "declined", email("Tara"), "interviewer@codewalnut.test"));
        String state = check();
        assertThat(texts(state)).anyMatch(t -> t.contains("Tara: In person interview moved from ")).anyMatch(t -> t.startsWith("Tara declined the invitation"));
        list = interviews(app);
        assertThat(JsonPath.<List<String>>read(list, "$[*].status")).containsExactly("SCHEDULED");
        assertThat(Instant.parse(JsonPath.read(list, "$[0].startAt"))).isEqualTo(start.plus(Duration.ofDays(1)));
        assertThat((String) JsonPath.read(list, "$[0].candidateReply")).isEqualTo("declined");

        calendar.put(new Meeting("tech" + tag, null, true, null, null, null, null, null, null, now, List.of()));
        assertThat(texts(check())).anyMatch(t -> t.contains("was cancelled"));
        assertThat(JsonPath.<List<String>>read(interviews(app), "$[*].status")).containsExactly("CANCELLED");
        assertThat(calendar.created()).hasSize(invites); // it only reads the calendar
        assertThat(calendar.updated()).hasSize(changed);
        assertThat(calendar.cancelled()).hasSize(removed);
        assertThat(outbox.sent()).hasSize(mails);
    }

    @Test
    void whatWasHeldSaysWhoJoinedAndWaitsForAPersonToSayHowItWent() throws Exception {
        String app = candidate("Hari");
        String marked = candidate("Mary");
        String gone = candidate("Gopal");
        ok(patch("/api/v1/applications/" + gone + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Not a fit\"}");
        // Said before the calendar was read: it stands.
        ok(put("/api/v1/applications/" + marked + "/steps/CALL"), "{\"status\":\"PASSED\"}");
        Instant start = now.minus(Duration.ofDays(8)); // the last days wait in the progress of the day (PIPE-67)
        calendar.put(meeting("call", "CodeWalnut | 15-minute introductory discussion - Hari", start, 15, "accepted", email("Hari"), ASKED));
        calendar.put(meeting("mary", "CodeWalnut introductory call | Java", start, 15, "accepted", email("Mary"), ASKED));
        calendar.put(meeting("gone", "CodeWalnut introductory call | Java", start, 15, "accepted", email("Gopal")));
        meets.held("https://meet.google.com/call" + tag, new Person("Hari K", Duration.ofMinutes(14)), new Person("Dev Recruiter", Duration.ofMinutes(16)));

        String state = check();
        assertThat(texts(state)).anyMatch(t -> t.startsWith("Hari: 15 min call was on ")).anyMatch(t -> t.contains("Hari, 15 min call") && t.contains("joined by Hari K (14 min), Dev Recruiter (16 min)."))
                .anyMatch(t -> t.contains("Mary, 15 min call") && t.contains("nobody joined"));
        assertThat(interviews(gone)).isEqualTo("[]"); // someone who left the process isn't brought back
        assertThat(stage(app)).isEqualTo("SOURCED"); // no result of its own

        // Whoever took the call is asked how it went, unless the team already said so.
        String due = call(user(ASKED), get("/api/v1/interviews/feedback-due"), null, 200);
        assertThat(JsonPath.<List<String>>read(due, "$[*].applicationId")).contains(app).doesNotContain(marked);

        String recent = ok(get("/api/v1/interviews/recent"), null);
        assertThat(JsonPath.<List<Boolean>>read(recent, "$[?(@.interview.applicationId=='" + app + "')].settled")).containsExactly(false);
        assertThat(JsonPath.<List<String>>read(recent, "$[?(@.interview.applicationId=='" + app + "')].interview.joined")).containsExactly("Hari K (14 min), Dev Recruiter (16 min)");
        assertThat(JsonPath.<List<Boolean>>read(recent, "$[?(@.interview.applicationId=='" + marked + "')].settled")).containsExactly(true);
        assertThat(JsonPath.<List<String>>read(ok(get("/api/v1/home"), null), "$.groups[?(@.kind=='RESULTS')].items[*].title")).contains("Hari").doesNotContain("Mary");

        ok(put("/api/v1/applications/" + app + "/steps/CALL"), "{\"status\":\"PASSED\"}");
        assertThat(JsonPath.<List<Boolean>>read(ok(get("/api/v1/interviews/recent"), null), "$[?(@.interview.applicationId=='" + app + "')].settled")).containsExactly(true);
    }

    /** INT-55: only an interviewer takes an in person interview; what the hiring team holds is the 15 min call. */
    @Test
    void whatTheHiringTeamHoldsIsThe15MinCallWhateverItIsCalled() throws Exception {
        String mine = candidate("Mina");
        String outside = candidate("Otto");
        Instant start = now.plus(Duration.ofDays(2));
        calendar.put(meeting("mine", "Interview with Mina", start, 60, "accepted", email("Mina"), "recruiter@codewalnut.test"));
        calendar.put(meeting("outside", "Technical interview with Otto", start, 60, "accepted", email("Otto"), "recruiter@codewalnut.test", "architect." + tag + "@codewalnut.test"));
        assertThat(texts(check())).anyMatch(t -> t.startsWith("Mina: 15 min call booked for ")).anyMatch(t -> t.startsWith("Otto: In person interview booked for "));
        assertThat(JsonPath.<List<String>>read(interviews(mine), "$[*].round")).containsExactly("SCREENING");
        assertThat(stage(mine)).isEqualTo("SOURCED");
        assertThat(JsonPath.<List<String>>read(interviews(outside), "$[*].round")).containsExactly("IN_PERSON"); // someone who isn't in the app
        assertThat(stage(outside)).isEqualTo("SELECTED_FOR_INTERVIEW");

        // An interviewer joins the invitation: now it is one.
        calendar.put(meeting("mine", "Interview with Mina", start, 60, "accepted", email("Mina"), "recruiter@codewalnut.test", ASKED));
        assertThat(texts(check())).anyMatch(t -> t.startsWith("Mina: The meeting on ") && t.endsWith(" is the in person interview, not the 15 min call."));
        assertThat(JsonPath.<List<String>>read(interviews(mine), "$[*].round")).containsExactly("IN_PERSON");
        assertThat(stage(mine)).isEqualTo("SELECTED_FOR_INTERVIEW");
        assertThat(texts(check())).isEmpty();
    }

    /** INT-55: those kept as an in person interview before are put right too, also when the calendar isn't read that far back. */
    @Test
    void anOldCallKeptAsAnInterviewIsPutRightWithTheStageItMoved() throws Exception {
        String lead = "lead." + tag + "@codewalnut.test";
        String app = candidate("Olga");
        String chosen = candidate("Cora");
        ok(patch("/api/v1/applications/" + chosen + "/stage"), "{\"stage\":\"SELECTED_FOR_INTERVIEW\",\"note\":\"Good code\"}");
        Instant start = now.minus(Duration.ofDays(3));
        calendar.put(meeting("first", "CodeWalnut introductory call | Java", start.minus(Duration.ofDays(1)), 15, "accepted", email("Olga"), "recruiter@codewalnut.test"));
        calendar.put(meeting("old", "Interview with Olga", start, 60, "accepted", email("Olga"), lead));
        calendar.put(meeting("chosen", "Interview with Cora", start, 60, "accepted", email("Cora"), lead));
        meets.held("https://meet.google.com/first" + tag, new Person("Olga", Duration.ofMinutes(12)));
        check();
        assertThat(stage(app)).isEqualTo("SELECTED_FOR_INTERVIEW");

        call(user("admin@codewalnut.test"), post("/api/v1/users"), "{\"email\":\"" + lead + "\",\"name\":\"Lead\",\"roles\":[\"RECRUITER\"]}", 200);
        calendar.clearMeetings();
        int mails = outbox.sent().size();
        assertThat(texts(check())).anyMatch(t -> t.startsWith("Olga: The meeting on ") && t.endsWith(" is the 15 min call, not the in person interview."));
        assertThat(JsonPath.<List<String>>read(interviews(app), "$[*].round")).containsOnly("SCREENING");
        assertThat(stage(app)).isEqualTo("SOURCED");
        assertThat(stage(chosen)).isEqualTo("SELECTED_FOR_INTERVIEW"); // somebody chose her: that stays
        assertThat(outbox.sent()).hasSize(mails);
        // The first call took place, so the second one, which nobody joined, doesn't undo it.
        String steps = ok(get("/api/v1/applications/" + app + "/journey"), null);
        assertThat(JsonPath.<List<String>>read(steps, "$.steps[?(@.key=='CALL')].result")).noneMatch(r -> r.startsWith("Nobody"));
        assertThat(JsonPath.<List<String>>read(steps, "$.steps[?(@.key=='IN_PERSON')].state")).containsExactly("NEXT");
        assertThat(texts(check())).isEmpty();
    }

    /** INT-55, PIPE-67: after a call of the hiring team, Home asks for the step that comes next and not for the HR round. */
    @Test
    void homeGoesOnFromTheCallAndNotFromAnInterview() throws Exception {
        String called = candidate("Cleo");
        String coded = candidate("Dora");
        Instant sent = now.minus(Duration.ofDays(3));
        ok(put("/api/v1/applications/" + coded + "/steps/CALL"), "{\"status\":\"PASSED\"}");
        ok(post("/api/v1/take-homes/recorded"), "{\"template\":\"GREENFIELD\",\"assignments\":[{\"applicationId\":\"" + coded + "\",\"sentAt\":\"" + sent
                + "\",\"handedInAt\":\"" + sent.plus(Duration.ofDays(1)) + "\",\"url\":\"https://github.com/example/dora-" + tag + "/pull/1\"}]}");
        Instant start = now.minus(Duration.ofHours(30));
        calendar.put(meeting("cleo", "Interview with Cleo", start, 45, "accepted", email("Cleo"), "recruiter@codewalnut.test"));
        calendar.put(meeting("dora", "Interview with Dora", start, 45, "accepted", email("Dora"), "recruiter@codewalnut.test"));
        meets.held("https://meet.google.com/cleo" + tag, new Person("Cleo", Duration.ofMinutes(20)), new Person("Dev Recruiter", Duration.ofMinutes(21)));
        meets.held("https://meet.google.com/dora" + tag, new Person("Dora", Duration.ofMinutes(22)), new Person("Dev Recruiter", Duration.ofMinutes(22)));
        check();
        String home = ok(get("/api/v1/home/progress"), null);
        assertThat(row(home, called, "status")).containsExactly("15 min call done");
        assertThat(row(home, coded, "status")).containsExactly("Coding assignment received");
        assertThat(JsonPath.<List<List<String>>>read(home, "$..people[?(@.applicationId=='" + coded + "')].next")).allSatisfy(n -> assertThat(n).contains("You decide: in person interview or reject"));
        assertThat(row(home, called, "what[*]")).isNotEmpty().noneMatch(d -> d.startsWith("In person interview")).anyMatch(d -> d.startsWith("15 min call"));
    }

    private static List<String> row(String home, String app, String what) {
        return JsonPath.<List<String>>read(home, "$..people[?(@.applicationId=='" + app + "')]." + what).stream().distinct().toList();
    }

    @Test
    void anInterviewRecordedByHandIsLinkedInsteadOfListedTwice() throws Exception {
        String app = candidate("Hand");
        Instant start = now.minus(Duration.ofDays(1));
        ok(post("/api/v1/applications/" + app + "/interviews/log"), "{\"startAt\":\"" + start.plus(Duration.ofMinutes(10))
                + "\",\"durationMinutes\":45,\"timeZone\":\"Asia/Kolkata\",\"interviewerEmails\":[\"interviewer@codewalnut.test\"],\"round\":\"IN_PERSON\"}");
        calendar.put(meeting("hand", "Technical discussion - Hand", start, 45, "accepted", email("Hand")));
        check();
        String list = interviews(app);
        assertThat(JsonPath.<List<String>>read(list, "$[*].startAt")).containsExactly(start.toString());
        assertThat(JsonPath.<List<String>>read(list, "$[0].interviewers")).containsExactly("interviewer@codewalnut.test");
    }

    @Test
    void openingTheAppChecksAtMostEveryTenMinutesAndOnlyWhatIsAllowed() throws Exception {
        String first = ok(post(SYNC), null);
        assertThat((String) JsonPath.read(first, "$.checkedAt")).isNotNull();
        assertThat((Boolean) JsonPath.read(first, "$.running")).isFalse();
        candidate("Later");
        inbox.add("l1" + tag, email("Later"), "Hello", "I have a question about the role.", Map.of());
        assertThat(ok(post(SYNC), null)).isEqualTo(first); // too soon
        assertThat(ok(post(SYNC).param("now", "true"), null)).isEqualTo(first); // a minute, when someone asks

        // Connected again: read at once. Without the inbox, only the calendar is read.
        account.setCanRead(false);
        account.setCanSeeMeets(false);
        account.setConnectedAt(Instant.now());
        account = accounts.save(account);
        String again = ok(post(SYNC), null);
        assertThat((String) JsonPath.read(again, "$.checkedAt")).isNotEqualTo(JsonPath.read(first, "$.checkedAt"));
        assertThat((Boolean) JsonPath.read(again, "$.readsMail")).isFalse();
        assertThat(texts(again)).isEmpty();

        accounts.deleteAll();
        assertThat((Boolean) JsonPath.read(ok(get(SYNC), null), "$.connected")).isFalse();
    }

    @Test
    void aCalendarThatCannotBeReadIsSaidAndTheEmailsStillCount() throws Exception {
        candidate("Mona");
        inbox.add("m1" + tag, email("Mona"), "Hello", "I have a question about the role.", Map.of());
        calendar.setConnected(false);
        try {
            String state = check();
            assertThat((String) JsonPath.read(state, "$.problem")).startsWith("Meetings: Google doesn't allow it any more");
            assertThat(texts(state)).anyMatch(t -> t.startsWith("Mona wrote: "));
        } finally {
            calendar.setConnected(true);
        }
    }

    /** INT-58: the copy of an interviewer's email a colleague had the app send carries a résumé, but nobody applied. */
    @Test
    void aCopyOfTheAppsOwnEmailIsNotAnApplication() throws Exception {
        String id = "copy-" + tag;
        inbox.addCopyFromApp(id, "hiring.manager@codewalnut.test", "Your interview with Asha Sync: Sync " + tag, "Résumé: attached",
                java.util.Map.of("asha.pdf", "%PDF-1.4 résumé".getBytes(StandardCharsets.UTF_8)));
        assertThat(texts(check())).noneMatch(t -> t.contains("Asha"));
        assertThat(mails.findAll()).filteredOn(m -> m.getMessageId().equals(id)).singleElement()
                .satisfies(m -> assertThat(m.getOutcome()).endsWith("by this app; skipped."));
        assertThat((List<?>) JsonPath.read(ok(get("/api/v1/jobs/" + job + "/applications"), null), "$")).isEmpty();
    }

    /** PIPE-60: with nobody signed in, every hour of the working day in India. */
    @Test
    void itChecksEveryHourOfTheWorkingDay(@Autowired org.springframework.core.env.Environment settings) {
        var times = org.springframework.scheduling.support.CronExpression.parse(settings.getRequiredProperty("ats.hiring-sync.cron"));
        var at = java.time.LocalDateTime.of(2026, 1, 5, 0, 0);
        List<String> day = new java.util.ArrayList<>();
        for (at = times.next(at); at.getDayOfMonth() == 5; at = times.next(at)) {
            day.add(at.toLocalTime().toString());
        }
        assertThat(day).containsExactly("09:30", "10:30", "11:30", "12:30", "13:30", "14:30", "15:30", "16:30", "17:30", "18:30");
        assertThat(at.toString()).isEqualTo("2026-01-06T09:30"); // not at night
    }

    @Test
    void onlyTheHiringTeamSeesAndStartsIt() throws Exception {
        call(INTERVIEWER, get(SYNC), null, 403);
        call(INTERVIEWER, post(SYNC), null, 403);
        assertThat(checks.count()).isZero();
        ok(get(SYNC), null);
        assertThat(checks.count()).isZero(); // looking doesn't start one
    }
}
