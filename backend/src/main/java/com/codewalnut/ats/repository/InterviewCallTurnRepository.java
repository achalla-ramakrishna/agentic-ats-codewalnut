package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.InterviewCallTurn;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InterviewCallTurnRepository extends JpaRepository<InterviewCallTurn, UUID> {

    List<InterviewCallTurn> findByInviteIdOrderByPositionAsc(UUID inviteId);
}
