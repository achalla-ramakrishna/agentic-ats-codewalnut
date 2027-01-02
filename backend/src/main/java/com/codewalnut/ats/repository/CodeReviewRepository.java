package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.CodeReview;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CodeReviewRepository extends JpaRepository<CodeReview, UUID> {

    /** Newest first. */
    List<CodeReview> findByTakeHomeIdOrderByVersionDesc(UUID takeHomeId);

    /** Newest first. */
    List<CodeReview> findByTakeHomeIdInOrderByVersionDesc(Collection<UUID> takeHomeIds);

    List<CodeReview> findByStatusOrderByRequestedAtAsc(String status);

    /** Assignment, points and the most there are, of every finished review, newest first. */
    @Query("select c.takeHomeId, c.score, c.most from CodeReview c where c.takeHomeId in :takeHomeIds and c.sheetJson is not null and c.score is not null "
            + "order by c.version desc")
    List<Object[]> scores(@Param("takeHomeIds") Collection<UUID> takeHomeIds);
}
