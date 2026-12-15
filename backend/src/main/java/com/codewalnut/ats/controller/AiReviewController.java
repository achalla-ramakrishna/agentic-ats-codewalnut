package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.AiReviewDtos.Queue;
import com.codewalnut.ats.dto.AiReviewDtos.ReviewPage;
import com.codewalnut.ats.dto.AiReviewDtos.VerdictRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.AiReviewService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Reviewers' verdicts on completed AI interviews (AINT-21). */
@RestController
@RequestMapping("/api/v1/ai-reviews")
@RequiredArgsConstructor
public class AiReviewController {

    private final AiReviewService reviews;
    private final CurrentUserService currentUserService;
    private final com.codewalnut.ats.service.ReviewAssignmentService assignments;

    @GetMapping
    public Queue queue() {
        return reviews.queue(currentUserService.require());
    }

    @GetMapping("/{inviteId}")
    public ReviewPage page(@PathVariable UUID inviteId) {
        return reviews.page(currentUserService.require(), inviteId);
    }

    /** Save (or change) my verdict. */
    /** Everyone who reviews AI interviews, with their list sizes (AINT-39). */
    @GetMapping("/reviewers")
    public java.util.List<com.codewalnut.ats.dto.AiReviewDtos.Reviewer> reviewers() {
        return assignments.reviewers(currentUserService.require());
    }

    /** Puts interviews on a reviewer's list (or takes them off), and emails them the list (AINT-39). */
    @org.springframework.web.bind.annotation.PostMapping("/assign")
    public com.codewalnut.ats.dto.AiReviewDtos.AssignResult assign(@Valid @RequestBody com.codewalnut.ats.dto.AiReviewDtos.AssignRequest request) {
        return assignments.assign(currentUserService.require(), request,
                org.springframework.web.servlet.support.ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString());
    }

    /** The candidate's résumé, beside their AI interview (AINT-39). */
    @GetMapping("/{inviteId}/resume")
    public org.springframework.http.ResponseEntity<byte[]> resume(@PathVariable UUID inviteId) {
        var doc = reviews.resume(currentUserService.require(), inviteId);
        return DocumentController.file(doc, true);
    }

    @PutMapping("/{inviteId}")
    public ReviewPage decide(@PathVariable UUID inviteId, @Valid @RequestBody VerdictRequest request) {
        return reviews.decide(currentUserService.require(), inviteId, request);
    }
}
