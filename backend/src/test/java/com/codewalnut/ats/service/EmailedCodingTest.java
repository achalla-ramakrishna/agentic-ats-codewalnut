package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.domain.InterviewRound;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** ASMT-57, INT-55: the words and links that say what an email or a meeting is. */
class EmailedCodingTest {

    private static final String SPEC = "https://github.com/CW-Codewalnut/codewalnut-catalog-greenfield/blob/main/docs/SPEC.md";

    @Test
    void knowsAnAssignmentByItsSubjectOrOurRepository() {
        assertThat(EmailedCoding.template("CodeWalnut | Java Full Stack coding exercise", "Use the " + SPEC + " spec")).isEqualTo("GREENFIELD");
        assertThat(EmailedCoding.template("CodeWalnut | Greenfield coding challenge – Next steps", "See the attachment")).isEqualTo("GREENFIELD");
        assertThat(EmailedCoding.template("CodeWalnut | Next-stage technical assessment – Brownfield Java", "Hello")).isEqualTo("REPAIR");
        assertThat(EmailedCoding.template("Your next step", "https://github.com/CW-Codewalnut/codewalnut-catalog-repair")).isEqualTo("REPAIR");
        assertThat(EmailedCoding.template("Re: CodeWalnut | Java role", "Here it is again: " + SPEC)).isEqualTo("GREENFIELD");
    }

    @Test
    void leavesOtherEmailsAboutTheExerciseAndTheAppsOwnAlone() {
        assertThat(EmailedCoding.template("Coding assignment from CodeWalnut: Java Developer", "Greenfield " + SPEC)).isNull();
        assertThat(EmailedCoding.template("CodeWalnut | Coding assignment feedback", "Well done")).isNull();
        assertThat(EmailedCoding.template("Brownfield coding exercise | Ready for candidates?", "Dear team")).isNull();
        assertThat(EmailedCoding.template("Re: CodeWalnut | Java Full Stack coding exercise", "Thanks, noted.\n\nOn Mon, 21 Dec 2026 at 10:00, Asha <a@example.com> wrote:\n> " + SPEC)).isNull();
        assertThat(EmailedCoding.template("Lunch", null)).isNull();
    }

    @Test
    void findsThePullRequestThenTheRepository() {
        String subject = "Re: CodeWalnut | Java Full Stack coding exercise";
        assertThat(EmailedCoding.work(subject, "Hi, my PR: https://github.com/asha/catalog/pull/3. Repo: https://github.com/asha/catalog"))
                .isEqualTo("https://github.com/asha/catalog/pull/3");
        assertThat(EmailedCoding.work(subject, "Repo <https://github.com/asha/catalog.git>\nMy other work https://github.com/asha/notes"))
                .isEqualTo("https://github.com/asha/catalog");
        assertThat(EmailedCoding.work("Hello", "See https://github.com/asha/notes and my solution https://github.com/asha/greenfield-search"))
                .isEqualTo("https://github.com/asha/greenfield-search");
        assertThat(EmailedCoding.work(subject, "https://github.com/CW-Codewalnut/codewalnut-catalog-repair/pull/9"))
                .isEqualTo("https://github.com/CW-Codewalnut/codewalnut-catalog-repair/pull/9");
    }

    @Test
    void doesNotTakeALinkThatIsNotTheirWork() {
        String subject = "Re: CodeWalnut | Java Full Stack coding exercise";
        assertThat(EmailedCoding.work(subject, "Will do!\n\nOn Mon, 21 Dec 2026 at 10:00 AM CodeWalnut <hr@example.com>\nwrote:\n\nUse " + SPEC)).isNull();
        assertThat(EmailedCoding.work(subject, "I read " + SPEC + " and have a question")).isNull();
        assertThat(EmailedCoding.work(subject, "My profile: https://github.com/asha")).isNull();
        assertThat(EmailedCoding.work("My profile", "You can see https://github.com/asha/notes")).isNull();
        assertThat(EmailedCoding.work(null, null)).isNull();
    }

    @Test
    void namesTheRoundFromTheTitleThenTheLength() {
        assertThat(CalendarInterviews.round("CodeWalnut | 15-minute introductory discussion - Asha", Duration.ofMinutes(15))).isEqualTo(InterviewRound.SCREENING);
        assertThat(CalendarInterviews.round("Quick chat with Asha", Duration.ofMinutes(15))).isEqualTo(InterviewRound.SCREENING);
        assertThat(CalendarInterviews.round("CodeWalnut | Technical interview with Asha", Duration.ofMinutes(45))).isEqualTo(InterviewRound.IN_PERSON);
        assertThat(CalendarInterviews.round("Technical interview, 1 hr", Duration.ofMinutes(60))).isEqualTo(InterviewRound.IN_PERSON);
        assertThat(CalendarInterviews.round("HR discussion with Asha", Duration.ofMinutes(30))).isEqualTo(InterviewRound.HR);
    }
}
