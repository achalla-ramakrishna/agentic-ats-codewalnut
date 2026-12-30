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

/** PIPE-50: an email the Autopilot read from its inbox, and what it did with it. */
@Entity
@Table(name = "autopilot_mail")
@Getter
@Setter
@NoArgsConstructor
public class AutopilotMail extends CompanyOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "message_id", nullable = false, length = 100)
    private String messageId;

    @Column(name = "from_email", length = 254)
    private String fromEmail;

    @Column(length = 500)
    private String subject;

    /** RESUME, CANDIDATE_REPLY, MEETING_RECAP, OTHER; NEW_HIRE_REPLY in rows from before onboarding had its own app. */
    @Column(nullable = false, length = 30)
    private String kind;

    @Column(columnDefinition = "TEXT")
    private String outcome;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
