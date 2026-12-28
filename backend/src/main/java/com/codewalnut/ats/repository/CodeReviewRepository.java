package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.CodeReview;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CodeReviewRepository extends JpaRepository<CodeReview, UUID> {

    /** Newest first. */
    List<CodeReview> findByTakeHomeIdOrderByVersionDesc(UUID takeHomeId);

    /** Newest first. */
    List<CodeReview> findByTakeHomeIdInOrderByVersionDesc(Collection<UUID> takeHomeIds);

    List<CodeReview> findByStatusOrderByRequestedAtAsc(String status);
}
