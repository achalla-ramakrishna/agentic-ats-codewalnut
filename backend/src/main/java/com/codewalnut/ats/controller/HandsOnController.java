package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.HandsOnDtos.AskRequest;
import com.codewalnut.ats.dto.HandsOnDtos.Person;
import com.codewalnut.ats.dto.HandsOnDtos.PublicView;
import com.codewalnut.ats.dto.HandsOnDtos.Result;
import com.codewalnut.ats.dto.HandsOnDtos.ReviewRequest;
import com.codewalnut.ats.dto.HandsOnDtos.SaveRequest;
import com.codewalnut.ats.dto.HandsOnDtos.ScoreRequest;
import com.codewalnut.ats.dto.HandsOnDtos.SessionRequest;
import com.codewalnut.ats.dto.HandsOnDtos.SubmitRequest;
import com.codewalnut.ats.dto.HandsOnDtos.View;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.HandsOnService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** ASMT-50: the opening's hands-on coding assignment, its approval, live sessions and scores; the candidate's link. */
@RestController
@RequiredArgsConstructor
public class HandsOnController {

    private final HandsOnService handsOn;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/jobs/{jobId}/hands-on")
    public ResponseEntity<View> forJob(@PathVariable UUID jobId) {
        View v = handsOn.forJob(currentUserService.require(), jobId, base());
        return v == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(v);
    }

    @PostMapping("/api/v1/jobs/{jobId}/hands-on/draft")
    public View draft(@PathVariable UUID jobId) {
        return handsOn.draft(currentUserService.require(), jobId, base());
    }

    @GetMapping("/api/v1/hands-on/interviewers")
    public List<Person> interviewers() {
        return handsOn.interviewers(currentUserService.require());
    }

    @GetMapping("/api/v1/hands-on/{id}")
    public View get(@PathVariable UUID id) {
        return handsOn.get(currentUserService.require(), id, base());
    }

    @PutMapping("/api/v1/hands-on/{id}")
    public View save(@PathVariable UUID id, @Valid @RequestBody SaveRequest request) {
        return handsOn.save(currentUserService.require(), id, request, base());
    }

    @PostMapping("/api/v1/hands-on/{id}/ask")
    public Result ask(@PathVariable UUID id, @Valid @RequestBody AskRequest request) {
        return handsOn.ask(currentUserService.require(), id, request, base());
    }

    @PostMapping("/api/v1/hands-on/{id}/review")
    public Result review(@PathVariable UUID id, @Valid @RequestBody ReviewRequest request) {
        return handsOn.review(currentUserService.require(), id, request.decision(), request.comment(), base());
    }

    @PostMapping("/api/v1/hands-on/{id}/sessions")
    public Result session(@PathVariable UUID id, @Valid @RequestBody SessionRequest request) {
        return handsOn.session(currentUserService.require(), id, request.applicationId(), base());
    }

    @PutMapping("/api/v1/hands-on/sessions/{token}/score")
    public Result score(@PathVariable String token, @Valid @RequestBody ScoreRequest request) {
        return handsOn.score(currentUserService.require(), token, request, base());
    }

    // Public: the candidate's private link is the only key.

    @GetMapping("/api/v1/public/hands-on/{token}")
    public PublicView open(@PathVariable String token) {
        return handsOn.open(token);
    }

    @PostMapping("/api/v1/public/hands-on/{token}/submit")
    public PublicView submit(@PathVariable String token, @Valid @RequestBody SubmitRequest request) {
        return handsOn.submit(token, request.repoUrl(), request.notes());
    }

    private static String base() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString();
    }
}
