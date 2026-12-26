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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/** ONB-48: a one-time code with which Onboarding Grove collects one packet. Only its hash is stored. */
@Entity
@Table(name = "onboarding_packet_move")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PacketMove extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(name = "packet_id", nullable = false)
    private UUID packetId;

    /** SHA-256, hex. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "code_hash", nullable = false, length = 64)
    private String codeHash;

    @Column(name = "created_by_id", nullable = false)
    private UUID createdById;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    /** When the packet arrived in the other app; the code no longer works. */
    @Column(name = "used_at")
    private Instant usedAt;

    public boolean worksAt(Instant now) {
        return usedAt == null && now.isBefore(expiresAt);
    }
}
