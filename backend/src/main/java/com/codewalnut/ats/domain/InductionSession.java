package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/**
 * One session of a new hire's Induction Program (ONB-29..33, ADR-0042): a trainer runs it over Google Meet; it has
 * materials, the recording, a quiz and an exercise. A session belongs to one packet, so the new hire's quiz result
 * and exercise are kept on it.
 */
@Entity
@Table(name = "induction_session")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InductionSession extends CompanyOwned {

    public static final String PLANNED = "PLANNED";
    public static final String SCHEDULED = "SCHEDULED";
    public static final String HELD = "HELD";

    public static final String SUBMITTED = "SUBMITTED";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String SENT_BACK = "SENT_BACK";

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "packet_id", nullable = false)
    private UUID packetId;

    @Column(name = "task_id", nullable = false)
    private UUID taskId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "trainer_id")
    private UUID trainerId;

    /** ONB-47: colleagues also invited to the Meet (comma-separated user ids). */
    @Column(name = "guest_ids", columnDefinition = "TEXT")
    private String guestIds;

    @Column(name = "planned_date")
    private LocalDate plannedDate;

    @Builder.Default
    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes = 60;

    @Builder.Default
    @Column(nullable = false, length = 20)
    private String status = PLANNED;

    @Column(name = "starts_at")
    private Instant startsAt;

    @Column(name = "meet_link", length = 500)
    private String meetLink;

    @Column(name = "calendar_event_id", length = 255)
    private String calendarEventId;

    @Column(name = "calendar_link", length = 1000)
    private String calendarLink;

    @Column(name = "scheduled_by", length = 254)
    private String scheduledBy;

    @Column(name = "held_at")
    private Instant heldAt;

    /** ONB-34: the automatic WhatsApp reminders a day and an hour before; cleared when the session moves. */
    @Column(name = "reminder_day_at")
    private Instant reminderDayAt;

    @Column(name = "reminder_hour_at")
    private Instant reminderHourAt;

    /** The last reminder someone sent with "Send reminder", and what it reached. */
    @Column(name = "reminded_at")
    private Instant remindedAt;

    @Column(name = "reminded_by_id")
    private UUID remindedById;

    @Column(name = "reminder_note", length = 500)
    private String reminderNote;

    /** Materials as JSON (see {@code OnboardingFiles}); the bytes are in {@code onboarding_file}. */
    @Column(name = "materials_json", columnDefinition = "TEXT")
    private String materialsJson;

    @Column(name = "recording_url", length = 1000)
    private String recordingUrl;

    @Column(columnDefinition = "MEDIUMTEXT")
    private String transcript;

    @Column(name = "recording_summary", columnDefinition = "TEXT")
    private String recordingSummary;

    /** The quiz with its right answers, as JSON (see {@code InductionQuiz}); never sent to the new hire. */
    @Column(name = "quiz_json", columnDefinition = "TEXT")
    private String quizJson;

    @Builder.Default
    @Column(name = "pass_mark", nullable = false)
    private int passMark = 70;

    @Column(name = "quiz_score")
    private Integer quizScore;

    @Builder.Default
    @Column(name = "quiz_attempts", nullable = false)
    private int quizAttempts = 0;

    @Column(name = "quiz_passed_at")
    private Instant quizPassedAt;

    @Column(name = "exercise_prompt", columnDefinition = "TEXT")
    private String exercisePrompt;

    /** What a good answer looks like, one point per line, for the AI's first review. */
    @Column(name = "exercise_good", columnDefinition = "TEXT")
    private String exerciseGood;

    @Column(name = "exercise_status", length = 20)
    private String exerciseStatus;

    @Column(name = "exercise_answer", columnDefinition = "TEXT")
    private String exerciseAnswer;

    @Column(name = "exercise_link", length = 1000)
    private String exerciseLink;

    @Column(name = "exercise_submitted_at")
    private Instant exerciseSubmittedAt;

    /** The AI's first review of the exercise, as JSON (see {@code OnboardingChecks}). */
    @Column(name = "exercise_check_json", columnDefinition = "TEXT")
    private String exerciseCheckJson;

    @Column(name = "exercise_reviewed_by_id")
    private UUID exerciseReviewedById;

    @Column(name = "exercise_reviewed_at")
    private Instant exerciseReviewedAt;

    @Column(name = "exercise_comment", length = 1000)
    private String exerciseComment;

    /** ONB-39: the times HR proposed (JSON list of local India times), who proposed them and when. */
    @Column(name = "proposed_slots", columnDefinition = "TEXT")
    private String proposedSlots;

    @Column(name = "proposed_by", length = 254)
    private String proposedBy;

    @Column(name = "proposed_at")
    private Instant proposedAt;

    /** The proposed time the trainer accepted (India time); the Meet invite goes for it. */
    @Column(name = "accepted_slot")
    private java.time.LocalDateTime acceptedSlot;

    /** The trainer's reply when none of the times work. */
    @Column(name = "proposal_reply", columnDefinition = "TEXT")
    private String proposalReply;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public boolean hasQuiz() {
        return quizJson != null && !quizJson.isBlank();
    }

    public boolean hasExercise() {
        return exercisePrompt != null && !exercisePrompt.isBlank();
    }

    /** Done: it took place, the quiz (if any) is passed and the exercise (if any) accepted. */
    public boolean done() {
        return HELD.equals(status) && (!hasQuiz() || quizPassedAt != null)
                && (!hasExercise() || ACCEPTED.equals(exerciseStatus));
    }
}
