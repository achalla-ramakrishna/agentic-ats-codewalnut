package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.client.InterviewAgent;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** AINT-42: the AI may fix misheard words, but a rewrite, an empty answer or "no fixes" keeps what was recognised. */
class TranscriptCleanTest {

    private static final String RAW = "We migrated from Java 8 to Java 17 on JPOSS with GSP pages and some spring boat services.";
    private static final AiInterviewService.ToTranscribe T = new AiInterviewService.ToTranscribe(java.util.UUID.randomUUID(), "k",
            List.of("JBoss", "JSP", "Spring Boot"), "Tell us about a migration you did.", RAW);

    private String clean(InterviewAgent.CleanTranscript answer) {
        InterviewAgent agent = Mockito.mock(InterviewAgent.class);
        Mockito.when(agent.cleanTranscript(Mockito.any(), Mockito.any(), Mockito.any())).thenReturn(answer);
        return new AiInterviewReviewer(null, agent, null, null, null, false).clean(T, RAW);
    }

    @Test
    void keepsAWordLevelFix() {
        String fixed = "We migrated from Java 8 to Java 17 on JBoss with JSP pages and some Spring Boot services.";
        assertThat(clean(new InterviewAgent.CleanTranscript(fixed, List.of("JPOSS → JBoss", "GSP → JSP", "spring boat → Spring Boot"))))
                .isEqualTo(fixed);
    }

    @Test
    void refusesARewriteOrNoFixes() {
        assertThat(clean(new InterviewAgent.CleanTranscript("I migrated a Java app.", List.of("rewrote")))).isNull();
        assertThat(clean(new InterviewAgent.CleanTranscript(RAW, List.of()))).isNull();
        assertThat(clean(null)).isNull();
        InterviewAgent failing = Mockito.mock(InterviewAgent.class);
        Mockito.when(failing.cleanTranscript(Mockito.any(), Mockito.any(), Mockito.any())).thenThrow(new RuntimeException("down"));
        assertThat(new AiInterviewReviewer(null, failing, null, null, null, false).clean(T, RAW)).isNull();
    }
}
