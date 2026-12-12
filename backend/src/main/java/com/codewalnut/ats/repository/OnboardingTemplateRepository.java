package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.OnboardingTemplate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OnboardingTemplateRepository extends JpaRepository<OnboardingTemplate, UUID> {

    List<OnboardingTemplate> findAllByOrderByActiveDescNameAsc();
}
