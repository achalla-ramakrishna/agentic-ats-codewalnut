package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.PacketMove;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PacketMoveRepository extends JpaRepository<PacketMove, UUID> {

    /** Across companies only when run as {@code CompanyContext.ROOT}. */
    Optional<PacketMove> findByCodeHash(String codeHash);

    List<PacketMove> findByPacketIdAndUsedAtIsNull(UUID packetId);
}
