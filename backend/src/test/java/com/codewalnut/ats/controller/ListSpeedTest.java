package com.codewalnut.ats.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.SoftAssertions;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * PIPE-55, PIPE-56, PIPE-59, INT-54: Home, the candidates list and the Interviews page ask the database a few questions, not one for each candidate. Each question
 * is a round trip, so with over a thousand candidates that took seconds. Fake people only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ListSpeedTest {

    private static final RequestPostProcessor ADMIN = user("admin@codewalnut.test");
    private static final int PEOPLE = 300;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManagerFactory factory;

    private final String tag = "speed" + UUID.randomUUID().toString().substring(0, 8);
    private String job;

    @BeforeEach
    void opening() throws Exception {
        job = JsonPath.read(mockMvc.perform(post("/api/v1/jobs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + tag + "\",\"hiringType\":\"INTERNAL\"}").with(ADMIN).with(csrf()))
                .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");
    }

    private void manyCandidates() {
        jdbc.update("INSERT INTO candidate (id, name, email, company_id) WITH RECURSIVE n (i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < ?) "
                + "SELECT UUID_TO_BIN(UUID()), CONCAT(?, ' ', i), CONCAT(?, '.', i, '@example.com'), j.company_id FROM n JOIN job_opening j "
                + "ON j.id = UUID_TO_BIN(?)", PEOPLE, tag, tag, job);
        jdbc.update("INSERT INTO application (id, job_id, candidate_id, stage, company_id) SELECT UUID_TO_BIN(UUID()), UUID_TO_BIN(?), c.id, 'SCREENING', "
                + "c.company_id FROM candidate c WHERE c.email LIKE CONCAT(?, '.%')", job, tag);
        jdbc.update("INSERT INTO message (id, application_id, channel, author_type, author_email, body, company_id) SELECT UUID_TO_BIN(UUID()), a.id, "
                + "'CANDIDATE', 'CANDIDATE', c.email, 'Hello', a.company_id FROM application a JOIN candidate c ON c.id = a.candidate_id "
                + "WHERE a.job_id = UUID_TO_BIN(?)", job);
    }

    @AfterEach
    void removeThem() {
        jdbc.update("DELETE m FROM message m JOIN application a ON a.id = m.application_id WHERE a.job_id = UUID_TO_BIN(?)", job);
        jdbc.update("DELETE FROM application WHERE job_id = UUID_TO_BIN(?)", job);
        jdbc.update("DELETE FROM candidate WHERE email LIKE CONCAT(?, '.%')", tag);
    }

    private long questions(String path) throws Exception {
        Statistics counted = factory.unwrap(SessionFactory.class).getStatistics();
        counted.setStatisticsEnabled(true);
        counted.clear();
        try {
            mockMvc.perform(get(path).with(ADMIN)).andExpect(status().isOk());
            return counted.getPrepareStatementCount();
        } finally {
            counted.setStatisticsEnabled(false);
        }
    }

    @Test
    void listsDoNotAskOncePerCandidate() throws Exception {
        List<String> paths = List.of("/api/v1/candidates", "/api/v1/candidates?step=CALL&waitingOn=US&quietDays=3", "/api/v1/candidates?minScore=70", "/api/v1/messages/inbox", "/api/v1/hiring-brief", "/api/v1/home", "/api/v1/home/start-of-day", "/api/v1/home/progress", "/api/v1/hiring-flow", "/api/v1/hiring-flow/openings",
                "/api/v1/jobs/" + job + "/dashboard");
        Map<String, Long> before = new HashMap<>();
        for (String path : paths) {
            before.put(path, questions(path));
        }
        manyCandidates();
        SoftAssertions all = new SoftAssertions();
        for (String path : paths) {
            all.assertThat(questions(path) - before.get(path)).as("more database questions for %s with %s more candidates", path, PEOPLE)
                    .isLessThan(PEOPLE / 6);
        }
        all.assertAll();
    }
}
