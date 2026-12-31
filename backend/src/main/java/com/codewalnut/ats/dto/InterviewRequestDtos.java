package com.codewalnut.ats.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** PIPE-40: personal interview requests: profiles to the interviewers, time windows from the candidate, the Meet. */
public final class InterviewRequestDtos {

    private InterviewRequestDtos() {}

    /** subject and message: the email to the interviewers (from a template, edited); the candidate gets the standard one. */
    public record CreateRequest(@NotEmpty @Size(max = 50) List<UUID> applicationIds,
            @NotEmpty @Size(max = 10) List<@NotBlank String> interviewerEmails, @Size(max = 254) String schedulerEmail,
            @Min(15) @Max(240) int durationMinutes, @NotBlank @Size(max = 200) String subject, @Size(max = 5000) String message,
            com.codewalnut.ats.domain.InterviewRound round) {}

    public record CreateResult(int created, List<String> skipped, String message) {}

    /** A time window the candidate can do, India time. */
    public record Window(@NotNull LocalDate date, @NotNull LocalTime from, @NotNull LocalTime to) {}

    public record Person(String name, String email) {}

    /** canSchedule: the viewer is an interviewer or the scheduler on it, or runs hiring. */
    public record View(UUID id, UUID applicationId, UUID jobId, String jobTitle, String candidateName, String candidateEmail,
            Integer aiScore, UUID aiReviewId, String status, String statusLabel, List<Person> interviewers, Person scheduler,
            int durationMinutes, List<Window> windows, String candidateNote, Instant windowsAt, Instant scheduledAt,
            String meetLink, String candidateLink, Instant createdAt, String createdBy, boolean canSchedule,
            com.codewalnut.ats.domain.InterviewRound round, UUID interviewId,
            /** INT-47: what happened to the interviewers' email when it was just scheduled; null otherwise. */
            String notice) {}

    public record ScheduleRequest(@NotNull LocalDateTime startsAt) {}

    /**
     * The candidate's page, from their private link (no sign-in). round: null when it has no named one. asksJoining (CAND-14): they haven't
     * said yet when they can join and what they expect; their answers never come back to this page.
     */
    public record PublicView(String firstName, String jobTitle, int durationMinutes, String status, List<Window> windows,
            String note, Instant scheduledAt, String meetLink, com.codewalnut.ats.domain.InterviewRound round, boolean asksJoining) {}

    public record WindowsRequest(@NotEmpty @Size(max = 3) List<@Valid Window> windows, @Size(max = 1000) String note) {}
}
