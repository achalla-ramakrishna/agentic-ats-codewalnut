package com.codewalnut.ats.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** ASMT-52: take-home coding assignments from a starter repository. */
public final class TakeHomeDtos {

    private TakeHomeDtos() {}

    public record TemplateView(String key, String title, String repoUrl, String summary, List<String> rubric, String stack, String timebox,
            List<String> handIn, int defaultHours) {}

    /** revision: the branch, tag or commit candidates start from (pin a tag or commit so everyone gets the same code). */
    public record SendRequest(@NotEmpty @Size(max = 50) List<UUID> applicationIds, @NotBlank String template,
            @Size(max = 100) String revision, @Min(1) @Max(16) int effortHours, @Min(1) @Max(30) int dueDays,
            @Size(max = 254) String reviewerEmail, @Size(max = 200) String reviewerGithub, boolean email) {}

    /** ASMT-56: an assignment sent outside the app; handedInAt and url (a pull request or repository on GitHub) once work came back. */
    public record Recorded(@NotNull UUID applicationId, @NotNull Instant sentAt, Instant handedInAt, @Size(max = 500) String url) {}

    public record RecordRequest(@NotBlank String template, @NotEmpty @Size(max = 200) List<@Valid Recorded> assignments) {}

    /** recorded: new or changed; handedIn: how many of those came back. */
    public record RecordResult(int recorded, int handedIn, List<String> skipped) {}

    public record SendResult(int sent, List<String> skipped, String message) {}

    public record View(UUID id, UUID applicationId, UUID jobId, String jobTitle, String candidateName, String template,
            String templateTitle, String repoUrl, String revision, int effortHours, Instant dueAt, String reviewerName,
            String reviewerEmail, String status, String statusLabel, Instant sentAt, Instant openedAt, Instant submittedAt,
            String prUrl, String candidateNotes, List<String> rubric, Map<String, Integer> scores, String reviewNotes,
            String verdict, String reviewedBy, Instant reviewedAt, String link, boolean canReview, ReviewDetail review,
            /** The viewer's own unfinished review; null when there is none. */
            ReviewRequest draft,
            /** ASMT-56: sent outside the app and recorded here. */
            boolean outside,
            /** ASMT-58: the AI's reading of the code; null when there is none. */
            CodeReviewDtos.Summary codeReview,
            /** ASMT-60: the order of the list; null outside a list. */
            MatchDtos.Match match) {}

    /** ASMT-55: comments: per rubric area, for the areas that have one. ask: what the interviewer should ask about. */
    public record ReviewDetail(Map<String, String> comments, String good, String improve, String ask, String reason) {}

    /** draft: keep it unfinished, for this reviewer only; otherwise the verdict and its reason are required. */
    public record ReviewRequest(Map<String, Integer> scores, @Size(max = 5000) String notes, String verdict,
            @Size(max = 20) Map<@Size(max = 300) String, @Size(max = 2000) String> comments, @Size(max = 5000) String good,
            @Size(max = 5000) String improve, @Size(max = 5000) String ask, @Size(max = 2000) String reason, Boolean draft) {}

    /** The opening's JD, which a reviewer can't open elsewhere; description is null when it has none. */
    public record JobText(String title, String description) {}

    public record PublicView(String firstName, String jobTitle, String title, String brief, String repoUrl, String revision,
            int effortHours, Instant dueAt, String reviewerGithub, String status, String prUrl, String notes, boolean late) {}

    public record SubmitRequest(@NotBlank @Size(max = 500) String prUrl, @Size(max = 3000) String notes) {}
}
