package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.HandsOnSession;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HandsOnSessionRepository extends JpaRepository<HandsOnSession, String> {

    List<HandsOnSession> findByAssignmentIdOrderByCreatedAtDesc(UUID assignmentId);

    Optional<HandsOnSession> findByAssignmentIdAndApplicationId(UUID assignmentId, UUID applicationId);
}
