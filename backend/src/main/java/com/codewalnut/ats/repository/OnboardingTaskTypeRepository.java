package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.OnboardingTaskType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OnboardingTaskTypeRepository extends JpaRepository<OnboardingTaskType, UUID> {

    List<OnboardingTaskType> findAllByOrderByPositionAscNameAsc();

    boolean existsByNameIgnoreCase(String name);
}
