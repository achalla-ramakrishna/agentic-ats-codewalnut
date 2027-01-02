package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** PIPE-43: an opening's Autopilot rules. */
@Entity
@Table(name = "autopilot_setting")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class AutopilotSetting extends CompanyOwned {

    @Id
    @Column(name = "job_id")
    private UUID jobId;

    @Column(nullable = false)
    private boolean enabled;

    /** INT-61: Scout runs the hiring process up to the 15 min call; the rules below then don't count. The owner makes the calls. */
    @Column(name = "fixed_process", nullable = false)
    private boolean fixedProcess;

    /** Who the Autopilot acts as (permissions, notes); the hiring-team member who turned it on. */
    @Column(name = "owner_email", nullable = false, length = 254)
    private String ownerEmail;

    @Column(name = "resume_min", nullable = false)
    private int resumeMin;

    @Column(name = "chat_min", nullable = false)
    private int chatMin;

    @Column(name = "interview_min", nullable = false)
    private int interviewMin;

    @Column(name = "reject_below", nullable = false)
    private int rejectBelow;

    @Column(name = "coffee_chat", nullable = false)
    private boolean coffeeChat;

    @Column(name = "ai_interview", nullable = false)
    private boolean aiInterview;

    @Column(name = "need_reviewer", nullable = false)
    private boolean needReviewer;

    /** PIPE-45: who reviews the AI interviews (comma-separated emails); each is assigned to the least busy. */
    @Column(columnDefinition = "TEXT")
    private String reviewers;

    @Column(name = "coding_template", length = 30)
    private String codingTemplate;

    @Column(name = "coding_revision", length = 100)
    private String codingRevision;

    @Column(name = "coding_reviewer", length = 254)
    private String codingReviewer;

    @Column(columnDefinition = "TEXT")
    private String interviewers;

    /** PIPE-47: JSON list of {skill, email}: who interviews for which skill. */
    @Column(name = "skill_map", columnDefinition = "TEXT")
    private String skillMap;

    /** PIPE-47: who interviews when no skill in the table matches. */
    @Column(name = "fallback_interviewer", length = 254)
    private String fallbackInterviewer;

    @Column(name = "scheduler_email", length = 254)
    private String schedulerEmail;

    @Column(name = "interview_minutes", nullable = false)
    private int interviewMinutes;

    /** PIPE-44: how many interviewers per interview, picked from the pool by skill (least busy first). */
    @Column(name = "interviewers_per_interview", nullable = false)
    private int interviewersPerInterview;

    @Column(name = "pick_by_skill", nullable = false)
    private boolean pickBySkill;

    /** PIPE-48: remind candidates who haven't started this many days after it was sent (0 = only the day before it's due). */
    @Column(name = "remind_after_days", nullable = false)
    private int remindAfterDays;

    @Column(name = "reject_enabled", nullable = false)
    private boolean rejectEnabled;

    @Column(name = "reject_ask", nullable = false)
    private boolean rejectAsk;

    @Column(name = "notify_emails", columnDefinition = "TEXT")
    private String notifyEmails;

    /** PIPE-46: who gets each candidate's evaluation sheet after the personal interview. */
    @Column(name = "evaluation_to", columnDefinition = "TEXT")
    private String evaluationTo;

    /** PIPE-46: who also gets it when the interviewers recommend hiring (e.g. HR and the final round). */
    @Column(name = "hire_to", columnDefinition = "TEXT")
    private String hireTo;

    @Column(name = "last_digest_at")
    private Instant lastDigestAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
