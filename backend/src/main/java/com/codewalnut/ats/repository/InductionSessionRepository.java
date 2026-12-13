package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.InductionSession;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InductionSessionRepository extends JpaRepository<InductionSession, UUID> {

    List<InductionSession> findByPacketIdOrderByPositionAsc(UUID packetId);

    List<InductionSession> findByTaskIdOrderByPositionAsc(UUID taskId);

    List<InductionSession> findByPacketIdIn(Collection<UUID> packetIds);

    List<InductionSession> findByTrainerId(UUID trainerId);

    /** Earlier sessions with the same title, newest first: to reuse their quiz, exercise and materials. */
    List<InductionSession> findTop20ByTitleIgnoreCaseAndPacketIdNotOrderByCreatedAtDesc(String title, UUID packetId);

    /** Earlier sessions with the same title that have a recording, newest first. */
    List<InductionSession> findTop20ByTitleIgnoreCaseAndRecordingUrlIsNotNullOrderByHeldAtDesc(String title);

    /** ONB-34: scheduled sessions starting in a window, for the reminder job (runs as every company). */
    List<InductionSession> findByStatusAndStartsAtBetween(String status, java.time.Instant from, java.time.Instant to);
}
