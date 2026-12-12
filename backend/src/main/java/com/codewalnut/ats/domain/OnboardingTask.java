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
import java.time.LocalDate;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/** One task in a packet (ONB-06): copied from the template or added by hand, assigned to one person. */
@Entity
@Table(name = "onboarding_task")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OnboardingTask extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "packet_id", nullable = false)
    private UUID packetId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OnboardingCategory category;

    @Column(name = "assignee_id")
    private UUID assigneeId;

    /** STAFF: assigned to a person; NEW_HIRE: the new hire does it in the portal (ONB-11). */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "done_by", nullable = false, length = 20)
    private OnboardingDoer doneBy = OnboardingDoer.STAFF;

    /** What the task asks the new hire for, as JSON (see {@code OnboardingAsks}); null = nothing. */
    @Column(name = "asks_json", columnDefinition = "TEXT")
    private String asksJson;

    /** The new hire's confirmed answers, as a JSON object {askKey: value}; document asks hold the document id. */
    @Column(name = "answers_json", columnDefinition = "TEXT")
    private String answersJson;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OnboardingTaskStatus status = OnboardingTaskStatus.TODO;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "completed_by_id")
    private UUID completedById;

    @Column(name = "completed_at")
    private Instant completedAt;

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
