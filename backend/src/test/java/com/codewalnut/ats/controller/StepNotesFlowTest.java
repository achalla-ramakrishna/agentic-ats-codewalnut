package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.FakeMailReader;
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

/** PIPE-61: what was said and sent stands at the hiring step it belongs to. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class StepNotesFlowTest {

    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final RequestPostProcessor MANAGER = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor FINANCE = user("approver@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private FakeMailReader inbox;
    @Autowired
    private FakeMailClient outbox;
    @Autowired
    private AutopilotAccountRepository accounts;
    @Autowired
    private HiringCheckRepository checks;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private final String email = "nila.notes." + tag + "@gmail.com";
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
    private String app;

    @BeforeEach
    void candidate() throws Exception {
        clear();
        String job = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs"), "{\"title\":\"Notes " + tag + "\",\"hiringType\":\"INTERNAL\"}"), "$.id");
        app = JsonPath.read(ok(RECRUITER, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"Nila Notes\",\"email\":\"" + email
                + "\",\"stage\":\"SOURCED\"}"), "$.id");
    }

    @AfterEach
    void clear() {
        inbox.clear();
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

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(who, request, body, 200);
    }

    private String at(String path) {
        return "/api/v1/applications/" + app + path;
    }

    private List<Map<String, Object>> notes(String step) throws Exception {
        List<List<Map<String, Object>>> found = JsonPath.read(ok(RECRUITER, get(at("/journey")), null), "$.steps[?(@.key=='" + step + "')].notes");
        return found.get(0);
    }

    private List<String> texts(String step) throws Exception {
        return notes(step).stream().map(n -> n.get("how") + (Boolean.TRUE.equals(n.get("in")) ? " in: " : ": ") + n.get("text")).toList();
    }

    private void check() throws Exception {
        if (accounts.count() == 0) {
            accounts.save(AutopilotAccount.builder().email("hiring@codewalnut.test").refreshToken("not-used-in-tests").connectedBy("recruiter@codewalnut.test")
                    .connectedAt(Instant.now().minus(Duration.ofDays(1))).canRead(true).build());
        }
        checks.deleteAll();
        ok(RECRUITER, post("/api/v1/hiring-sync").param("now", "true"), null);
    }

    @Test
    void whatIsWrittenForAStepStandsThereNewestFirst() throws Exception {
        ok(RECRUITER, post(at("/contacts")), "{\"how\":\"CALL\",\"note\":\"Free on Friday\",\"step\":\"HR\"}");
        ok(RECRUITER, post(at("/notes")), "{\"text\":\"Asks about: remote days\",\"step\":\"HR\"}");
        ok(RECRUITER, put(at("/steps/AI_INTERVIEW")), "{\"status\":\"SKIPPED\",\"note\":\"Known from a referral\"}");
        ok(RECRUITER, put(at("/steps/CALL")), "{\"status\":\"PASSED\"}");

        assertThat(texts("HR")).containsExactly("Note: Asks about: remote days", "Call: Free on Friday");
        assertThat(texts("AI_INTERVIEW")).containsExactly("Note: Known from a referral");
        assertThat(texts("CALL")).isEmpty(); // a status alone is not a note
        assertThat(notes("HR").get(0).get("who")).isEqualTo("recruiter@codewalnut.test");
    }

    @Test
    void withoutAStepItStandsAtTheOneUnderWay() throws Exception {
        ok(RECRUITER, post(at("/notes")), "{\"text\":\"Before anything began\"}");
        assertThat(texts("CALL")).containsExactly("Note: Before anything began");

        ok(RECRUITER, post("/api/v1/take-homes"), "{\"applicationIds\":[\"" + app + "\"],\"template\":\"GREENFIELD\",\"effortHours\":4,\"dueDays\":2,\"email\":false}");
        ok(RECRUITER, post(at("/messages")), "{\"channel\":\"CANDIDATE\",\"subject\":\"How is it going?\",\"body\":\"Ask us anything\",\"sendEmail\":true}");
        assertThat(texts("CODING")).contains("Email: “How is it going?” Ask us anything");
        assertThat(texts("CALL")).containsExactly("Note: Before anything began");
    }

    @Test
    void interviewersAndFinanceNeitherReadNorWriteThem() throws Exception {
        String note = "{\"text\":\"x\",\"step\":\"HR\"}";
        String contact = "{\"how\":\"CALL\",\"note\":\"x\",\"step\":\"HR\"}";
        for (RequestPostProcessor who : List.of(INTERVIEWER, FINANCE)) {
            call(who, get(at("/journey")), null, 403);
            call(who, post(at("/notes")), note, 403);
            call(who, post(at("/contacts")), contact, 403);
        }
        // Hiring managers see the candidates and may note a call, but not write on the opening's behalf.
        ok(MANAGER, get(at("/journey")), null);
        call(MANAGER, post(at("/notes")), note, 403);
        ok(MANAGER, post(at("/contacts")), contact);
        assertThat(texts("HR")).containsExactly("Call: x");
        call(RECRUITER, post(at("/notes")), "{\"text\":\"x\",\"step\":\"LUNCH\"}", 400);
    }

    @Test
    void emailsBothWaysAreFiledAtTheStepTheyWereWrittenDuring() throws Exception {
        int mails = outbox.sent().size();
        inbox.addSent("a" + tag, email, "Hello from CodeWalnut", "Hi Nila,\n\nCan we talk on Monday?", now.minus(Duration.ofDays(10)));
        inbox.addSent("b" + tag, email, "CodeWalnut | Greenfield coding assignment", "Please build the search.", now.minus(Duration.ofDays(8)));
        inbox.add("c" + tag, "Nila <" + email + ">", "Re: Greenfield", "I have started.\n\nOn Sat, 19 Dec 2026 at 9:00, HR <hr@example.com> wrote:\n> Please build",
                now.minus(Duration.ofDays(6)), Map.of());
        inbox.addSent("d" + tag, "Nila <" + email + ">, " + email, "Next round", "The office is in Bengaluru. Your salary would be 12 lakhs. See you there.",
                now.minus(Duration.ofDays(1)));
        inbox.add("e" + tag, email, "Re: Next round", "See you on Tuesday at 4 pm.", now.minus(Duration.ofHours(2)), Map.of());
        inbox.addSentByApp("f" + tag, email, "Your interview", "Sent by the app", now.minus(Duration.ofHours(1)));

        check();
        assertThat(texts("CALL")).containsExactly("Email: “Hello from CodeWalnut” Hi Nila,\nCan we talk on Monday?");
        assertThat(texts("CODING")).containsExactly("Email in: “Re: Next round” See you on Tuesday at 4 pm.",
                "Email: “Next round” The office is in Bengaluru. See you there.", "Email in: “Re: Greenfield” I have started.");
        assertThat(Instant.parse((String) notes("CODING").get(2).get("at"))).isEqualTo(now.minus(Duration.ofDays(6)));
        assertThat(notes("CODING").get(0).get("who")).isEqualTo("Nila Notes");

        check(); // each email once
        assertThat(notes("CODING")).hasSize(3);
        assertThat(outbox.sent()).hasSize(mails);
    }

    @Test
    void otherPeoplesEmailsLeaveNoTrace() throws Exception {
        inbox.addSent("p" + tag, "friend." + tag + "@example.com", "Dinner " + tag, "At eight?", now.minus(Duration.ofDays(1)));
        inbox.add("q" + tag, "friend." + tag + "@example.com", "Holiday " + tag, "Photos", now.minus(Duration.ofDays(7)), Map.of());
        check();
        String kept = ok(RECRUITER, get("/api/v1/autopilot/inbox"), null);
        assertThat(kept).doesNotContain("Dinner " + tag).doesNotContain("Holiday " + tag);
        for (String step : List.of("CALL", "CODING", "HR")) {
            assertThat(notes(step)).isEmpty();
        }
    }
}
