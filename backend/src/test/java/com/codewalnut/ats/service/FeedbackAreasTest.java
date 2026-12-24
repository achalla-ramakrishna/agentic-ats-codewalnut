package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.dto.FeedbackDtos.Competency;
import com.codewalnut.ats.dto.FeedbackDtos.Need;
import java.util.List;
import org.junit.jupiter.api.Test;

/** INT-44: the feedback form asks about what the opening asks for. */
class FeedbackAreasTest {

    private static final String JD = """
            We build booking software.
            Must have:
            - 5+ years building services in Java and Spring Boot
            - React with TypeScript
            - MySQL schema design""";

    private static List<String> names(FeedbackAreas.Areas a) {
        return a.areas().stream().map(Competency::name).toList();
    }

    @Test
    void theSkillsComeFromTheJobDescriptionWithTheLineThatAsksForThem() {
        FeedbackAreas.Areas a = FeedbackAreas.of(JobOpening.builder().title("Full Stack Developer").description(JD).build(), InterviewRound.IN_PERSON);
        assertThat(names(a)).contains("Java", "Spring Boot", "React", "Experience", "Problem solving", "Communication")
                .doesNotContain("Technical depth", "Role fit").doesNotHaveDuplicates();
        assertThat(a.areas().stream().filter(c -> c.name().equals("React")).findFirst().orElseThrow().guidance())
                .isEqualTo("The JD asks for: React with TypeScript");
        assertThat(a.from()).isEqualTo("From this opening's job description.");
    }

    @Test
    void differentOpeningsAskDifferentThings() {
        var java = FeedbackAreas.of(JobOpening.builder().title("Java Developer").description("Java and Spring Boot").build(), null);
        var python = FeedbackAreas.of(JobOpening.builder().title("Python Developer").description("Python and Django").build(), null);
        assertThat(names(java)).contains("Java").doesNotContain("Python");
        assertThat(names(python)).contains("Python").doesNotContain("Java");
    }

    @Test
    void typedMustHavesWinOverTheDescription() {
        var a = FeedbackAreas.of(JobOpening.builder().title("Developer").description(JD).mustHaves("- Kafka at scale\n- Mentoring juniors").build(),
                InterviewRound.IN_PERSON);
        assertThat(names(a)).startsWith("Kafka at scale", "Mentoring juniors").contains("Problem solving").doesNotContain("React");
        assertThat(a.from()).isEqualTo("From this opening's must-haves.");
    }

    /** INT-50: what the JD must have and what is nice to have are told apart. */
    @Test
    void mustHavesAndNiceToHavesAreMarked() {
        var a = FeedbackAreas.of(JobOpening.builder().title("Developer").mustHaves("- Kafka at scale").niceToHaves("- Public speaking").build(),
                InterviewRound.IN_PERSON);
        assertThat(a.areas()).filteredOn(c -> c.need() == Need.MUST).extracting(Competency::name).containsExactly("Kafka at scale");
        assertThat(a.areas()).filteredOn(c -> c.need() == Need.NICE).extracting(Competency::name).containsExactly("Public speaking");
        assertThat(a.areas()).filteredOn(c -> c.need() == Need.GENERAL).extracting(Competency::name).contains("Communication");
    }

    @Test
    void theHrRoundHasItsOwnAreasAndNoSkills() {
        var a = FeedbackAreas.of(JobOpening.builder().title("Java Developer").description(JD).location("Bengaluru").build(), InterviewRound.HR);
        assertThat(names(a)).contains("Communication", "Notice period and joining", "Location and work mode").doesNotContain("Java");
    }

    @Test
    void withoutAnythingToGoOnItSaysSo() {
        var a = FeedbackAreas.of(JobOpening.builder().title("Associate").build(), InterviewRound.IN_PERSON);
        assertThat(a.areas()).isEqualTo(FeedbackAreas.GENERAL);
        assertThat(a.from()).contains("no job description");
    }
}
