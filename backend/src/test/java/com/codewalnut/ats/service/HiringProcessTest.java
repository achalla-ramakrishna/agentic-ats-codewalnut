package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** INT-60: the rules of the hiring process that need no data. */
class HiringProcessTest {

    @ParameterizedTest
    @CsvSource({
            "2027-01-04T05:00:00Z, 2, 2027-01-06", // Monday: Wednesday
            "2027-01-07T05:00:00Z, 2, 2027-01-11", // Thursday: the weekend doesn't count
            "2027-01-08T05:00:00Z, 3, 2027-01-13",
            "2027-01-09T05:00:00Z, 2, 2027-01-12", // Saturday counts from Monday
            "2027-01-04T19:30:00Z, 2, 2027-01-07", // already Tuesday in India
    })
    void theWeekendDoesNotCount(Instant since, int days, LocalDate last) {
        assertThat(HiringProcess.workingDaysAfter(since, days)).isEqualTo(last);
    }

    @Test
    void everyStepSaysWhatPassesItAndHowLongItMayTake() {
        assertThat(OpeningDashboardService.PLACES).containsExactly("RESUME", "AI_INTERVIEW", "CODING", "CALL", "IN_PERSON", "HR", "OFFER");
        assertThat(OpeningDashboardService.PLACES.stream().map(HiringProcess::rule)).allMatch(r -> r.matches(".*At most \\d( working)? days\\.")).doesNotHaveDuplicates();
        assertThat(HiringProcess.rule("RESUME")).contains("75% or more", "At most 7 days.");
        assertThat(HiringProcess.rule("AI_INTERVIEW")).contains("60 or more passes", "At most 3 days.");
        assertThat(HiringProcess.rule("CODING")).contains("70 or more passes", "At most 3 days.");
        assertThat(HiringProcess.rule("CALL")).contains("passed both tests", "At most 2 working days.");
        assertThat(HiringProcess.rule("IN_PERSON")).contains("At most 3 working days.");
    }

    @Test
    void aHoldSaysWhy() {
        assertThat(HiringProcess.heldBecause("AI_INTERVIEW")).isEqualTo("No answer before the deadline of the AI interview");
        assertThat(HiringProcess.heldBecause("CODING")).isEqualTo("No answer before the deadline of the coding assignment");
        assertThat(HiringProcess.heldBecause("RESUME")).isEqualTo("No résumé within 7 days");
    }

    @Test
    void aScoreIsOutOfAHundred() {
        assertThat(HiringProcess.percent(40, 50)).isEqualTo(80);
        assertThat(HiringProcess.percent(71, null)).isEqualTo(71);
        assertThat(HiringProcess.percent(null, 50)).isNull();
    }
}
