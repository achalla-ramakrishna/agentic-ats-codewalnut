package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** INT-49: nothing an interviewer reads speaks of a candidate's pay. */
class SalaryMentionsTest {

    @Test
    void dropsTheSentencesAboutPayAndKeepsTheRest() {
        assertThat(SalaryMentions.strip("Clear on Spring. Expects 25 LPA. Can join in 30 days.")).isEqualTo("Clear on Spring. Can join in 30 days.");
        assertThat(SalaryMentions.strip("Current CTC is 18 lakhs")).isNull();
        assertThat(SalaryMentions.strip("Asked for ₹20,00,000 a year")).isNull();
        assertThat(SalaryMentions.strip(List.of("REST design", "Open to a salary of 20"))).containsExactly("REST design");
        assertThat(SalaryMentions.strip((String) null)).isNull();
    }

    @Test
    void leavesTechnicalAnswersAlone() {
        for (String s : List.of("Put the class in the right Java package.", "He pays attention to edge cases.", "Built a payments service.")) {
            assertThat(SalaryMentions.strip(s)).isEqualTo(s);
        }
    }
}
