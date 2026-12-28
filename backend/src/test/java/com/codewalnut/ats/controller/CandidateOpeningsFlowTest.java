package com.codewalnut.ats.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** PIPE-11, PIPE-13, PIPE-14: a candidate in another opening, too or instead. Fake people only. */
@SpringBootTest
@AutoConfigureMockMvc
class CandidateOpeningsFlowTest {

    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final RequestPostProcessor RECRUITER = user("recruiter@codewalnut.test");
    private static final RequestPostProcessor HIRING_MANAGER = user("hiring.manager@codewalnut.test");
    private static final RequestPostProcessor INTERVIEWER = user("interviewer@codewalnut.test");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private com.codewalnut.ats.repository.ApplicationRepository applications;

    @Autowired
    private com.codewalnut.ats.repository.ClientShareRepository shares;

    @Autowired
    private com.codewalnut.ats.repository.OfferRepository offers;

    private final String tag = UUID.randomUUID().toString().substring(0, 6);

    private ResultActions post(RequestPostProcessor who, String url, String body) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).with(who).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String id(ResultActions r) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String job(String title, String client) throws Exception {
        String clientId = id(post(ADMIN, "/api/v1/clients", "{\"name\":\"" + client + " " + tag + "\"}"));
        return id(post(ADMIN, "/api/v1/jobs", "{\"title\":\"" + title + " " + tag + "\",\"clientId\":\"" + clientId
                + "\",\"hiringType\":\"CLIENT_DEPLOYED\"}"));
    }

    @Test
    void recruiterPutsACandidateForwardForAnotherClient() throws Exception {
        String acme = job("Java Developer", "Acme");
        String globex = job("Spring Boot Developer", "Globex");
        String app = id(post(RECRUITER, "/api/v1/jobs/" + acme + "/applications",
                "{\"name\":\"Asha Rao\",\"stage\":\"INTERVIEWED\",\"email\":\"asha." + tag + "@example.com\"}"));

        String added = id(post(RECRUITER, "/api/v1/applications/" + app + "/openings",
                "{\"jobId\":\"" + globex + "\",\"note\":\"Strong Spring skills\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.stage").value("SOURCED"))
                .andExpect(jsonPath("$.name").value("Asha Rao")));

        // Same candidate record; both openings listed, from either side.
        String fromNew = mockMvc.perform(get("/api/v1/applications/" + added + "/openings").with(HIRING_MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].applicationId").value(added))
                .andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[0].clientName").value("Globex " + tag))
                .andExpect(jsonPath("$[1].stage").value("INTERVIEWED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(fromNew).contains("Acme " + tag);
        mockMvc.perform(get("/api/v1/applications/" + app + "/history").with(RECRUITER))
                .andExpect(jsonPath("$[0].note").value("Also put forward for Spring Boot Developer " + tag + " (Globex " + tag + "): Strong Spring skills"));
        mockMvc.perform(get("/api/v1/applications/" + added + "/history").with(RECRUITER))
                .andExpect(jsonPath("$[0].note").value("Added from Java Developer " + tag + " (Acme " + tag + "): Strong Spring skills"));

        // Stages stay per opening.
        mockMvc.perform(patch("/api/v1/applications/" + added + "/stage").with(RECRUITER).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"stage\":\"SCREENING\"}")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/applications/" + app + "/openings").with(RECRUITER))
                .andExpect(jsonPath("$[1].stage").value("INTERVIEWED"))
                .andExpect(jsonPath("$[1].current").value(true))
                .andExpect(jsonPath("$[0].stage").value("SOURCED")); // Screening is now part of Applied / Sourced

        // Not twice.
        post(RECRUITER, "/api/v1/applications/" + app + "/openings", "{\"jobId\":\"" + globex + "\"}")
                .andExpect(status().isConflict());
    }

    @Test
    void movingTakesTheCandidateAndEverythingOnThemToTheOtherOpening() throws Exception {
        String wrong = job("Java Engineer", "Hooli");
        String right = job("Full Stack Developer", "Stark");
        String app = id(post(RECRUITER, "/api/v1/jobs/" + wrong + "/applications",
                "{\"name\":\"Meera Nair\",\"stage\":\"INTERVIEWED\",\"email\":\"meera." + tag + "@example.com\"}"));
        post(RECRUITER, "/api/v1/applications/" + app + "/notes", "{\"text\":\"Spoke for 15 minutes\"}").andExpect(status().is2xxSuccessful());

        post(INTERVIEWER, "/api/v1/applications/" + app + "/move", "{\"jobId\":\"" + right + "\"}").andExpect(status().isForbidden());
        post(HIRING_MANAGER, "/api/v1/applications/" + app + "/move", "{\"jobId\":\"" + right + "\"}").andExpect(status().isForbidden());
        post(RECRUITER, "/api/v1/applications/" + app + "/move", "{\"jobId\":\"" + right + "\",\"note\":\"Sent for this one\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(app))
                .andExpect(jsonPath("$.jobId").value(right))
                .andExpect(jsonPath("$.stage").value("INTERVIEWED"));

        mockMvc.perform(get("/api/v1/jobs/" + wrong + "/applications").with(RECRUITER)).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/jobs/" + right + "/applications").with(RECRUITER)).andExpect(jsonPath("$[0].id").value(app));
        mockMvc.perform(get("/api/v1/applications/" + app + "/openings").with(RECRUITER)).andExpect(jsonPath("$.length()").value(1));
        String history = mockMvc.perform(get("/api/v1/applications/" + app + "/history").with(RECRUITER)).andReturn().getResponse().getContentAsString();
        assertThat(history).contains("Spoke for 15 minutes", "Moved from Java Engineer " + tag + " (Hooli " + tag + ") to Full Stack Developer " + tag
                + " (Stark " + tag + "): Sent for this one");
        // Already there; and never into a closed one.
        post(RECRUITER, "/api/v1/applications/" + app + "/move", "{\"jobId\":\"" + right + "\"}").andExpect(status().isConflict());
        mockMvc.perform(patch("/api/v1/jobs/" + wrong).with(ADMIN).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CLOSED\"}")).andExpect(status().isOk());
        post(RECRUITER, "/api/v1/applications/" + app + "/move", "{\"jobId\":\"" + wrong + "\"}").andExpect(status().isBadRequest());
    }

    /** A client sees them for this opening, or they were offered it: that doesn't quietly become another opening's. */
    @Test
    void notWhileAClientSeesThemOrWithAnOffer() throws Exception {
        String from = job("Java Lead", "Wayne");
        String to = job("Architect", "Cyberdyne");
        String app = id(post(RECRUITER, "/api/v1/jobs/" + from + "/applications",
                "{\"name\":\"Kiran Das\",\"stage\":\"INTERVIEWED\",\"email\":\"kiran." + tag + "@example.com\"}"));
        com.codewalnut.ats.domain.Application a = applications.findById(UUID.fromString(app)).orElseThrow();
        com.codewalnut.ats.domain.ClientShare share = shares.save(com.codewalnut.ats.domain.ClientShare.builder().application(a)
                .client(a.getJob().getClient()).sharedBy("recruiter@codewalnut.test").sharedAt(java.time.Instant.now()).build());
        post(RECRUITER, "/api/v1/applications/" + app + "/move", "{\"jobId\":\"" + to + "\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Stop sharing")));
        share.setRevokedAt(java.time.Instant.now());
        shares.save(share);

        com.codewalnut.ats.domain.Offer offer = offers.save(com.codewalnut.ats.domain.Offer.builder().application(a)
                .status(com.codewalnut.ats.domain.OfferStatus.DRAFT).jobTitle("Java Lead").fixedPay(1)
                .joiningDate(java.time.LocalDate.now().plusDays(30)).replyBy(java.time.LocalDate.now().plusDays(5)).createdBy("recruiter@codewalnut.test").build());
        post(RECRUITER, "/api/v1/applications/" + app + "/move", "{\"jobId\":\"" + to + "\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("offer")));
        offer.setStatus(com.codewalnut.ats.domain.OfferStatus.WITHDRAWN);
        offers.save(offer);
        post(RECRUITER, "/api/v1/applications/" + app + "/move", "{\"jobId\":\"" + to + "\"}").andExpect(status().isOk());
    }

    @Test
    void refusesClosedOpeningsExitStagesAndPeopleWhoCantManageJobs() throws Exception {
        String a = job("QA Engineer", "Initech");
        String b = job("SDET", "Umbrella");
        String app = id(post(ADMIN, "/api/v1/jobs/" + a + "/applications", "{\"name\":\"Ravi Kumar\",\"stage\":\"SCREENING\"}"));

        post(ADMIN, "/api/v1/applications/" + app + "/openings", "{\"jobId\":\"" + b + "\",\"stage\":\"REJECTED\"}")
                .andExpect(status().isBadRequest());
        post(INTERVIEWER, "/api/v1/applications/" + app + "/openings", "{\"jobId\":\"" + b + "\"}").andExpect(status().isForbidden());
        post(HIRING_MANAGER, "/api/v1/applications/" + app + "/openings", "{\"jobId\":\"" + b + "\"}").andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/applications/" + app + "/openings").with(INTERVIEWER)).andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/jobs/" + b).with(ADMIN).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CLOSED\"}")).andExpect(status().isOk());
        post(ADMIN, "/api/v1/applications/" + app + "/openings", "{\"jobId\":\"" + b + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("closed")));
        post(ADMIN, "/api/v1/applications/" + app + "/openings", "{\"jobId\":\"" + UUID.randomUUID() + "\"}")
                .andExpect(status().isNotFound());
    }
}
