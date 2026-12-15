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
 * ASMT-50: the opening's hands-on coding assignment. Drafted from the JD (by the AI or a built-in template), edited by
 * the hiring team, sent to the interviewers to approve, then worked on live by candidates from a private link. Lists
 * (requirements, deliverables, rubric…) are one item per line.
 */
@Entity
@Table(name = "hands_on_assignment")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class HandsOnAssignment extends CompanyOwned {

    public static final String DRAFT = "DRAFT";
    public static final String IN_REVIEW = "IN_REVIEW";
    public static final String APPROVED = "APPROVED";
    public static final String CHANGES_REQUESTED = "CHANGES_REQUESTED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String brief;

    @Column(columnDefinition = "TEXT")
    private String requirements;

    @Column(name = "open_questions", columnDefinition = "TEXT")
    private String openQuestions;

    @Column(columnDefinition = "TEXT")
    private String deliverables;

    @Column(columnDefinition = "TEXT")
    private String rubric;

    @Column(columnDefinition = "TEXT")
    private String walkthrough;

    @Column(nullable = false)
    private int minutes;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "drafted_by_ai", nullable = false)
    private boolean draftedByAi;

    /** The interviewers asked to approve it (emails, comma-separated). */
    @Column(columnDefinition = "TEXT")
    private String asked;

    /** Their answers: [{email, name, decision (APPROVED|CHANGES), comment, at}]. */
    @Column(name = "reviews_json", columnDefinition = "TEXT")
    private String reviewsJson;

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
