package com.codewalnut.ats.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.client.InterviewAgent.CallExchange;
import com.codewalnut.ats.client.InterviewAgent.CallTurn;
import com.codewalnut.ats.client.InterviewAgent.Job;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CallScriptTest {

    private static final Job JAVA_FS = new Job("Java Full Stack Developer", "Spring Boot, React, MySQL. 3+ years.");
    private static final Job JAVA_FS_FRESHER = new Job("Java Full Stack Developer - Freshers", "Java, Spring Boot, React");
    private static final Job INTERN = new Job("Sabre Front End Engineer Intern", "React, JavaScript");
    private static final Job OTHER = new Job("Product Designer", "Figma");

    @Test
    void picksTheProfileFromTheOpening() {
        assertThat(CallScript.Profile.of(JAVA_FS)).isEqualTo(new CallScript.Profile(false, true));
        assertThat(CallScript.Profile.of(JAVA_FS_FRESHER)).isEqualTo(new CallScript.Profile(true, true));
        assertThat(CallScript.Profile.of(INTERN)).isEqualTo(new CallScript.Profile(true, false));
        assertThat(CallScript.Profile.of(OTHER)).isEqualTo(new CallScript.Profile(false, false));
        assertThat(CallScript.Profile.of(new Job("Backend Engineer", "Java, Spring Boot and an Angular front end"))).isEqualTo(new CallScript.Profile(false, true));
    }

    @Test
    void javaFullStackGetsJavaSpringFrontEndAndSqlQuestions() {
        List<String> q = CallScript.questions(JAVA_FS);
        assertThat(String.join(" ", q)).contains("Spring Boot", "React", "SQL", "notice period", "current and expected salary");
        assertThat(CallScript.guidance(JAVA_FS)).contains("Java full-stack").doesNotContain("fresh graduate");
    }

    @Test
    void freshersAreAskedAboutStudiesNotNoticeOrSalary() {
        String all = String.join(" ", CallScript.questions(JAVA_FS_FRESHER));
        assertThat(all).contains("studies", "college", "interface and an abstract class", "AI tools", "full time")
                .doesNotContain("notice period", "current team", "current and expected salary");
        assertThat(CallScript.opening("Asha", INTERN)).contains("what you're studying").doesNotContain("current role");
        assertThat(CallScript.opening("Asha", JAVA_FS)).contains("current role");
        assertThat(CallScript.guidance(OTHER)).isEmpty();
    }

    @Test
    void walksThePlanThenSaysGoodbyeWithinTheTurnLimit() {
        List<CallExchange> history = new ArrayList<>(List.of(new CallExchange("INTRO", "hi", "hello")));
        CallTurn t;
        while (!(t = CallScript.next(JAVA_FS_FRESHER, history)).done()) {
            history.add(new CallExchange(t.phase(), t.question(), "answer"));
        }
        assertThat(t.question()).isEqualTo(CallScript.CLOSING);
        assertThat(history).hasSizeLessThanOrEqualTo(14);
    }

    @Test
    void theTechInterviewGoesDeeperAndSkipsNoticeAndSalary() {
        String exp = String.join(" ", CallScript.techQuestions(JAVA_FS));
        assertThat(exp).contains("HashMap", "transactional", "two people can never book the same seat", "500 errors")
                .doesNotContain("notice period", "salary");
        String fresher = String.join(" ", CallScript.techQuestions(JAVA_FS_FRESHER));
        assertThat(fresher).contains("ArrayList", "left join", "library system").doesNotContain("thread-safe");
        assertThat(String.join(" ", CallScript.techQuestions(INTERN))).contains("useEffect", "phone and a laptop");
        assertThat(CallScript.techOpening("Asha", JAVA_FS)).contains("welcome back", "25-minute technical interview");
        assertThat(CallScript.techGuidance(JAVA_FS)).contains("transactions");
        assertThat(CallScript.techGuidance(JAVA_FS_FRESHER)).contains("fresher-level").doesNotContain("transactions");

        List<CallExchange> history = new ArrayList<>(List.of(new CallExchange("ARCHITECTURE", "hi", "hello")));
        CallTurn t;
        while (!(t = CallScript.next(JAVA_FS, history, true)).done()) {
            history.add(new CallExchange(t.phase(), t.question(), "answer"));
        }
        assertThat(history).hasSizeLessThanOrEqualTo(20);
    }
}
