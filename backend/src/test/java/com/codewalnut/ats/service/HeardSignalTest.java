package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.domain.InterviewVideo;
import org.junit.jupiter.api.Test;

/** AINT-43: the AI reviewer is told when an answer's words were poorly caught, so odd wording isn't held against the candidate. */
class HeardSignalTest {

    private static InterviewVideo video(String source, Double confidence) {
        InterviewVideo v = new InterviewVideo();
        v.setTranscriptSource(source);
        v.setTranscriptConfidence(confidence);
        return v;
    }

    @Test
    void marksUnsureOrBrowserTranscriptsAsLow() {
        assertThat(AiInterviewService.heard("takes=\"1\"", video("google", 0.6))).isEqualTo("takes=\"1\" heard=\"low\"");
        assertThat(AiInterviewService.heard(null, video("browser", null))).isEqualTo("heard=\"low\"");
        assertThat(AiInterviewService.heard("takes=\"1\"", video("google", 0.9))).isEqualTo("takes=\"1\"");
        assertThat(AiInterviewService.heard(null, null)).isNull();
    }
}
