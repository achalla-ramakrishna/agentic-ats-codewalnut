package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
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

/** PIPE-43: one thing the Autopilot did or proposes (the activity log). */
@Entity
@Table(name = "autopilot_action")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class AutopilotAction extends CompanyOwned {

    public static final String DONE = "DONE";
    public static final String PROPOSED = "PROPOSED";
    public static final String FAILED = "FAILED";
    public static final String DISMISSED = "DISMISSED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "job_id", nullable = false)
    private UUID jobId;

    @Column(name = "application_id", nullable = false)
    private UUID applicationId;

    /** SEND_COFFEE_CHAT, SEND_AI_INTERVIEW, SEND_CODING, REQUEST_INTERVIEW, SCHEDULE_INTERVIEW, REMIND, REJECT; those of Scout's plan (INT-61); READ_EMAIL and ASKED (PIPE-71: they want an answer) from the inbox. */
    @Column(nullable = false, length = 30)
    private String kind;

    /** What it was about (e.g. an invite id), so the same thing isn't done twice. */
    @Column(name = "ref_key", length = 100)
    private String refKey;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(columnDefinition = "TEXT")
    private String detail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "done_at")
    private Instant doneAt;
}
