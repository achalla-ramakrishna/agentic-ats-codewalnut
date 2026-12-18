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

    /** The step (tab) the task sits in, e.g. "Agentic engineering" (ONB-26); null = from its kind. */
    @Column(length = 60)
    private String step;

    /** Sub-tasks as JSON (see {@code OnboardingSteps}); null = none (ONB-27). */
    @Column(name = "subtasks_json", columnDefinition = "TEXT")
    private String subtasksJson;
    /** ONB-37: the task that creates the new hire's company email asks its owner for the address. */
    @Builder.Default
    @Column(name = "work_email", nullable = false)
    private boolean workEmail = false;

    /** The Induction Program (ONB-29): its checklist lines are session titles; in a packet it has sessions. */
    @Builder.Default
    @Column(nullable = false)
    private boolean induction = false;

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

    @Column(name = "type_id")
    private UUID typeId;

    /** What "done" means, one check per line, for the AI to check against the evidence (ONB-20). */
    @Column(name = "done_means", columnDefinition = "TEXT")
    private String doneMeans;

    /** Overrides the type's approval level; null = the type's. */
    @Enumerated(EnumType.STRING)
    @Column(name = "approval_level", length = 20)
    private OnboardingApprovalLevel approvalLevel;

    /** Overrides the type's approver; null = the type's. */
    @Column(name = "approver_id")
    private UUID approverId;

    /** Attached files as JSON (see {@code OnboardingFiles}); null = none. */
    @Column(name = "files_json", columnDefinition = "TEXT")
    private String filesJson;

    /** ONB-40: links and videos for doing the task, JSON [{label, url, addedBy, addedAt}]. */
    @jakarta.persistence.Column(name = "links_json", columnDefinition = "TEXT")
    private String linksJson;

    /** ONB-42: when the current owner was given the task (null: when it was created). */
    @jakarta.persistence.Column(name = "assigned_at")
    private Instant assignedAt;

    /** When it was marked done and went for approval. */
    @Column(name = "submitted_at")
    private Instant submittedAt;

    /** The AI's checks and verdict, as JSON (see {@code OnboardingChecks}). */
    @Column(name = "check_json", columnDefinition = "TEXT")
    private String checkJson;

    @Column(name = "approved_by_id")
    private UUID approvedById;

    @Builder.Default
    @Column(name = "approved_by_ai", nullable = false)
    private boolean approvedByAi = false;

    @Column(name = "approved_at")
    private Instant approvedAt;

    /** Until when an approval by the AI can be undone. */
    @Column(name = "undo_until")
    private Instant undoUntil;

    @Column(name = "sent_back_reason", length = 1000)
    private String sentBackReason;

    @Column(name = "sent_back_at")
    private Instant sentBackAt;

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
