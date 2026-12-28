package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/** Append-only history of an application: created, stage changed, note added. */
@Entity
@Immutable
@Table(name = "application_event")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ApplicationEvent extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ApplicationEventType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_stage", length = 30)
    private Stage fromStage;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_stage", length = 30)
    private Stage toStage;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "actor_email", length = 254)
    private String actorEmail;

    /** PIPE-61: the hiring step it is about; null: whichever was under way at the time. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private HiringStep step;

    /** When it happened: now, unless it was found later, as an email is. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
