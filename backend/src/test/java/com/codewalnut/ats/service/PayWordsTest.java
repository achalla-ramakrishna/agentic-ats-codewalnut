package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

/** ASK-10, PIPE-63: no pay in what the AI reads or in a PDF. */
class PayWordsTest {

    @Test
    void leavesOutTheSentencesAndLinesAboutPay() {
        assertThat(PayWords.leaveOut("Clear on Spring. Expects 25 LPA. Can join in 30 days.")).isEqualTo("Clear on Spring. [pay left out] Can join in 30 days.");
        assertThat(PayWords.leaveOut("Notice: 15 days\nCurrent CTC: 12\nExpected: 20\nFree on Monday")).isEqualTo("Notice: 15 days\n[pay left out]\nFree on Monday");
        for (String s : List.of("Wants 20 L fixed", "ECTC 18", "Rs. 90000 in hand", "Asked for a 30% hike", "Offered a package of 15", "Pay now is 14", "₹12,00,000", "$40 an hour", "Earns Rs. 90000 now", "CTC approx. 12",
                "CTC\n12", "Salary? 12 to 14")) {
            assertThat(PayWords.leaveOut(s)).as(s).isEqualTo(PayWords.LEFT_OUT);
        }
    }

    @Test
    void leavesOtherWordsAlone() {
        for (String s : List.of("Put the class in the right Java package.", "He pays attention to edge cases.", "Built a payments service in 2024.",
                "Booked for 30 Dec, 3:00 pm; L2 round next.", "Expected 200, got 404.", "Handed in 3 pull requests.")) {
            assertThat(PayWords.leaveOut(s)).as(s).isEqualTo(s);
        }
        assertThat(PayWords.leaveOut((String) null)).isNull();
    }

    @Test
    void anAnswerMaySayThatPayIsNotShownButNeverAnAmount() {
        assertThat(PayWords.leaveOutAmounts("Salary isn't shown in Ask AI. Open the candidate.")).isEqualTo("Salary isn't shown in Ask AI. Open the candidate.");
        assertThat(PayWords.leaveOutAmounts("Joins in 15 days. Salary asked: 20.")).isEqualTo("Joins in 15 days. [pay left out]");
    }

    @Test
    void looksIntoEveryTextOfALookup() throws Exception {
        ObjectMapper json = new ObjectMapper();
        assertThat(PayWords.leaveOut(json.readTree("{\"a\":[{\"note\":\"CTC 12\"},\"fine\"],\"n\":12,\"x\":null}")).toString())
                .isEqualTo("{\"a\":[{\"note\":\"[pay left out]\"},\"fine\"],\"n\":12,\"x\":null}");
    }
}
