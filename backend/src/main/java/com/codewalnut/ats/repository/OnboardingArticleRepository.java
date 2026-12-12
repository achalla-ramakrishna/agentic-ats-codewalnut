package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.OnboardingArticle;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OnboardingArticleRepository extends JpaRepository<OnboardingArticle, UUID> {

    List<OnboardingArticle> findAllByOrderByPositionAscTitleAsc();
}
