package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.OnboardingArticle;
import com.codewalnut.ats.dto.OnboardingDtos.ArticleView;
import com.codewalnut.ats.dto.OnboardingDtos.SaveArticleRequest;
import com.codewalnut.ats.repository.OnboardingArticleRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The onboarding handbook (ONB-16): short articles coordinators write, which new hires' questions are answered from.
 * Each company has its own.
 */
@Service
@RequiredArgsConstructor
public class OnboardingHandbookService {

    static final int MAX_ARTICLES = 200;

    private final OnboardingArticleRepository articleRepository;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public List<ArticleView> list(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        return articleRepository.findAllByOrderByPositionAscTitleAsc().stream().map(OnboardingHandbookService::view).toList();
    }

    @Transactional
    public ArticleView create(AppUser actor, SaveArticleRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        List<OnboardingArticle> all = articleRepository.findAllByOrderByPositionAscTitleAsc();
        if (all.size() >= MAX_ARTICLES) {
            throw new IllegalArgumentException("title: the handbook is full (" + MAX_ARTICLES + " articles)");
        }
        int position = request.position() != null ? request.position()
                : all.stream().mapToInt(OnboardingArticle::getPosition).max().orElse(0) + 1;
        OnboardingArticle article = articleRepository.saveAndFlush(OnboardingArticle.builder()
                .position(position)
                .title(request.title().trim())
                .body(request.body().trim())
                .updatedBy(actor.getEmail())
                .build());
        auditService.record(actor, AuditAction.ONBOARDING_ARTICLE_SAVED, "OnboardingArticle", article.getId(),
                Map.of("title", article.getTitle()));
        return view(article);
    }

    @Transactional
    public ArticleView update(AppUser actor, UUID id, SaveArticleRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingArticle article = find(id);
        article.setTitle(request.title().trim());
        article.setBody(request.body().trim());
        if (request.position() != null) {
            article.setPosition(request.position());
        }
        article.setUpdatedBy(actor.getEmail());
        articleRepository.saveAndFlush(article);
        auditService.record(actor, AuditAction.ONBOARDING_ARTICLE_SAVED, "OnboardingArticle", article.getId(),
                Map.of("title", article.getTitle()));
        return view(article);
    }

    @Transactional
    public void delete(AppUser actor, UUID id) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingArticle article = find(id);
        articleRepository.delete(article);
        auditService.record(actor, AuditAction.ONBOARDING_ARTICLE_DELETED, "OnboardingArticle", id,
                Map.of("title", article.getTitle()));
    }

    private OnboardingArticle find(UUID id) {
        return articleRepository.findById(id).orElseThrow(() -> new NotFoundException("Article not found"));
    }

    private static ArticleView view(OnboardingArticle a) {
        return new ArticleView(a.getId(), a.getPosition(), a.getTitle(), a.getBody(), a.getUpdatedBy(), a.getUpdatedAt());
    }
}
