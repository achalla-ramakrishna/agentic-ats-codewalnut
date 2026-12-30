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
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** OFR-10…OFR-15: HR makes the offer, Finance approves it, HR sends it. Fake people and figures only. */
@SpringBootTest
@AutoConfigureMockMvc
class OfferFlowTest {

    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HM = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");
    private static final RequestPostProcessor REVIEWER = user("reviewer@codewalnut.test");
    private static final RequestPostProcessor HR = user("people@codewalnut.test");
    private static final RequestPostProcessor FINANCE = user("approver@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MailClient mailClient;
    @Autowired
    private JdbcTemplate jdbc;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);
    private String app;

    @BeforeEach
    void candidate() throws Exception {
        app = apply("INTERNAL", null);
    }

    @AfterEach
    void gmailBack() {
        mail().setConnected(true);
        mail().setFailing(false);
    }

    private FakeMailClient mail() {
        return (FakeMailClient) mailClient;
    }

    private String apply(String hiringType, String client) throws Exception {
        String job = JsonPath.read(ok(ADMIN, post("/api/v1/jobs"), "{\"title\":\"React Developer " + tag + "\",\"hiringType\":\"" + hiringType + "\""
                + (client == null ? "" : ",\"clientId\":\"" + client + "\"") + "}"), "$.id");
        return JsonPath.read(ok(ADMIN, post("/api/v1/jobs/" + job + "/applications"), "{\"name\":\"Asha Offer\",\"email\":\"asha.o." + tag
                + UUID.randomUUID().toString().substring(0, 4) + "@gmail.com\",\"stage\":\"SCREENING\"}"), "$.id");
    }

