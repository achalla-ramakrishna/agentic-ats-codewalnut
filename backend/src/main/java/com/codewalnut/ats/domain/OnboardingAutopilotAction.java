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

/** ONB-41: one thing the Onboarding Autopilot did; ref_key makes each reminder happen once. */
@Entity
@Table(name = "onboarding_autopilot_action")
@Getter
@Setter
@NoArgsConstructor
public class OnboardingAutopilotAction extends CompanyOwned {

    public static final String DONE = "DONE";
    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "packet_id")
    private UUID packetId;

    /** REMIND_OWNER, ESCALATE, NUDGE_NEW_HIRE, REMIND_APPROVER, INDUCTION, DAY1_CHECK, READ_EMAIL. */
    @Column(nullable = false, length = 30)
    private String kind;

    @Column(name = "ref_key", nullable = false, length = 150)
    private String refKey;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(columnDefinition = "TEXT")
    private String detail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
