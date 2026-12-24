package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.InterviewRequest;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InterviewRequestRepository extends JpaRepository<InterviewRequest, UUID> {

    List<InterviewRequest> findAllByOrderByCreatedAtDesc();

    List<InterviewRequest> findByApplicationIdOrderByCreatedAtDesc(UUID applicationId);

    Optional<InterviewRequest> findByToken(String token);

    List<InterviewRequest> findByInterviewIdIn(java.util.Collection<UUID> interviewIds);

    List<InterviewRequest> findByApplicationIdIn(java.util.Collection<UUID> applicationIds);
}
