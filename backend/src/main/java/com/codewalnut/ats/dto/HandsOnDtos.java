package com.codewalnut.ats.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** ASMT-50: the opening's hands-on coding assignment, its approval by the interviewers, and candidates' live sessions. */
public final class HandsOnDtos {

    private HandsOnDtos() {}

    public record Person(String name, String email) {}

    public record Review(String email, String name, String decision, String comment, Instant at) {}

    public record Session(String token, UUID applicationId, String candidateName, String link, Instant createdAt,
            Instant openedAt, Instant submittedAt, String repoUrl, String candidateNotes, Map<String, Integer> scores,
            String interviewerNotes, String verdict, String scoredBy, Instant scoredAt) {}

    /** canEdit: the hiring team (draft, edit, send for approval); canRun: interviewers (sessions, scores). */
    public record View(UUID id, UUID jobId, String jobTitle, String title, String brief, List<String> requirements,
            List<String> openQuestions, List<String> deliverables, int minutes, List<String> rubric, List<String> walkthrough,
            String status, String statusLabel, boolean draftedByAi, List<Person> asked, List<Review> reviews,
            List<Session> sessions, boolean canEdit, boolean canRun, boolean canReview, Instant updatedAt) {}

    public record SaveRequest(@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 6000) String brief,
            @Size(max = 6000) String requirements, @Size(max = 3000) String openQuestions, @Size(max = 3000) String deliverables,
            @Min(30) @Max(480) int minutes, @Size(max = 4000) String rubric, @Size(max = 4000) String walkthrough) {}

    public record AskRequest(@NotEmpty @Size(max = 10) List<@NotBlank String> emails) {}

    public record ReviewRequest(@NotNull @Pattern(regexp = "APPROVED|CHANGES") String decision, @Size(max = 2000) String comment) {}

    public record SessionRequest(@NotNull UUID applicationId) {}

    public record ScoreRequest(@NotNull Map<String, @Min(1) @Max(5) Integer> scores, @Size(max = 4000) String notes,
            @Pattern(regexp = "HIRE|MAYBE|NO_HIRE") String verdict) {}

    /** What happened, in a sentence, with the assignment as it now is. */
    public record Result(View assignment, String message) {}

    /** The candidate's page, from their private link (no sign-in). */
    public record PublicView(String firstName, String jobTitle, String title, String brief, List<String> requirements,
            List<String> openQuestions, List<String> deliverables, int minutes, boolean submitted, String repoUrl, String notes) {}

    public record SubmitRequest(@NotBlank @Size(max = 500) String repoUrl, @Size(max = 4000) String notes) {}
}
