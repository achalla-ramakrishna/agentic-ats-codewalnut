package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.StepMark;
import com.codewalnut.ats.domain.StepStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StepMarkRepository extends JpaRepository<StepMark, UUID> {

    List<StepMark> findByApplicationIdIn(Collection<UUID> applicationIds);

    List<StepMark> findByStepIn(Collection<HiringStep> steps);

    Optional<StepMark> findByApplicationIdAndStep(UUID applicationId, HiringStep step);

    void deleteByApplicationIdAndStatus(UUID applicationId, StepStatus status);
}
