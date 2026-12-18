package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.OnboardingAutopilot;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OnboardingAutopilotRepository extends JpaRepository<OnboardingAutopilot, UUID> {

    /** The current company's row (at most one). */
    Optional<OnboardingAutopilot> findFirstBy();

    /** Run as ROOT by the timer: every company that has it on. */
    List<OnboardingAutopilot> findByEnabledTrue();
}
