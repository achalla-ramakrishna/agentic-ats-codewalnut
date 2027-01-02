package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.dto.DailyUpdateDtos.UpdateRow;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** PIPE-68: what an agency may read, and the colours. */
class UpdateWordsTest {

    @Test
    void anAgencyReadsWhatIsArrangedAndNotWhatWeThink() {
        assertThat(UpdateWords.nextForAgency(List.of("You decide: HR round or reject", "Candidate: take the AI interview by 2 Jan")))
                .isEqualTo("CodeWalnut: decide on the next step\nCandidate: take the AI interview by 2 Jan");
        for (String ours : List.of("You: reject, or go on anyway", "You: send the AI interview again, or reject. The link ended on 28 Dec", "Interviewer: say how the in person interview went",
                "Ravi: review the code", "Finance: approve the offer", "You: decide what to do, the offer was declined", "Wait for the score of the AI interview")) {
            assertThat(UpdateWords.nextForAgency(List.of(ours))).as(ours).isEqualTo("CodeWalnut: decide on the next step");
        }
        assertThat(UpdateWords.nextForAgency(List.of("In person interview on 31 Dec, 3:00 PM"))).isEqualTo("In person interview on 31 Dec, 3:00 PM");
        assertThat(UpdateWords.nextForAgency(List.of("You: book the in person interview"))).isEqualTo("CodeWalnut: book the in person interview");
        assertThat(UpdateWords.nextForAgency(List.of())).isEqualTo("None");
        assertThat(UpdateWords.nextForColleague(List.of("You decide: HR round or reject", "You: send the AI interview"))).isEqualTo("Hiring team decides: HR round or reject\nHiring team: send the AI interview");
    }

    @Test
    void theColourFollowsTheWords() {
        assertThat(List.of("Rejected", "15 min call not passed", "Not selected")).allMatch(s -> UpdateWords.tone(s).equals("STOP"));
        assertThat(List.of("On hold", "Talent pool", "Under review", "Coding assignment overdue", "15 min call didn't take place",
                "15 min call done", "AI interview done, coding assignment overdue", "Decision pending")).allMatch(s -> UpdateWords.tone(s).equals("WAIT"));
        assertThat(List.of("Ready for the HR round", "Coding assignment received", "Offer stage", "Joined")).allMatch(s -> UpdateWords.tone(s).equals("GOOD"));
        assertThat(UpdateWords.tone("In person interview on 31 Dec, 3:00 PM")).isEqualTo("DATE");
        assertThat(List.of("AI interview sent", "AI interview done, coding assignment sent", "New profile", "Anything")).allMatch(s -> UpdateWords.tone(s).equals("WORK"));
        assertThat(UpdateWords.tone(null)).isEqualTo(UpdateWords.tone(" ")).isEqualTo("PLAIN");
    }

    @Test
    void nothingSomebodyTypedRunsInTheEmail() {
        String html = new UpdateEmail("A<i>", "B & C", "One\nTwo", List.of(new UpdateRow(UUID.randomUUID(), "<script>x</script>", null, null, "\"><img src=x>", "a", "b")), "").html();
        assertThat(html).doesNotContain("<script>").doesNotContain("<img").doesNotContain("<i>").contains("One<br>Two").contains("B &amp; C");
    }
}
