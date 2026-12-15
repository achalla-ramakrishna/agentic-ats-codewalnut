package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.domain.JobOpening;
import org.junit.jupiter.api.Test;

class JobRequirementsTest {

    @Test
    void readsMustHavesAndNiceToHavesFromMarkedHeadings() {
        String jd = """
                **Software Engineering Intern — Front End & Java**

                CodeWalnut is hiring interns. You'll work in a team.

                **Key responsibilities**
                - Develop high-quality software with React
                - Write maintainable code

                **Must have**
                - Proficiency with React, plus HTML, CSS and JavaScript
                - Core Java and object-oriented programming
                - At least one project built yourself (GitHub link or live demo) **[edit]**

                **Good to have**
                - Spring Boot, SQL, Git
                - Interest in AI tools

                **Details**
                - Location: Bangalore
                """;
        JobRequirements.Split s = JobRequirements.fromDescription(jd);
        assertThat(s.mustHaves()).containsExactly("Proficiency with React, plus HTML, CSS and JavaScript",
                "Core Java and object-oriented programming", "At least one project built yourself (GitHub link or live demo)");
        assertThat(s.niceToHaves()).containsExactly("Spring Boot, SQL, Git", "Interest in AI tools");
    }

    @Test
    void readsColonHeadingsAndIndentedBullets() {
        String jd = """
                * Key Responsibilities:
                   * Develop high-quality software
                * Ideal Candidate:
                   * Proficiency with front-end frameworks (e.g., React), APIs
                   * Strong foundation in SDLC
                Preferred:
                1. Docker
                Location: Bangalore
                """;
        JobRequirements.Split s = JobRequirements.fromDescription(jd);
        assertThat(s.mustHaves()).contains("Proficiency with front-end frameworks (e.g., React), APIs", "Strong foundation in SDLC");
        assertThat(s.niceToHaves()).containsExactly("Docker");
    }

    @Test
    void theOpeningsOwnListsWin() {
        JobOpening job = new JobOpening();
        job.setDescription("**Must have**\n- From the JD");
        assertThat(JobRequirements.of(job).mustHaves()).containsExactly("From the JD");
        assertThat(JobRequirements.of(job).fromDescription()).isTrue();
        job.setMustHaves("- Java 17\n\n• Spring Boot ");
        job.setNiceToHaves("Kafka");
        assertThat(JobRequirements.of(job).mustHaves()).containsExactly("Java 17", "Spring Boot");
        assertThat(JobRequirements.of(job).niceToHaves()).containsExactly("Kafka");
        assertThat(JobRequirements.of(job).fromDescription()).isFalse();
    }
}
