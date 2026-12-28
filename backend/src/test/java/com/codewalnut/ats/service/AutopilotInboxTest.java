package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.domain.JobOpening;
import java.util.List;
import org.junit.jupiter.api.Test;

/** PIPE-50: which opening a résumé that came by email is for. */
class AutopilotInboxTest {

    private static final JobOpening SENIOR = JobOpening.builder().title("Senior Java Software Engineer").build();
    private static final JobOpening FULL_STACK = JobOpening.builder().title("Java Full Stack Developer (Spring Boot & React)").build();
    private static final JobOpening SENIOR_FULL_STACK = JobOpening.builder().title("Senior Java Full Stack Developer (Spring Boot & React)").build();
    private static final List<JobOpening> OPEN = List.of(SENIOR, FULL_STACK, SENIOR_FULL_STACK);

    @Test
    void theOpeningTheSubjectComesClosestTo() {
        assertThat(AutopilotInbox.jobFor("Fwd: Candidate Submission (Java Full Stack Engineer 3-4 years)", OPEN)).isSameAs(FULL_STACK);
        assertThat(AutopilotInbox.jobFor("Profiles: Senior Java Full Stack Developer", OPEN)).isSameAs(SENIOR_FULL_STACK);
        assertThat(AutopilotInbox.jobFor("Senior Java Software Engineer - two profiles", OPEN)).isSameAs(SENIOR);
        assertThat(AutopilotInbox.jobFor("JavaScript trainer", OPEN)).isNull();
        assertThat(AutopilotInbox.jobFor(null, OPEN)).isNull();
    }
}
