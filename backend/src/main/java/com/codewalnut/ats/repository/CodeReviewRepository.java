package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.CodeReview;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CodeReviewRepository extends JpaRepository<CodeReview, UUID> {

    Optional<CodeReview> findByTakeHomeId(UUID takeHomeId);

    List<CodeReview> findByTakeHomeIdIn(Collection<UUID> takeHomeIds);

    List<CodeReview> findByStatusOrderByRequestedAtAsc(String status);
}
