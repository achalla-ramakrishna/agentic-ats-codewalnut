package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.InterviewRequestDtos.CreateRequest;
import com.codewalnut.ats.dto.InterviewRequestDtos.CreateResult;
import com.codewalnut.ats.dto.InterviewRequestDtos.PublicView;
import com.codewalnut.ats.dto.InterviewRequestDtos.ScheduleRequest;
import com.codewalnut.ats.dto.InterviewRequestDtos.View;
import com.codewalnut.ats.dto.InterviewRequestDtos.WindowsRequest;
import com.codewalnut.ats.dto.JoiningDtos.JoiningRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.InterviewRequestService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** PIPE-40: personal interview requests, and the candidate's page to give time windows. */
@RestController
@RequiredArgsConstructor
public class InterviewRequestController {

    private final InterviewRequestService requests;
    private final CurrentUserService currentUserService;

    @PostMapping("/api/v1/interview-requests")
    public CreateResult create(@Valid @RequestBody CreateRequest request) {
        return requests.create(currentUserService.require(), request, base());
    }

    @GetMapping("/api/v1/interview-requests")
    public List<View> list(@RequestParam(required = false) UUID jobId) {
        return requests.list(currentUserService.require(), jobId, base());
    }

    @PostMapping("/api/v1/interview-requests/{id}/schedule")
    public View schedule(@PathVariable UUID id, @Valid @RequestBody ScheduleRequest request) {
        return requests.schedule(currentUserService.require(), id, request.startsAt(), base());
    }

    @PostMapping("/api/v1/interview-requests/{id}/cancel")
    public View cancel(@PathVariable UUID id) {
        return requests.cancel(currentUserService.require(), id, base());
    }

    @PostMapping("/api/v1/interview-requests/{id}/remind")
    public Map<String, String> remind(@PathVariable UUID id) {
        return Map.of("message", requests.remind(currentUserService.require(), id, base()));
    }

    // Public: the candidate's private link is the only key.

    @GetMapping("/api/v1/public/interview-window/{token}")
    public PublicView page(@PathVariable String token) {
        return requests.page(token);
    }

    @PostMapping("/api/v1/public/interview-window/{token}")
    public PublicView give(@PathVariable String token, @Valid @RequestBody WindowsRequest request) {
        return requests.giveWindows(token, request.windows(), request.note());
    }

    /** CAND-14: when they can join and what they expect. */
    @PostMapping("/api/v1/public/interview-window/{token}/joining")
    public PublicView joining(@PathVariable String token, @Valid @RequestBody JoiningRequest request) {
        return requests.answerJoining(token, request);
    }

    private static String base() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString();
    }
}
