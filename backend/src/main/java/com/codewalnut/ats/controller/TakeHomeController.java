package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.TakeHomeDtos.JobText;
import com.codewalnut.ats.dto.TakeHomeDtos.PublicView;
import com.codewalnut.ats.dto.TakeHomeDtos.RecordRequest;
import com.codewalnut.ats.dto.TakeHomeDtos.RecordResult;
import com.codewalnut.ats.dto.TakeHomeDtos.ReviewRequest;
import com.codewalnut.ats.dto.TakeHomeDtos.SendRequest;
import com.codewalnut.ats.dto.TakeHomeDtos.SendResult;
import com.codewalnut.ats.dto.TakeHomeDtos.SubmitRequest;
import com.codewalnut.ats.dto.TakeHomeDtos.TemplateView;
import com.codewalnut.ats.dto.TakeHomeDtos.View;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.TakeHomeService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** ASMT-52: take-home coding assignments. */
@RestController
@RequiredArgsConstructor
public class TakeHomeController {

    private final TakeHomeService takeHomes;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/take-homes/templates")
    public List<TemplateView> templates() {
        return takeHomes.templates(currentUserService.require());
    }

    @GetMapping("/api/v1/take-homes/reviewers")
    public List<com.codewalnut.ats.dto.HandsOnDtos.Person> reviewers() {
        return takeHomes.reviewers(currentUserService.require());
    }

    @PostMapping("/api/v1/take-homes")
    public SendResult send(@Valid @RequestBody SendRequest request) {
        return takeHomes.send(currentUserService.require(), request, base());
    }

    @PostMapping("/api/v1/take-homes/recorded")
    public RecordResult record(@Valid @RequestBody RecordRequest request) {
        return takeHomes.record(currentUserService.require(), request);
    }

    @GetMapping("/api/v1/take-homes")
    public List<View> list(@RequestParam(required = false) UUID jobId) {
        return takeHomes.list(currentUserService.require(), jobId, base());
    }

    @PostMapping("/api/v1/take-homes/{id}/review")
    public View review(@PathVariable UUID id, @Valid @RequestBody ReviewRequest request) {
        return takeHomes.review(currentUserService.require(), id, request, base());
    }

    @GetMapping("/api/v1/take-homes/{id}/job")
    public JobText job(@PathVariable UUID id) {
        return takeHomes.job(currentUserService.require(), id);
    }

    @PostMapping("/api/v1/take-homes/{id}/cancel")
    public View cancel(@PathVariable UUID id) {
        return takeHomes.cancel(currentUserService.require(), id, base());
    }

    // Public: the candidate's private link is the only key.

    @GetMapping("/api/v1/public/assignment/{token}")
    public PublicView open(@PathVariable String token) {
        return takeHomes.open(token);
    }

    @PostMapping("/api/v1/public/assignment/{token}")
    public PublicView submit(@PathVariable String token, @Valid @RequestBody SubmitRequest request) {
        return takeHomes.submit(token, request.prUrl(), request.notes());
    }

    private static String base() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString();
    }
}
