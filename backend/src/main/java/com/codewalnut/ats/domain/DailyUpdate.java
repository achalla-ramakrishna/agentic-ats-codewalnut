package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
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

/** PIPE-68: one day's update for one of its readers, saved while it is being written and kept as it was sent. */
@Entity
@Table(name = "daily_update")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DailyUpdate extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "recipient_id", nullable = false)
    private UUID recipientId;

    @Column(name = "update_day", nullable = false)
    private LocalDate day;

    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String content;

    /** Goes up with every save, so what is sent is what was looked at. */
    @Column(nullable = false)
    private int revision;

    @Column(name = "saved_by", nullable = false, length = 254)
    private String savedBy;

    @Column(name = "saved_at", nullable = false)
    private Instant savedAt;

    @Column(name = "sent_by", length = 254)
    private String sentBy;

    @Column(name = "sent_at")
    private Instant sentAt;
}
