package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/** CAND-13 "Will they join?": what the hiring team wrote down for one person. Empty parts are filled from what they said elsewhere. */
@Entity
@Table(name = "joining_facts")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JoiningFacts extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "candidate_id", nullable = false)
    private UUID candidateId;

    @Column(name = "available_from", length = 200)
    private String availableFrom;

    @Column(name = "notice_period", length = 200)
    private String noticePeriod;

    @Column(name = "current_pay", length = 200)
    private String currentPay;

    @Column(name = "expected_pay", length = 200)
    private String expectedPay;

    @Column(name = "other_offers", length = 500)
    private String otherOffers;

    @Column(name = "good_to_know", length = 1000)
    private String goodToKnow;

    @Column(name = "saved_by", nullable = false, length = 254)
    private String savedBy;

    @Column(name = "saved_at", nullable = false)
    private Instant savedAt;
}
