package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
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
 * An online test CodeWalnut sends to candidates. Questions can change only while it's a draft;
 * once ready it is locked (duplicate it to change it), so every candidate gets the same test.
 */
@Entity
@Table(name = "assessment")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Assessment extends CompanyOwned {

    public enum Category { APTITUDE, JAVA, PYTHON, JAVASCRIPT, REACT, ANGULAR, SQL, CS_FUNDAMENTALS, SYSTEM_DESIGN, NODEJS, QA_AUTOMATION, DEVOPS,
        DATA_ANALYTICS, DSA, CODING, WEB_API, INTERVIEW, OTHER }

    public enum Status { DRAFT, READY, ARCHIVED }

    @Id
    @UuidGenerator
    private UUID id;

    @Column(nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Category category;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(name = "pass_percent", nullable = false)
    private int passPercent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    /** The opening an AI interview was created for (ADR-0030); null for library tests. */
    @Column(name = "job_id")
    private UUID jobId;

    /**
     * RECORDED: fixed questions the candidate answers on camera; CALL: the 15-minute AI Coffee Chat (AINT-29);
     * TECH_CALL: the 25-minute AI Tech Interview, a deeper technical voice call for those who passed the chat (AINT-33).
     */
    public enum Format { RECORDED, CALL, TECH_CALL }

    /** A live voice call with the AI (the Coffee Chat or the Tech Interview), rather than recorded questions. */
    public boolean liveCall() {
        return format == Format.CALL || format == Format.TECH_CALL;
    }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private Format format = Format.RECORDED;

    @Column(name = "created_by", nullable = false, length = 254)
    private String createdBy;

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
}
