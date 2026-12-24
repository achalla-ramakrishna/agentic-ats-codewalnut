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
import java.time.LocalDate;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/** OFR-10: one offer to one candidate. Pay is in rupees per year; who may see it is decided in OfferService (OFR-14). */
@Entity
@Table(name = "offer")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Offer extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OfferStatus status;

    /** The role as written in the offer. */
    @Column(name = "job_title", nullable = false, length = 200)
    private String jobTitle;

    @Column(name = "fixed_pay", nullable = false)
    private long fixedPay;

    @Column(name = "variable_pay", nullable = false)
    private long variablePay;

    @Column(name = "joining_bonus", nullable = false)
    private long joiningBonus;

    @Column(name = "joining_date", nullable = false)
    private LocalDate joiningDate;

    @Column(name = "reply_by", nullable = false)
    private LocalDate replyBy;

    @Column(name = "note_for_finance", columnDefinition = "TEXT")
    private String noteForFinance;

    @Column(name = "created_by", nullable = false, length = 254)
    private String createdBy;

    @Column(name = "submitted_by", length = 254)
    private String submittedBy;

    /** When it last went to Finance; also which version of it Finance is looking at. */
    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "decided_by", length = 254)
    private String decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    /** Why Finance sent it back. */
    @Column(name = "decision_note", columnDefinition = "TEXT")
    private String decisionNote;

    @Column(name = "sent_by", length = 254)
    private String sentBy;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "answered_at")
    private Instant answeredAt;

    /** What the candidate said, or why it was withdrawn. */
    @Column(name = "answer_note", columnDefinition = "TEXT")
    private String answerNote;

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
