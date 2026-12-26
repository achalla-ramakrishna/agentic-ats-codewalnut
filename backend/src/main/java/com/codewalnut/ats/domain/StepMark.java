package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/** PIPE-58: how the hiring team says one step went for one candidate. Earlier answers are in the candidate's history. */
@Entity
@Table(name = "hiring_step_mark")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StepMark extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private HiringStep step;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StepStatus status;

    @Column(name = "marked_by", nullable = false, length = 254)
    private String markedBy;

    @Column(name = "marked_by_name", length = 200)
    private String markedByName;

    @Column(name = "marked_at", nullable = false)
    private Instant markedAt;

    public String who() {
        return markedByName == null || markedByName.isBlank() ? markedBy : markedByName;
    }
}
