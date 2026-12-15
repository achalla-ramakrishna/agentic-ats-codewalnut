package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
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
 * ASMT-50: one candidate's live hands-on session. The token is the private link (the only key) the interviewer shares
 * on the call; the candidate hands in their repo there; the interviewer scores the rubric.
 */
@Entity
@Table(name = "hands_on_session")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class HandsOnSession extends CompanyOwned {

    @Id
    @Column(length = 64)
    private String token;

    @Column(name = "assignment_id", nullable = false)
    private UUID assignmentId;

    @Column(name = "application_id", nullable = false)
    private UUID applicationId;

    @Column(name = "created_by", nullable = false, length = 254)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "opened_at")
    private Instant openedAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "repo_url", length = 500)
    private String repoUrl;

    @Column(name = "candidate_notes", columnDefinition = "TEXT")
    private String candidateNotes;

    /** {criterion: 1-5} */
    @Column(name = "scores_json", columnDefinition = "TEXT")
    private String scoresJson;

    @Column(name = "interviewer_notes", columnDefinition = "TEXT")
    private String interviewerNotes;

    /** HIRE, MAYBE or NO_HIRE. */
    @Column(length = 20)
    private String verdict;

    @Column(name = "scored_by", length = 254)
    private String scoredBy;

    @Column(name = "scored_at")
    private Instant scoredAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }
}
