package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.TakeHome;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TakeHomeRepository extends JpaRepository<TakeHome, UUID> {

    Optional<TakeHome> findByToken(String token);

    List<TakeHome> findAllByOrderBySentAtDesc();

    List<TakeHome> findByApplicationIdIn(Collection<UUID> applicationIds);

    /** PIPE-65: handed in since then. */
    List<TakeHome> findBySubmittedAtGreaterThanEqual(java.time.Instant since);

    /** PIPE-65: how many people were sent an assignment since then, from the app or by email; two assignments for one person count once. */
    @Query("select count(distinct h.applicationId) from TakeHome h where h.sentAt >= :since and h.status <> 'CANCELLED'")
    long peopleSentSince(@Param("since") java.time.Instant since);

    /** PIPE-69: who was sent an assignment since then, the last one first. */
    @Query("select h.applicationId from TakeHome h where h.sentAt >= :since and h.status <> 'CANCELLED' group by h.applicationId order by max(h.sentAt) desc")
    List<UUID> sentSince(@Param("since") java.time.Instant since);

    /** When each of these candidates was last emailed an assignment outside the app (ASMT-56), for any opening: [applicationId, Instant]. */
    @Query("select a.id, max(h.sentAt) from Application a, Application b, TakeHome h where a.id in :applicationIds and b.candidate = a.candidate"
            + " and h.applicationId = b.id and h.outside = true group by a.id")
    List<Object[]> lastEmailed(@Param("applicationIds") Collection<UUID> applicationIds);
}