    private ResultActions call(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request.with(who).with(csrf()));
    }

    private String ok(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body) throws Exception {
        return call(who, request, body).andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String refused(RequestPostProcessor who, MockHttpServletRequestBuilder request, String body, int status) throws Exception {
        return call(who, request, body).andExpect(status().is(status)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** An HR round that happened, with HR's decision. */
    private void hrRound(String decision) throws Exception {
        String id = JsonPath.read(ok(RECRUITER, post("/api/v1/applications/" + app + "/interviews/log"), "{\"startAt\":\""
                + Instant.now().minus(Duration.ofHours(2)) + "\",\"durationMinutes\":30,\"timeZone\":\"Asia/Kolkata\","
                + "\"interviewerEmails\":[\"people@codewalnut.test\"],\"round\":\"HR\"}"), "$.id");
        ok(HR, put("/api/v1/interviews/" + id + "/feedback"), "{\"attendance\":\"HELD\",\"ratings\":[{\"competency\":\"Communication\",\"rating\":3}],"
                + "\"recommendation\":\"" + decision + "\",\"reason\":\"Expectations fit\",\"hr\":{\"expectedPay\":\"12 to 13 lakh\",\"noticePeriod\":\"30 days\"}}");
    }

    private static String offer(long fixed) {
        return "{\"jobTitle\":\"React Developer\",\"fixedPay\":" + fixed + ",\"variablePay\":100000,\"joiningDate\":\""
                + LocalDate.now().plusDays(40) + "\",\"replyBy\":\"" + LocalDate.now().plusDays(7) + "\",\"noteForFinance\":\"Within the band\"}";
    }

    private String made(RequestPostProcessor who) throws Exception {
        return JsonPath.read(ok(who, post("/api/v1/applications/" + app + "/offers"), offer(1_250_000)), "$.offer.id");
    }

    private String submit(RequestPostProcessor who, String id) throws Exception {
        return JsonPath.read(ok(who, post("/api/v1/offers/" + id + "/submit"), null), "$.submittedAt");
    }

    private void approve(String id) throws Exception {
        String seen = JsonPath.read(ok(FINANCE, get("/api/v1/offers/" + id), null), "$.submittedAt");
        ok(FINANCE, post("/api/v1/offers/" + id + "/approve"), "{\"seen\":\"" + seen + "\"}");
    }

    /** Where the candidate is and who has to act, as the recruiter sees it. */
    private List<String> now() throws Exception {
        String journey = ok(RECRUITER, get("/api/v1/applications/" + app + "/journey"), null);
        return List.of(JsonPath.read(journey, "$.step"), JsonPath.read(journey, "$.waitingOn"));
    }

    private String stage() {
        return jdbc.queryForObject("SELECT stage FROM application WHERE BIN_TO_UUID(id) = ?", String.class, app);
    }

    /** OFR-10, OFR-11, OFR-12, OFR-13: the whole way, with Finance sending it back once. */
    @Test
    void hrMakesItFinanceApprovesItHrSendsIt() throws Exception {
        String make = "/api/v1/applications/" + app + "/offers";
        assertThat(refused(HR, post(make), offer(1_250_000), 400)).contains("HR round");
        hrRound("YES");
        String list = ok(HR, get("/api/v1/offers"), null);
        assertThat((List<String>) JsonPath.read(list, "$.toMake[?(@.applicationId=='" + app + "')].hr.expectedPay")).containsExactly("12 to 13 lakh");
        call(RECRUITER, post(make), offer(1_250_000)).andExpect(status().isForbidden());
        call(FINANCE, post(make), offer(1_250_000)).andExpect(status().isForbidden());

        String id = made(HR);
        String one = "/api/v1/offers/" + id;
        assertThat(refused(HR, post(make), offer(1), 409)).contains("already has an offer");
        // Finance sees it once HR sends it to them; HR can't skip them.
        call(FINANCE, get(one), null).andExpect(status().isNotFound());
        assertThat(refused(HR, post(one + "/send"), "{\"email\":true}", 409)).contains("Finance has to approve");
        int before = mail().sent().size();
        ok(HR, post(one + "/submit"), null);
        assertThat(now()).containsExactly("Offer · With Finance", "Finance"); // PIPE-54
        List<MailClient.Email> toFinance = mail().sent().subList(before, mail().sent().size());
        assertThat(toFinance).extracting(MailClient.Email::to).contains("approver@codewalnut.test");
        assertThat(toFinance.get(0).body()).contains("/offers/" + id).doesNotContain("12,50,000", "1250000");
        assertThat(refused(HR, put(one), offer(1_300_000), 409)).contains("Finance is looking");
        call(HR, post(one + "/approve"), "{\"seen\":\"" + Instant.now() + "\"}").andExpect(status().isForbidden());

        call(FINANCE, post(one + "/send-back"), "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        String back = ok(FINANCE, post(one + "/send-back"), "{\"reason\":\"Lower the variable part\"}");
        assertThat((String) JsonPath.read(back, "$.offer.statusLabel")).isEqualTo("Sent back by Finance");
        assertThat((String) JsonPath.read(ok(HR, get(one), null), "$.decisionNote")).isEqualTo("Lower the variable part");

        ok(HR, put(one), offer(1_200_000));
        submit(HR, id);
        approve(id);
        assertThat(now()).containsExactly("Offer · Approved, not sent yet", "HR");
        String before1 = stage();
        assertThat(before1).isNotEqualTo("OFFER_SENT"); // not until it is sent
        String ready = ok(HR, get(one), null);
        assertThat((String) JsonPath.read(ready, "$.emailBody")).contains("₹12,00,000 a year", "Variable pay: up to ₹1,00,000");

        // Gmail refusing it leaves everything as it was.
        mail().setFailing(true);
        call(HR, post(one + "/send"), "{\"email\":true}").andExpect(status().isBadGateway());
        mail().setFailing(false);
        assertThat(stage()).isEqualTo(before1);
        before = mail().sent().size();
        ok(HR, post(one + "/send"), "{\"email\":true}");
        assertThat(mail().sent().get(before).to()).startsWith("asha.o." + tag);
        assertThat(stage()).isEqualTo("OFFER_SENT");
        assertThat((Boolean) JsonPath.read(ok(HR, post(one + "/answer"), "{\"accepted\":true,\"note\":\"Joins on the 1st\"}"), "$.canEdit")).isFalse();
        assertThat((List<String>) JsonPath.read(ok(FINANCE, get("/api/v1/offers"), null), "$.offers[?(@.id=='" + id + "')].status"))
                .containsExactly("ACCEPTED");
        // OFR-13: whoever makes offers goes on to Onboarding Grove from the candidate's last step (ADR-0059).
        String next = "$.steps[?(@.key=='ONBOARDING')].links[*].href";
        String journey = "/api/v1/applications/" + app + "/journey";
        assertThat((List<String>) JsonPath.read(ok(ADMIN, get(journey), null), next)).containsExactly("https://onboarding.example/onboarding");
        assertThat((List<String>) JsonPath.read(ok(RECRUITER, get(journey), null), next)).isEmpty();
        // No figures in the audit log or the candidate's history.
        assertThat(jdbc.queryForList("SELECT CONCAT(action, ' ', COALESCE(details, '')) FROM audit_log WHERE entity_id = ?", String.class, id))
                .anyMatch(a -> a.startsWith("OFFER_VIEWED")).anyMatch(a -> a.startsWith("OFFER_APPROVED"))
                .noneMatch(a -> a.contains("1200000") || a.contains("1250000"));
        assertThat(ok(RECRUITER, get("/api/v1/applications/" + app + "/history"), null)).contains("Offer accepted").doesNotContain("12,00,000", "1200000");
    }

    /** OFR-11: an approval is for the figures that were approved, by someone who didn't make the offer. */
    @Test
    void nobodyApprovesTheirOwnOfferOrFiguresTheyHaveNotSeen() throws Exception {
        hrRound("YES");
        String id = made(ADMIN);
        String one = "/api/v1/offers/" + id;
        submit(ADMIN, id);
        String own = ok(ADMIN, get(one), null);
        assertThat((Boolean) JsonPath.read(own, "$.ownOffer")).isTrue();
        assertThat((Boolean) JsonPath.read(own, "$.offer.canDecide")).isFalse();
        call(ADMIN, post(one + "/approve"), "{\"seen\":\"" + JsonPath.read(own, "$.submittedAt") + "\"}").andExpect(status().isForbidden());

        String old = JsonPath.read(ok(FINANCE, get(one), null), "$.submittedAt");
        ok(FINANCE, post(one + "/send-back"), "{\"reason\":\"Check\"}");
        ok(HR, put(one), offer(2_000_000));
        submit(HR, id);
        assertThat(refused(FINANCE, post(one + "/approve"), "{\"seen\":\"" + old + "\"}", 409)).contains("changed since");
        approve(id);
        // Changing an approved offer takes it back to Finance.
        assertThat((String) JsonPath.read(ok(HR, put(one), offer(2_100_000)), "$.offer.status")).isEqualTo("DRAFT");
        call(HR, post(one + "/send"), "{\"email\":false}").andExpect(status().isConflict());
    }

    /** OFR-14: who can see the pay. */
    @Test
    void onlyTheRightPeopleOpenAnOffer() throws Exception {
        hrRound("YES");
        String id = made(HR);
        submit(HR, id);
        for (RequestPostProcessor who : List.of(HM, INTERVIEWER, REVIEWER)) {
            call(who, get("/api/v1/offers"), null).andExpect(status().isForbidden());
            call(who, get("/api/v1/offers/" + id), null).andExpect(status().isNotFound());
        }
        call(RECRUITER, get("/api/v1/offers/" + id), null).andExpect(status().isNotFound()); // another recruiter's opening
        assertThat(ok(FINANCE, get("/api/v1/offers"), null)).contains("Asha Offer").doesNotContain("1250000", "fixedPay");
        jdbc.update("UPDATE job_opening j JOIN application a ON a.job_id = j.id SET j.created_by = 'recruiter@codewalnut.test' WHERE BIN_TO_UUID(a.id) = ?", app);
        assertThat((Integer) JsonPath.read(ok(RECRUITER, get("/api/v1/offers/" + id), null), "$.fixedPay")).isEqualTo(1_250_000);
    }

    /** OFR-12, OFR-15: "Offer sent" can't be set around Finance; a direct placement is the client's offer. */
    @Test
    void offerSentCannotBeSetAroundFinance() throws Exception {
        String stage = "/api/v1/applications/" + app + "/stage";
        assertThat(refused(RECRUITER, patch(stage), "{\"stage\":\"OFFER_SENT\"}", 400)).contains("Finance approves it");
        hrRound("YES");
        String id = made(HR);
        assertThat(refused(ADMIN, patch(stage), "{\"stage\":\"OFFER_SENT\"}", 409)).contains("isn't sent yet");
        ok(HR, post("/api/v1/offers/" + id + "/withdraw"), "{\"reason\":\"Position on hold\"}");
        ok(ADMIN, patch(stage), "{\"stage\":\"OFFER_SENT\"}"); // an admin records an offer made outside the ATS

        String client = JsonPath.read(ok(ADMIN, post("/api/v1/clients"), "{\"name\":\"Offer Co " + tag + "\"}"), "$.id");
        app = apply("DIRECT_PLACEMENT", client);
        hrRound("YES");
        assertThat(refused(HR, post("/api/v1/applications/" + app + "/offers"), offer(1), 400)).contains("client makes the offer");
        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"OFFER_SENT\"}");
    }

    /** OFR-10: a rejected HR round makes no offer, and a rejected candidate's offer isn't sent. */
    @Test
    void rejectedCandidatesGetNoOffer() throws Exception {
        hrRound("NO");
        assertThat((List<?>) JsonPath.read(ok(HR, get("/api/v1/offers"), null), "$.toMake[?(@.applicationId=='" + app + "')]")).isEmpty();
        call(HR, post("/api/v1/applications/" + app + "/offers"), offer(1)).andExpect(status().isBadRequest());

        app = apply("INTERNAL", null);
        hrRound("YES");
        String id = made(HR);
        submit(HR, id);
        approve(id);
        ok(RECRUITER, patch("/api/v1/applications/" + app + "/stage"), "{\"stage\":\"REJECTED\",\"note\":\"Position closed\"}");
        assertThat(refused(HR, post("/api/v1/offers/" + id + "/send"), "{\"email\":true}", 409)).contains("rejected");
    }
}
