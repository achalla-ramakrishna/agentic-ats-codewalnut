package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.HiringCheck;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HiringCheckRepository extends JpaRepository<HiringCheck, UUID> {

    Optional<HiringCheck> findFirstByFinishedAtNotNullOrderByFinishedAtDesc();

    /** The last one that read everything it may. */
    Optional<HiringCheck> findFirstByFinishedAtNotNullAndProblemIsNullOrderByFinishedAtDesc();

    List<HiringCheck> findByStartedAtAfterOrderByStartedAtDesc(Instant after);

    List<HiringCheck> findByStartedAtBefore(Instant before);
}
