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

/** One task in a template (ONB-02), with who usually does it and when it falls due relative to joining. */
@Entity
@Table(name = "onboarding_template_task")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OnboardingTemplateTask extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "template_id", nullable = false)
    private OnboardingTemplate template;

    @Column(nullable = false)
    private int position;

    /** The step (tab) the task sits in, e.g. "Agentic engineering" (ONB-26); null = from its kind. */
    @Column(length = 60)
    private String step;

    /** Sub-tasks as JSON (see {@code OnboardingSteps}); null = none (ONB-27). */
    @Column(name = "subtasks_json", columnDefinition = "TEXT")
    private String subtasksJson;

    /** ONB-36: for the induction task, each session's description and materials (TemplateSessions). */
    @Column(name = "sessions_json", columnDefinition = "MEDIUMTEXT")
    private String sessionsJson;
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

    @Column(name = "default_assignee_id")
    private UUID defaultAssigneeId;

    /** Days from the joining date (negative = before); null = no due date. */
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

    @Column(name = "due_offset_days")
    private Integer dueOffsetDays;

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
