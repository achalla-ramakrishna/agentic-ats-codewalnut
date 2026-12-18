package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** ONB-41: the company's Onboarding Autopilot rules (one row per company). */
@Entity
@Table(name = "onboarding_autopilot")
@Getter
@Setter
@NoArgsConstructor
public class OnboardingAutopilot extends CompanyOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private boolean enabled;

    /** Who turned it on; it acts with their onboarding rights. */
    @Column(name = "owner_email", nullable = false, length = 254)
    private String ownerEmail;

    /** Remind a task's owner this many days before it is due (and again on the day). */
    @Column(name = "remind_before_days", nullable = false)
    private int remindBeforeDays = 2;

    /** Email the escalation list when a task is this many days overdue. */
    @Column(name = "escalate_after_days", nullable = false)
    private int escalateAfterDays = 2;

    @Column(name = "escalate_to", columnDefinition = "TEXT")
    private String escalateTo;

    @Column(name = "nudge_new_hire", nullable = false)
    private boolean nudgeNewHire = true;

    @Column(name = "approval_after_hours", nullable = false)
    private int approvalAfterHours = 24;

    @Column(name = "induction_followup", nullable = false)
    private boolean inductionFollowup = true;

    /** Send the Day-1 readiness check this many days before joining. */
    /** ONB-42: remind an owner who hasn't started this many days after getting the task (0 = off). */
    @Column(name = "follow_up_days", nullable = false)
    private int followUpDays = 1;

    @Column(name = "day1_days", nullable = false)
    private int day1Days = 2;

    @Column(name = "notify_emails", columnDefinition = "TEXT")
    private String notifyEmails;

    @Column(name = "last_digest_at")
    private Instant lastDigestAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
