package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.InterviewerSkill;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InterviewerSkillRepository extends JpaRepository<InterviewerSkill, UUID> {

    Optional<InterviewerSkill> findByEmailIgnoreCase(String email);
}
