package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.CandidateInsight;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CandidateInsightRepository extends JpaRepository<CandidateInsight, UUID> {

    Optional<CandidateInsight> findByApplicationId(UUID applicationId);

    List<CandidateInsight> findByApplicationIdIn(Collection<UUID> applicationIds);

    /** [application, fit percent]: only the number, for lists of many candidates. */
    @Query("select i.applicationId, i.fitPercent from CandidateInsight i where i.applicationId in :ids and i.fitPercent is not null")
    List<Object[]> fits(@org.springframework.data.repository.query.Param("ids") Collection<UUID> ids);

    @Query("select i.applicationId from CandidateInsight i where i.status = com.codewalnut.ats.domain.CandidateInsight.Status.PENDING")
    List<UUID> findPendingApplicationIds();

    /** Readings that failed for a passing AI reason (their error says the résumé will be tried again). */
    @Query("select i.applicationId from CandidateInsight i where i.status = com.codewalnut.ats.domain.CandidateInsight.Status.FAILED"
            + " and i.error like '%try again automatically%' and i.updatedAt > :since")
    List<UUID> findRetryableApplicationIds(@org.springframework.data.repository.query.Param("since") java.time.Instant since);
}
