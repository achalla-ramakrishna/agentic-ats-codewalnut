package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.AutopilotAction;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AutopilotActionRepository extends JpaRepository<AutopilotAction, UUID> {

    List<AutopilotAction> findTop200ByJobIdOrderByCreatedAtDesc(UUID jobId);

    List<AutopilotAction> findByApplicationIdIn(java.util.Collection<UUID> applicationIds);

    List<AutopilotAction> findByJobIdAndStatus(UUID jobId, String status);

    List<AutopilotAction> findByKindAndStatus(String kind, String status);

    List<AutopilotAction> findByKindAndCreatedAtAfterOrderByCreatedAtAsc(String kind, Instant after);

    List<AutopilotAction> findByCreatedAtAfterAndStatus(Instant after, String status);

    long countByKindInAndStatusAndCreatedAtAfter(java.util.Collection<String> kinds, String status, Instant after);

    List<AutopilotAction> findByJobIdAndCreatedAtAfterOrderByCreatedAtAsc(UUID jobId, Instant after);
}
