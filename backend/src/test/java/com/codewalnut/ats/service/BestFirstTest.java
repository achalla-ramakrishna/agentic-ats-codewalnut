package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.client.ResumeInsight;
import com.codewalnut.ats.client.ResumeInsight.Experience;
import com.codewalnut.ats.client.ResumeInsight.Project;
import com.codewalnut.ats.domain.JobOpening;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** PIPE-75: résumé match first, then good projects, then how soon they can join. */
class BestFirstTest {

    private static final JobOpening JAVA = JobOpening.builder().title("Java Full Stack Developer (Spring Boot & React)")
            .description("You build microservices with Kafka and MongoDB. JavaScript is a plus.").build();

    private static ResumeInsight resume(List<Project> projects, List<Experience> experience) {
        return new ResumeInsight(null, null, null, null, null, null, null, null, null, null, null, null, List.of("Java", "React", "Kafka"), experience, projects, null, null, null,
                null, null);
    }

    @Test
    void theMatchCountsMostThenProjectsThenJoiningSoon() {
        assertThat(BestFirst.points(80, 100, 15)).isEqualTo(88).isGreaterThan(BestFirst.points(80, 100, 30)).isGreaterThan(BestFirst.points(80, 50, 0));
        assertThat(BestFirst.points(80, 0, 0)).as("a better match by 20 is worth more than joining at once").isGreaterThan(BestFirst.points(60, 0, 0));
        assertThat(BestFirst.points(70, 100, null)).as("good projects weigh more than joining at once").isGreaterThan(BestFirst.points(70, null, 0));
        assertThat(BestFirst.points(70, null, 90)).as("a long notice doesn't help").isEqualTo(BestFirst.points(70, null, null)).isEqualTo(42);
        assertThat(BestFirst.points(null, null, null)).isZero();
    }

    @Test
    void goodProjectsUseWhatTheOpeningWorksWith() {
        BestFirst.Projects p = BestFirst.projects(JAVA, resume(List.of(new Project("Blog", "HTML pages"), new Project("Trip planner", "React page"),
                new Project("Ordering system", "Java, Spring Boot and Kafka microservices with a React.js front end on MongoDB")), List.of()));
        assertThat(p.percent()).isEqualTo(100);
        assertThat(p.text()).isEqualTo("Good projects: Ordering system, Trip planner (Spring Boot, React, Kafka, MongoDB, Microservices)");

        assertThat(BestFirst.projects(JAVA, resume(List.of(new Project("Trip planner", "A ReactJS page")), List.of()))).isEqualTo(new BestFirst.Projects(17, "Projects: Trip planner (React)"));
        assertThat(BestFirst.projects(JAVA, resume(List.of(new Project("Shop", "JavaScript and PHP")), List.of())))
                .as("JavaScript isn't Java").isEqualTo(new BestFirst.Projects(0, "No project on the résumé uses what this opening works with"));
        assertThat(BestFirst.projects(JAVA, null)).as("no résumé: not known").isNull();
    }

    @Test
    void withoutAListOfProjectsTheJobsSayIt() {
        assertThat(BestFirst.projects(JAVA, resume(List.of(), List.of(new Experience("Developer", "Acme", "2024", "Java and Spring Boot services with Kafka")))).text())
                .isEqualTo("Good projects: work at Acme (Spring Boot, Kafka, Java)");
        JobOpening other = JobOpening.builder().title("Office manager").build();
        assertThat(BestFirst.projects(other, resume(List.of(new Project("Office move", "Moved 40 people")), null))).isEqualTo(new BestFirst.Projects(null, "Projects: Office move"));
    }

    @Test
    void howManyDaysUntilTheyCanJoin() {
        LocalDate today = LocalDate.of(2026, 12, 31);
        assertThat(AtAGlance.days(null, today)).isNull();
        assertThat(AtAGlance.days("At once", today)).isZero();
        assertThat(AtAGlance.days("Within 15 days", today)).isEqualTo(15);
        assertThat(AtAGlance.days("2 months of notice, about 28 Feb", today)).isEqualTo(60);
        assertThat(AtAGlance.days("Serving notice, ask for the last working day", today)).isEqualTo(30);
        assertThat(AtAGlance.days("10 Jan 2027", today)).isEqualTo(10);
        assertThat(AtAGlance.days("Depends on the offer", today)).isNull();
    }
}
