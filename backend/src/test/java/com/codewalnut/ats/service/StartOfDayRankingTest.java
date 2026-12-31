package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Candidate;
import com.codewalnut.ats.dto.HomeDtos.Person;
import com.codewalnut.ats.dto.HomeDtos.StartOfDay;
import com.codewalnut.ats.service.StartOfDayService.Found;
import com.codewalnut.ats.service.StartOfDayService.Reason;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** PIPE-59: the order people are listed in. */
class StartOfDayRankingTest {

    private static final Instant NOW = Instant.parse("2026-12-28T04:00:00Z");

    private static Found found(Candidate who, String name, Reason reason, int score, int daysAgo) {
        Application a = Application.builder().id(UUID.randomUUID()).candidate(who).build();
        return new Found(a, reason, score, new Person(a.getId(), name, null, null, "Java Developer", List.of("why"), NOW.minusSeconds(86400L * daysAgo),
                null, "Open", null, null));
    }

    private static Candidate someone() {
        return Candidate.builder().id(UUID.randomUUID()).build();
    }

    private static List<String> names(List<Person> people) {
        return people.stream().map(Person::name).toList();
    }

    @Test
    void theStepNearestToAnOfferThenTheScoreThenTheLongestWait() {
        StartOfDay day = StartOfDayService.ranked(List.of(
                found(someone(), "called", Reason.AI_INTERVIEW, 0, 9),
                found(someone(), "score 70", Reason.AI_REVIEW, 70, 9),
                found(someone(), "score 90", Reason.AI_REVIEW, 90, 1),
                found(someone(), "coded lately", Reason.IN_PERSON, 0, 1),
                found(someone(), "coded long ago", Reason.IN_PERSON, 0, 8),
                found(someone(), "gave times", Reason.GAVE_TIMES, 0, 0)), Set.of());
        assertThat(names(day.closest().people())).containsExactly("gave times", "coded long ago", "coded lately", "score 90", "score 70", "called");
    }

    @Test
    void ofEquallyGoodNewPeopleTheLatestComesFirst() {
        StartOfDay day = StartOfDayService.ranked(List.of(
                found(someone(), "80 in October", Reason.CALL, 80, 60),
                found(someone(), "80 yesterday", Reason.CALL, 80, 1),
                found(someone(), "95 in October", Reason.CALL, 95, 60)), Set.of());
        assertThat(names(day.fresh().people())).containsExactly("95 in October", "80 yesterday", "80 in October");
        assertThat(day.closest().people()).isEmpty();
    }

    /** PIPE-71, PIPE-75: the best first; of equally good people those nobody wrote to yet. */
    @Test
    void ofEquallyGoodNewPeopleThoseNobodyWroteToComeFirst() {
        Found written = found(someone(), "95, emailed", Reason.CALL, 95, 1);
        StartOfDay day = StartOfDayService.ranked(List.of(
                new Found(written.who(), written.reason(), written.score(), written.row().emailed(NOW.minusSeconds(86400L * 12))),
                found(someone(), "95, never emailed", Reason.CALL, 95, 9),
                found(someone(), "70, never emailed", Reason.CALL, 70, 9)), Set.of());
        assertThat(names(day.fresh().people())).containsExactly("95, never emailed", "95, emailed", "70, never emailed");
    }

    @Test
    void someoneInTwoOpeningsIsListedOnceWhereTheyAreFurthest() {
        Candidate both = someone();
        StartOfDay day = StartOfDayService.ranked(List.of(found(both, "new there", Reason.CALL, 99, 1),
                found(both, "further here", Reason.CODING, 0, 1)), Set.of());
        assertThat(names(day.closest().people())).containsExactly("further here");
        assertThat(day.fresh().total()).isZero();
    }

    /** Having spoken to a candidate doesn't finish a review that waits for a colleague. */
    @Test
    void speakingToSomeoneOnlyHidesWhatNeedsAConversation() {
        Found call = found(someone(), "spoken to", Reason.CODING, 0, 1);
        Found review = found(someone(), "still to review", Reason.CODE_REVIEW, 0, 1);
        StartOfDay day = StartOfDayService.ranked(List.of(call, review), Set.of(call.who().getId(), review.who().getId()));
        assertThat(names(day.closest().people())).containsExactly("still to review");
        assertThat(day.contacted()).isEqualTo(1);
    }

    @Test
    void theFirstTwentyAreSentWithTheWholeNumber() {
        List<Found> many = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            many.add(found(someone(), "n" + i, Reason.CALL, 80, i));
        }
        StartOfDay day = StartOfDayService.ranked(many, Set.of());
        assertThat(day.fresh().people()).hasSize(20);
        assertThat(day.fresh().total()).isEqualTo(25);
    }
}
