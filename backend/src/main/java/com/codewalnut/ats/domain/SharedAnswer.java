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

/** PIPE-64: a copy of an answer of Ask AI, for the colleagues somebody shared it with. */
@Entity
@Table(name = "shared_answer")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SharedAnswer extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(nullable = false, length = 2000)
    private String question;

    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String answer;

    @Column(name = "shared_by", nullable = false, length = 254)
    private String sharedBy;

    /** Their emails, as a JSON list. */
    @Column(name = "shared_with", nullable = false, length = 6000)
    private String sharedWith;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
