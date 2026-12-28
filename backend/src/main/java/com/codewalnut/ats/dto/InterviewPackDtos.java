package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.InterviewStatus;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * INT-46: the candidate pack: everything the earlier steps produced, for the people running one interview. Never the
 * candidate's phone, email or salary, and never for the candidate or a client.
 */
public final class InterviewPackDtos {

    private InterviewPackDtos() {}

    /** fileName: the original résumé to open, or null when none is on file. */
    public record Resume(String fileName, Integer fitPercent, String headline, String currentRole, String education, List<String> skills) {}

    public record Verdict(String reviewer, String decision, String feedback) {}

    /** canOpen: whether the viewer may also watch the full AI interview. */
    public record AiInterview(UUID inviteId, String title, Integer score, String summary, List<String> strengths, List<String> toCheck,
            Instant submittedAt, List<Verdict> verdicts, boolean canOpen) {}

    public record Score(String area, int score, String comment) {}

    /** reviewNotes: only for reviews from before the reason, good, improve and ask were asked separately (ASMT-55). */
    public record Coding(String title, String status, String prUrl, String verdict, List<Score> scores, String reviewNotes, String reviewer,
            Instant submittedAt, String candidateNotes, String reason, String good, String improve, String ask,
            /** ASMT-58: the AI's reading of the code; null when there is none. */
            CodeReviewDtos.Summary codeReview) {}

    /** Someone's feedback on an earlier interview: their decision and why. forHr: what HR should check, for HR and the hiring team. */
    public record Opinion(String author, String decision, String strengths, String concerns, String questionsAsked, String notes,
            String reason, String forHr) {}

    /** hidden: feedback held back because the viewer was on that interview and hasn't given theirs (INT-26). */
    public record EarlierInterview(UUID interviewId, String title, InterviewRound round, Instant startAt, List<Opinion> feedback, int hidden,
            String recordingUrl, String transcript) {}

    /** missing: what an interviewer would expect here and isn't there yet, in words. */
    public record Pack(UUID interviewId, String candidateName, UUID jobId, String jobTitle, InterviewRound round, InterviewStatus status,
            Instant startAt, Instant endAt, String meetLink, List<String> missing, Resume resume, List<AiInterview> aiInterviews,
            Coding coding, List<EarlierInterview> earlier, String recordingUrl, String transcript, boolean canEditRecording) {}

    /** What the interviewers would be sent about this candidate if the caller booked the interview now, what isn't there, and who is copied. */
    public record Readiness(UUID applicationId, String candidateName, List<String> has, List<String> missing, List<String> copied) {}

    /** INT-48: a Fathom (or other) recording link and the transcript; blank clears it. */
    public record RecordingRequest(@Size(max = 1000) String recordingUrl, @Size(max = 300_000) String transcript) {}

    public record SendResult(List<String> sent, List<String> notSent, String message) {}
}
