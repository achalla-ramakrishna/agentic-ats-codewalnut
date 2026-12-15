package com.codewalnut.ats.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.client.InterviewAgent.HandsOnDraft;
import com.codewalnut.ats.client.InterviewAgent.Job;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The built-in hands-on exercises fit the opening; the Imagineer internship gets its own. */
class HandsOnTemplateTest {

    @Test
    void theImagineerOpeningGetsTheDependableExtractorExercise() {
        Job job = new Job("Imagineer in Tech (Intern)", "For MTech engineers across IITs. Python, LangGraph, Java, React.");
        assertThat(HandsOnTemplate.imagineer(job)).isTrue();
        HandsOnDraft d = HandsOnTemplate.draft(job, List.of());
        assertThat(d.title()).isEqualTo("Dependable disruption-notice extractor");
        assertThat(d.minutes()).isEqualTo(120);
        assertThat(String.join(" ", d.requirements())).contains("Approach 1", "Approach 2", "evaluation");
        assertThat(d.rubric()).hasSize(6);
    }

    @Test
    void otherOpeningsKeepTheirExercises() {
        Job job = new Job("Java Full Stack Developer", "Java, Spring Boot, React");
        assertThat(HandsOnTemplate.imagineer(job)).isFalse();
        assertThat(HandsOnTemplate.draft(job, List.of()).title()).isEqualTo("Meeting-room booking service");
    }
}
