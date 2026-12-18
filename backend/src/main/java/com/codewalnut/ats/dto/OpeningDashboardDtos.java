package com.codewalnut.ats.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** PIPE-49: one opening's hiring dashboard, and one candidate's journey through it. */
public final class OpeningDashboardDtos {

    private OpeningDashboardDtos() {}

    /** count: candidates who reached this step (of those in the opening). */
    public record FunnelStep(String key, String label, int count) {}

    /** step: where they are now; waitingOn: who has to act next (Candidate, a reviewer's name, You…). */
    public record Row(UUID applicationId, String name, String stage, Integer fit, Integer chatScore, String chat, Integer aiScore, String ai,
            String verdict, String coding, String interview, String step, String waitingOn, Instant lastActivity) {}

    public record Dashboard(UUID jobId, String title, Integer seats, int total, int active, int rejected, int hired,
            List<FunnelStep> funnel, List<Row> rows, int waitingOnCandidates, int waitingOnTeam, boolean autopilotOn) {}

    /** One thing that happened to the candidate (newest last). */
    public record Event(Instant at, String icon, String title, String detail) {}

    public record Journey(UUID applicationId, UUID jobId, String name, String email, String jobTitle, String stage, String step,
            String waitingOn, List<Event> events) {}
}
