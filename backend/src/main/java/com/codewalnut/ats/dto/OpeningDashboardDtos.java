package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.StepStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
            String verdict, String coding, String interview, String hr, String step, String waitingOn, Instant lastActivity) {}

    public record Dashboard(UUID jobId, String title, Integer seats, int total, int active, int rejected, int hired,
            List<FunnelStep> funnel, List<Row> rows, int waitingOnCandidates, int waitingOnTeam, boolean autopilotOn) {}

    /**
     * INT-54: a candidate on the Hiring steps page. step: how they stand, or why they are in the talent pool (INT-66). next: the step the hiring team can start now; null while someone else has to act.
     * since, late (INT-60): how long they have been where they are, null while a meeting is coming up, and whether that is too long.
     */
    public record FlowRow(UUID applicationId, String name, UUID jobId, String jobTitle, Integer fit, String step, String waitingOn, String next,
            Instant lastActivity, Instant since, boolean late) {}

    /** counts: how many candidates are at each step, OFFER last (in the chosen opening; with a search, of those found), in the order of the flow. late: how many at the chosen step are over its time limit. rule: what passes that step and how long it may take; null with a search (INT-60). pool: how many are in the talent pool (INT-66). */
    public record Flow(java.util.Map<String, Integer> counts, String need, List<FlowRow> rows, int total, int page, int pages, FlowCoding coding,
            FlowLadder ladder, int late, String rule, int pool) {}

    /**
     * INT-59: how many finished each step so far, people who left or went further included, and how many joined. seats: the positions to
     * fill; null when an opening doesn't say.
     */
    public record FlowLadder(java.util.Map<String, Integer> finished, int joined, Integer seats) {}

    /** Candidates in these openings who were sent a coding assignment, in the app or outside it, handed one in, and wait for its review. */
    public record FlowCoding(int sent, int handedIn, int toReview) {}

    /** One thing that happened to the candidate (newest last). */
    public record Event(Instant at, String icon, String title, String detail) {}

    /** external: opens outside ATS Grove (a pull request, a recording). */
    public record StepLink(String label, String href, boolean external) {}

    /**
     * PIPE-54: one step of the hiring flow for a candidate. state: DONE, NOW (being arranged or waited for), NEXT (not started) or
     * SKIPPED (a later step started without it). result: in a few words; who: the people who did it. mark: the status the hiring
     * team gave it (PIPE-58), null when it follows what happened in the app. scorecard: the coding assignment that was handed in, when the
     * viewer may see its reviews (ASMT-59).
     */
    public record Step(String key, String label, String state, String result, String who, Instant at, List<StepLink> links, StepStatus mark,
            List<StepNote> notes, UUID scorecard) {

        public Step(String key, String label, String state, String result, String who, Instant at, List<StepLink> links) {
            this(key, label, state, result, who, at, links, null, List.of(), null);
        }

        public Step(String key, String label, String state, String result, String who, Instant at, List<StepLink> links, StepStatus mark) {
            this(key, label, state, result, who, at, links, mark, List.of(), null);
        }

        public Step withScorecard(UUID takeHomeId) {
            return new Step(key, label, state, result, who, at, links, mark, notes, takeHomeId);
        }

        public Step with(List<StepNote> notes) {
            return new Step(key, label, state, result, who, at, links, mark, notes, scorecard);
        }
    }

    /** PIPE-61: something said, sent or noted at a step, newest first. how: Email, Call, Note…; in: the candidate said or sent it. */
    public record StepNote(Instant at, String how, boolean in, String who, String text) {}

    /** PIPE-58: note is for the team, in the candidate's history. */
    public record StepStatusRequest(@NotNull StepStatus status, @Size(max = 2000) String note) {}

    public record Journey(UUID applicationId, UUID jobId, String name, String email, String jobTitle, String stage, String step,
            String waitingOn, List<Step> steps, List<Event> events) {}
}
