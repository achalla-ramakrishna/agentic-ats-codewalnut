package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.dto.InterviewDtos.InterviewResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** Interview feedback (INT-24…): staff only. */
public final class FeedbackDtos {

    private FeedbackDtos() {}

    /** rating: 1–4, or null when it wasn't assessed; notDiscussed: the interviewer said so (INT-50), rather than leaving it blank. */
    public record Rating(@NotBlank @Size(max = 100) String competency, @Min(1) @Max(4) Integer rating, @Size(max = 2000) String note,
            Boolean notDiscussed) {
        public Rating(String competency, Integer rating, String note) {
            this(competency, rating, note, null);
        }
    }

    /** INT-50: whether the AI interview matches what the interviewer saw. */
    public enum AiMatch { YES, PARTLY, NO }

    /** INT-50: what only the detailed form asks. coding: how they explained their coding assignment; forHr: what HR should check. */
    public record Detail(@Size(max = 10) List<@Valid Rating> coding, AiMatch aiMatch, @Size(max = 2000) String aiDifference,
            @Size(max = 2000) String forHr) {}

    /** INT-51: what HR learns in the HR round, for the offer. */
    public record HrFacts(@Size(max = 200) String expectedPay, @Size(max = 200) String noticePeriod, java.time.LocalDate canJoinOn) {}

    /** How detail and hr are kept with the feedback. */
    public record Extra(Detail detail, HrFacts hr) {}

    public record FeedbackRequest(
            @NotNull InterviewFeedback.Attendance attendance,
            @Size(max = 30) List<@Valid Rating> ratings,
            @Size(max = 5000) String strengths,
            @Size(max = 5000) String concerns,
            @Size(max = 5000) String questionsAsked,
            InterviewFeedback.Recommendation recommendation,
            @Size(max = 5000) String notes,
            /** true: save as a private draft (nothing required yet); false or null: submit. */
            Boolean draft,
            /** Why they accepted or rejected; required to submit (INT-50). */
            @Size(max = 2000) String reason,
            /** From the detailed form; null (the short form) keeps what was there. */
            @Valid Detail detail,
            /** HR round only; null keeps what was there. */
            @Valid HrFacts hr) {}

    public record FeedbackView(
            String authorEmail, String authorName, InterviewFeedback.Attendance attendance, List<Rating> ratings,
            Double averageRating, String strengths, String concerns, String questionsAsked,
            InterviewFeedback.Recommendation recommendation, String notes, Instant submittedAt, Instant updatedAt, boolean draft,
            String reason, Detail detail, HrFacts hr) {}

    /** MUST and NICE come from the opening's JD; GENERAL is asked in every interview. */
    public enum Need { MUST, NICE, GENERAL }

    /** A competency to rate, with what each level looks like. */
    public record Competency(String name, String guidance, Need need) {
        public Competency(String name, String guidance) {
            this(name, guidance, Need.GENERAL);
        }
    }

    /**
     * The feedback page for one interview. others: the rest of the panel's feedback, shown only once
     * you have submitted yours (or if you aren't on the panel); hiddenCount: how many are held back. competencies: what to
     * rate, from the opening (INT-44); areasFrom: where they came from, in words. jobDescription: the JD, which an
     * interviewer can't open elsewhere (INT-46); null when the opening has none. detailed: whether this round has the
     * detailed form (INT-50); codingAreas: what it asks about the coding assignment.
     */
    public record InterviewFeedbackPage(
            InterviewResponse interview, boolean onPanel, boolean canSubmit, FeedbackView mine, List<FeedbackView> others,
            int hiddenCount, List<Competency> competencies, String areasFrom, String jobDescription, boolean detailed,
            List<Competency> codingAreas) {}

    /** One line per interview in the candidate's panel: who has given feedback and what they recommend. */
    public record FeedbackSummary(java.util.UUID interviewId, int submitted, int panelSize, List<InterviewFeedback.Recommendation> recommendations,
            boolean mineSubmitted, boolean visible) {}

    /** INT-41: who was emailed for their feedback, and who couldn't be and why. */
    public record AskFeedbackResult(List<String> asked, List<String> notAsked, String message) {}

    /**
     * An interview that has started (last 30 days), with where its feedback stands. settled: nobody needs its result any more, because
     * the hiring team said how it went (PIPE-58) or the candidate has gone further or left (INT-55).
     */
    public record RecentInterview(InterviewResponse interview, int submitted, int panelSize, boolean onPanel, boolean mineSubmitted,
            boolean canSubmit, boolean settled) {}
}
