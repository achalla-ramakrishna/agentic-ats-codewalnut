package com.codewalnut.ats.dto;

import com.codewalnut.ats.dto.OnboardingDtos.FileView;
import com.codewalnut.ats.dto.OnboardingDtos.Person;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** The Induction Program (ONB-29..33, ADR-0042): sessions, the mentor, materials, recordings, quizzes, exercises. */
public final class InductionDtos {

    private InductionDtos() {}

    // ---- Staff

    /** answer: the index of the right option; null where the viewer must not see it. */
    public record Question(UUID id, String question, List<String> options, Integer answer) {}

    public record Check(String check, boolean passed, String reason) {}

    /** The AI's first review of an exercise; ai false when simple word matching did it. */
    public record Review(List<Check> checks, String verdict, boolean ai) {}

    /** A recording of the same session for an earlier hire, newest first: same client first. */
    public record EarlierRecording(String clientName, Instant heldAt, String recordingUrl, String summary) {}

    public record SessionView(UUID id, int position, String title, String description, Person trainer,
            LocalDate plannedDate, int durationMinutes, String status, String statusLabel, Instant startsAt,
            String meetLink, String calendarLink, String scheduledBy, Instant heldAt, List<FileView> materials,
            String recordingUrl, boolean hasTranscript, String recordingSummary, List<EarlierRecording> earlier,
            List<Question> quiz, int passMark, Integer quizScore, int quizAttempts, Instant quizPassedAt,
            String exercisePrompt, String exerciseGood, String exerciseStatus, String exerciseAnswer,
            String exerciseLink, Instant exerciseSubmittedAt, Review exerciseReview, Person exerciseReviewedBy,
            Instant exerciseReviewedAt, String exerciseComment, boolean done, boolean canEdit, Reminders reminders,
            Proposal proposal, List<Person> guests) {}

    /**
     * ONB-39: the times HR proposed and what the trainer said. waitingForInvite: a time was accepted but the Meet
     * invite hasn't gone yet; canPropose: the viewer is a coordinator; canAnswer: the viewer is the trainer.
     */
    public record Proposal(List<java.time.LocalDateTime> slots, String proposedBy, Instant proposedAt,
            java.time.LocalDateTime accepted, String reply, boolean waitingForInvite, boolean canPropose, boolean canAnswer) {}

    public record ProposeRequest(@jakarta.validation.constraints.NotEmpty @jakarta.validation.constraints.Size(max = 3)
            List<java.time.LocalDateTime> slots, @Min(15) @Max(480) Integer durationMinutes) {}

    public record AcceptRequest(@NotNull java.time.LocalDateTime slot) {}

    public record DeclineRequest(@jakarta.validation.constraints.Size(max = 1000) String note) {}

    /** What happened, in a sentence, with the session as it now is. */
    public record PlanResult(SessionView session, String message) {}

    public record SendAcceptedResult(int sent, String message, List<UUID> scheduled) {}

    /**
     * ONB-34, for those who run the session: the automatic WhatsApp reminders (a day and an hour before) and the
     * last reminder sent by hand. autoWhatsApp: they will go; otherwise autoProblem says why not. whatsAppLink: a
     * click-to-chat link with the reminder, to send from your own WhatsApp.
     */
    public record Reminders(boolean autoWhatsApp, String autoProblem, Instant dayAt, Instant hourAt,
            Instant lastAt, Person lastBy, String lastNote, String whatsAppLink) {}

    /** canManage: may add or remove sessions; canSetMentor: a coordinator. */
    public record InductionView(UUID packetId, UUID taskId, String newHireName, String newHireEmail, String clientName,
            LocalDate joiningDate, Person mentor, List<SessionView> sessions, int done, int total, int percent,
            boolean canManage, boolean canSetMentor, boolean usesAi, String notice) {

        /** notice: what was just sent (e.g. after naming a mentor), shown once on the page. */
        public InductionView withNotice(String notice) {
            return new InductionView(packetId, taskId, newHireName, newHireEmail, clientName, joiningDate, mentor,
                    sessions, done, total, percent, canManage, canSetMentor, usesAi, notice);
        }
    }

    public record QuestionInput(
            @NotBlank @Size(max = 500) String question,
            @NotNull @Size(min = 2, max = 6) List<@NotBlank @Size(max = 200) String> options,
            @NotNull @Min(0) @Max(5) Integer answer) {}

    /** Null leaves a field as it is; an empty string clears it. */
    public record UpdateSessionRequest(
            @Size(max = 200) String title,
            @Size(max = 4000) String description,
            UUID trainerId,
            Boolean clearTrainer,
            LocalDate plannedDate,
            @Min(15) @Max(480) Integer durationMinutes,
            @Size(max = 1000) String recordingUrl,
            @Size(max = 300_000) String transcript,
            @Size(max = 20) List<@Valid QuestionInput> quiz,
            @Min(10) @Max(100) Integer passMark,
            @Size(max = 4000) String exercisePrompt,
            @Size(max = 2000) String exerciseGood,
            @Size(max = 10) List<@NotNull UUID> guestIds) {}

    public record AddSessionRequest(@NotBlank @Size(max = 200) String title, @Size(max = 4000) String description) {}

    public record AddInductionRequest(@Size(max = 20) List<@NotBlank @Size(max = 200) String> sessions) {}

    /** startsAt: local time in India. */
    public record ScheduleRequest(@NotNull LocalDateTime startsAt, @Min(15) @Max(480) Integer durationMinutes) {}

    public record HeldRequest(boolean held) {}

    public record MentorRequest(UUID mentorId) {}

    public record MaterialsRequest(@NotNull @Size(min = 1, max = 20) List<UUID> fileIds) {}

    public record ReviewRequest(boolean accept, @Size(max = 1000) String comment) {}

    public record QuizDraft(List<Question> questions, boolean ai) {}

    /** A trainer's or mentor's induction work across packets (ONB-33). */
    public record MyInduction(UUID packetId, String newHireName, String clientName, LocalDate joiningDate,
            boolean mentor, int done, int total, List<MySession> sessions) {}

    public record MySession(UUID id, String title, String status, String statusLabel, Instant startsAt,
            LocalDate plannedDate, String meetLink, boolean reviewWaiting, boolean done) {}

    // ---- The new hire (portal)

    public record HireQuestion(UUID id, String question, List<String> options) {}

    public record HireQuiz(List<HireQuestion> questions, int passMark, Integer score, int attempts, boolean passed) {}

    public record HireExercise(String prompt, String status, String statusLabel, String answer, String link,
            String comment, String verdict) {}

    public record HireSession(UUID id, String title, String description, String trainer, LocalDate plannedDate,
            Instant startsAt, int durationMinutes, String meetLink, String status, String statusLabel, boolean done,
            List<FileView> materials, String recordingUrl, String recordingSummary, List<EarlierRecording> earlier,
            HireQuiz quiz, HireExercise exercise) {}

    public record HireInduction(String mentorName, String mentorEmail, List<HireSession> sessions, int done,
            int total) {}

    public record TakeQuizRequest(@NotNull @Size(max = 20) List<Integer> answers) {}

    public record QuizResult(int score, boolean passed, int passMark, List<UUID> wrong, HireSession session) {}

    public record SubmitExerciseRequest(@Size(max = 10_000) String answer, @Size(max = 1000) String link) {}
}
