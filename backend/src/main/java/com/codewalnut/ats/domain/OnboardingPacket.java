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

/**
 * One new hire's onboarding workflow (ONB-05): created by a coordinator from a template, usually for a candidate
 * at Offer sent, with the template's tasks copied in and assigned to people.
 */
@Entity
@Table(name = "onboarding_packet")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OnboardingPacket extends CompanyOwned {

    /** ONB-37: where the new hire signs in and is written to: the company email once set, else the personal one. */
    public String portalEmail() {
        return workEmail != null && !workEmail.isBlank() ? workEmail.strip() : newHireEmail == null ? null
                : newHireEmail.strip();
    }

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "template_id")
    private UUID templateId;

    @Column(name = "template_name", length = 200)
    private String templateName;

    /** The ATS application the hire came from, if any. */
    @Column(name = "application_id")
    private UUID applicationId;

    @Column(name = "new_hire_name", nullable = false, length = 200)
    private String newHireName;

    @Column(name = "new_hire_email", length = 254)
    private String newHireEmail;

    /**
     * ONB-37: the company email created during onboarding. Once set, the new hire signs in to the portal with it, and
     * no longer with newHireEmail (their personal email, kept for the record).
     */
    @Column(name = "work_email", length = 254)
    private String workEmail;

    @Column(name = "work_email_set_at")
    private Instant workEmailSetAt;

    @Column(name = "work_email_set_by_id")
    private UUID workEmailSetById;

    /** ONB-25: digits, spaces and + only; never logged. */
    @Column(name = "new_hire_phone", length = 20)
    private String newHirePhone;

    @Column(name = "job_title", length = 200)
    private String jobTitle;

    @Column(name = "client_name", length = 200)
    private String clientName;

    @Column(name = "joining_date")
    private LocalDate joiningDate;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OnboardingPacketStatus status = OnboardingPacketStatus.ACTIVE;

    /** The originator: the coordinator who created the packet. */
    @Column(name = "created_by_id", nullable = false)
    private UUID createdById;

    /** The CodeWalnut mentor who guides the new hire (ONB-29); a staff member who can work onboarding tasks. */
    @Column(name = "mentor_id")
    private UUID mentorId;

    /** What the packet is called (ONB-23); null = the new hire's name. */
    @Column(length = 250)
    private String name;

    /** The super admin's Day-1 sign-off (ONB-22). */
    @Column(name = "signed_off_at")
    private Instant signedOffAt;

    @Column(name = "signed_off_by_id")
    private UUID signedOffById;

    /** ONB-17: whether the portal invite was emailed (PENDING, SENT, NOT_SENT; null for older packets). */
    @Enumerated(EnumType.STRING)
    @Column(name = "invite_status", length = 20)
    private InviteStatus inviteStatus;

    @Column(name = "invite_sent_at")
    private Instant inviteSentAt;

    @Column(name = "invite_sent_to", length = 254)
    private String inviteSentTo;

    /** Email of the staff member whose Gmail sent it. */
    @Column(name = "invite_sent_by", length = 254)
    private String inviteSentBy;

    /** Why it wasn't sent, in plain words. */
    @Column(name = "invite_problem", length = 300)
    private String inviteProblem;

    public enum InviteStatus { PENDING, SENT, NOT_SENT }

    /** When the new hire first and last opened their portal (ONB-11). */
    @Column(name = "new_hire_first_seen_at")
    private Instant newHireFirstSeenAt;

    @Column(name = "new_hire_last_seen_at")
    private Instant newHireLastSeenAt;

    /** ONB-48: when it moved to Onboarding Grove, and that app's address. The copy here is locked (cancelled). */
    @Column(name = "moved_at")
    private Instant movedAt;

    @Column(name = "moved_to", length = 300)
    private String movedTo;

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
