package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.dto.MatchDtos.Match;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** ASMT-60: the job description, the AI interview and their work; what isn't there yet is left out. */
class BestMatchTest {

    private static Match match(Integer points, String closed) {
        return new Match(points, null, null, null, null, closed);
    }

    @Test
    void theJobCountsMostAndWhatIsMissingIsLeftOut() {
        assertThat(BestMatch.points(80, 60, 50)).isEqualTo(65);
        assertThat(BestMatch.points(80, 50, 50)).as("the job fit counts more").isGreaterThan(BestMatch.points(50, 80, 50)).isEqualTo(62);
        assertThat(BestMatch.points(74, null, 86)).as("no AI interview isn't a bad one").isEqualTo(79);
        assertThat(BestMatch.points(null, 75, null)).isEqualTo(75);
        assertThat(BestMatch.points(0, 50, null)).as("a score of nothing counts").isEqualTo(21);
        assertThat(BestMatch.points(null, null, null)).isNull();
    }

    @Test
    void whoeverIsOutComesLastAndNobodyIsLost() {
        List<Match> sorted = Stream.of(match(90, "Rejected"), match(null, null), match(40, null), match(70, null)).sorted(BestMatch.order()).toList();
        assertThat(sorted).extracting(Match::points).containsExactly(70, 40, null, 90);
    }
}
