package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.OnboardingAutopilotAction;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OnboardingAutopilotActionRepository extends JpaRepository<OnboardingAutopilotAction, UUID> {

    boolean existsByRefKey(String refKey);

    List<OnboardingAutopilotAction> findTop100ByOrderByCreatedAtDesc();

    List<OnboardingAutopilotAction> findByCreatedAtAfterOrderByCreatedAtAsc(Instant after);
}
