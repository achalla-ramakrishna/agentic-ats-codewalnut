package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/**
 * One question the AI asked on a live AI call (AINT-29) and the candidate's spoken answer. The answer's video is an
 * {@link InterviewVideo} whose question id is this turn's id.
 */
@Entity
@Table(name = "interview_call_turn")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterviewCallTurn extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "invite_id", nullable = false)
    private UUID inviteId;

    @Column(nullable = false)
    private int position;

    /** An {@link InterviewPhase} name. */
    @Column(nullable = false, length = 30)
    private String phase;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String question;

    /** What the candidate said (speech-to-text); null until answered, "" when nothing was heard. */
    @Column(columnDefinition = "TEXT")
    private String answer;

    private Integer seconds;

    @Column(name = "answered_at")
    private Instant answeredAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
