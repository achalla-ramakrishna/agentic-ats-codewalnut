package com.codewalnut.ats.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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

    public record SendResult(int sent, List<String> skipped, String message) {}

    public record View(UUID id, UUID applicationId, UUID jobId, String jobTitle, String candidateName, String template,
            String templateTitle, String repoUrl, String revision, int effortHours, Instant dueAt, String reviewerName,
            String reviewerEmail, String status, String statusLabel, Instant sentAt, Instant openedAt, Instant submittedAt,
            String prUrl, String candidateNotes, List<String> rubric, Map<String, Integer> scores, String reviewNotes,
            String verdict, String reviewedBy, Instant reviewedAt, String link, boolean canReview) {}

    public record ReviewRequest(Map<String, Integer> scores, @Size(max = 5000) String notes, String verdict) {}

    public record PublicView(String firstName, String jobTitle, String title, String brief, String repoUrl, String revision,
            int effortHours, Instant dueAt, String reviewerGithub, String status, String prUrl, String notes, boolean late) {}

    public record SubmitRequest(@NotBlank @Size(max = 500) String prUrl, @Size(max = 3000) String notes) {}
}
