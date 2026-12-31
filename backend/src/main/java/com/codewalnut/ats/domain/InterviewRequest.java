package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * PIPE-40: a personal interview being arranged for one candidate. The candidate gives time windows from a private
 * link (the token); an interviewer or the scheduler picks a time and the Google Meet goes out (interviewId).
 */
@Entity
@Table(name = "interview_request")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class InterviewRequest extends CompanyOwned {

    public static final String WAITING = "WAITING";
    public static final String WINDOWS_GIVEN = "WINDOWS_GIVEN";
    public static final String SCHEDULED = "SCHEDULED";
    public static final String CANCELLED = "CANCELLED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "application_id", nullable = false)
    private UUID applicationId;

    @Column(nullable = false, length = 64)
    private String token;

    /** Interviewers' emails, comma-separated. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String interviewers;

    @Column(name = "scheduler_email", length = 254)
    private String schedulerEmail;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String message;

    /** INT-40: the in person interview or the HR round; null when it has no named round. */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "interview_round", length = 20)
    private InterviewRound round;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(nullable = false, length = 20)
    private String status;

    /** [{date, from, to}] in India time, from the candidate. */
    @Column(name = "windows_json", columnDefinition = "TEXT")
    private String windowsJson;

    @Column(name = "candidate_note", columnDefinition = "TEXT")
    private String candidateNote;

    @Column(name = "windows_at")
    private Instant windowsAt;

    /** CAND-14: the candidate's own answers about joining us, as a JoiningRequest. Holds pay, so only JoiningService reads it. */
    @Column(name = "joining_json", columnDefinition = "TEXT")
    private String joiningJson;

    @Column(name = "joining_at")
    private Instant joiningAt;

    @Column(name = "interview_id")
    private UUID interviewId;

    @Column(name = "created_by", nullable = false, length = 254)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
