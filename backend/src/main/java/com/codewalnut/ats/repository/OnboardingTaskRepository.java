package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.OnboardingTask;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OnboardingTaskRepository extends JpaRepository<OnboardingTask, UUID> {

    List<OnboardingTask> findByPacketIdOrderByPositionAsc(UUID packetId);

    List<OnboardingTask> findByPacketIdIn(Collection<UUID> packetIds);

    List<OnboardingTask> findByAssigneeIdOrderByDueDateAscPositionAsc(UUID assigneeId);

    List<OnboardingTask> findByStatusOrderBySubmittedAtAsc(com.codewalnut.ats.domain.OnboardingTaskStatus status);

    List<OnboardingTask> findByApprovedByAiTrueAndUndoUntilAfterOrderByApprovedAtDesc(java.time.Instant now);
}
