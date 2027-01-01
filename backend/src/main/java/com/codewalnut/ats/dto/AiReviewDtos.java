package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.AiInterviewVerdict.Decision;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.Stage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** People's verdicts on completed AI interviews (AINT-21): does the candidate go to the next round? */
public final class AiReviewDtos {

    private AiReviewDtos() {}

    /** A mark on one answer (by question position): GOOD, OK or WEAK, with an optional note. */
    public record AnswerMark(int position, @Pattern(regexp = "GOOD|OK|WEAK") String mark, @Size(max = 1000) String note) {}

    /** notes: for the team, what the reviewer wants next; emailTeam: email the verdict to who sent the interview (AINT-37). */
    public record VerdictRequest(@NotNull Decision decision, @Size(max = 4000) String feedback,
            @Valid @Size(max = 100) List<AnswerMark> marks, @Size(max = 2000) String notes, Boolean emailTeam) {

        public VerdictRequest(Decision decision, String feedback, List<AnswerMark> marks) {
            this(decision, feedback, marks, null, null);
        }
    }

    public record VerdictView(String reviewerName, String reviewerEmail, Decision decision, String decisionLabel,
            String feedback, List<AnswerMark> marks, Instant updatedAt, boolean mine, String notes) {}

    /** What reviewers judge answers against (AINT-39); fromDescription: read from the JD's headings, not set by hand. */
    public record JobBrief(String title, String description, List<String> mustHaves, List<String> niceToHaves, boolean fromDescription) {}

    /** The candidate's résumé beside their answers (AINT-39): the file, if any, and what the AI read from it. */
    public record ResumeBrief(String fileName, String headline, String currentRole, String education, List<String> skills,
            List<com.codewalnut.ats.client.ResumeInsight.Experience> experience, List<com.codewalnut.ats.client.ResumeInsight.Project> projects) {}

    /** A reviewer and their list (AINT-39): assigned and still to review, and reviewed. */
    public record Reviewer(String name, String email, int toReview, int reviewed) {}

    /** Assign interviews to a reviewer (null: unassign): the ticked ones, or the next {count} waiting in an opening. */
    public record AssignRequest(@Size(max = 254) String reviewerEmail, @Size(max = 300) List<UUID> inviteIds,
            @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(200) Integer count, UUID jobId, boolean email) {}

    public record AssignResult(int assigned, String emailResult) {}

    /** Who decided what, for lists. */
    public record VerdictBrief(String reviewerName, Decision decision) {}

    /** A completed AI interview in the review list. mine: the signed-in person's decision, if any. match: the order of the list (ASMT-60). */
    public record QueueRow(UUID inviteId, String candidateName, UUID jobId, String jobTitle, Stage stage, Instant submittedAt,
            Integer aiScore, AssessmentInvite.Evaluation evaluation, Decision mine, List<VerdictBrief> verdicts, String assignedTo, boolean assignedToMe,
            MatchDtos.Match match) {}

    public record Queue(List<QueueRow> interviews, int toReview) {}

    /**
     * One interview to review: the answers (videos, transcripts, written answers), the AI review and everyone's verdicts.
     * emailTo: who a saved verdict is emailed to; emailResult: after a save, what happened. job and resume: what to judge
     * the answers against (AINT-39); assignedTo: whose list it is on.
     */
    public record ReviewPage(UUID inviteId, String candidateName, UUID jobId, String jobTitle, Stage stage,
            AssessmentDtos.InviteDetail detail, List<VerdictView> verdicts,
            String emailTo, String emailResult,
            JobBrief job, ResumeBrief resume, String assignedTo,
            /** INT-49: the version for this candidate's interviewer: read only, without salary. */
            boolean forInterviewer) {}
}
