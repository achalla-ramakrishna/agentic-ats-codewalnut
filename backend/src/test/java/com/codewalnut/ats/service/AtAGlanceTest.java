package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** PIPE-74: how soon somebody can join, from what they or the job portal said, in the words a decision needs. */
class AtAGlanceTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Notice period: 1 Months | 1 month of notice, about 31 Jan",
            "Notice period: 2 Months | 2 months of notice, about 28 Feb",
            "Notice period: 30 days | 30 days of notice, about 30 Jan",
            "Notice period: 0 days | At once",
            "Notice period: 15 Days or less | Within 15 days",
            "Notice period: Immediate joiner | At once",
            "Can start: Immediately | At once",
            "Notice period: Serving Notice Period | Serving notice, ask for the last working day",
            "Notice period: 45 days, buyout available | 45 days, buyout available",
            "Notice period: 90 days; can join 25/02/2027 | 90 days; can join 25/02/2027",
            "Can start: after the project ends | After the project ends",
    })
    void saysHowSoonInPlainWords(String said, String shown) {
        assertThat(AtAGlance.joins(said, LocalDate.of(2026, 12, 31))).isEqualTo(shown);
    }

    @Test
    void saysNothingWhenNobodyKnows() {
        assertThat(AtAGlance.joins(null, LocalDate.of(2026, 12, 31))).isNull();
    }
}
