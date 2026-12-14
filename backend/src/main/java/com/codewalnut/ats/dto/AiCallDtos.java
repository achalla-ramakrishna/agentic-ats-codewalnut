package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.AssessmentInvite;
import java.util.UUID;

/** The candidate's side of a 15-minute live AI call (AINT-29). */
public final class AiCallDtos {

    private AiCallDtos() {}

    /** What the AI is asking now. */
    public record CallQuestion(UUID turnId, int position, String phase, String phaseLabel, String question) {}

    /**
     * Where the call is. current: the question waiting for an answer (null before the start and once done);
     * closing: what the AI says at the end; secondsLeft: of the 15 minutes (it may run a little over to finish).
     */
    public record CallState(UUID inviteId, String title, String jobTitle, AssessmentInvite.Status status, int minutes,
            int secondsLeft, int asked, CallQuestion current, boolean done, String closing) {}
}
