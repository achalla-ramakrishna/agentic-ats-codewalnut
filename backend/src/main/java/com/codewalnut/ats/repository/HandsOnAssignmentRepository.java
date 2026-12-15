package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.HandsOnAssignment;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HandsOnAssignmentRepository extends JpaRepository<HandsOnAssignment, UUID> {

    Optional<HandsOnAssignment> findByJobId(UUID jobId);
}
