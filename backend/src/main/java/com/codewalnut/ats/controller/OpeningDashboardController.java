package com.codewalnut.ats.controller;

import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.dto.OpeningDashboardDtos.CandidateList;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Dashboard;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Flow;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Journey;
import com.codewalnut.ats.dto.OpeningDashboardDtos.StepStatusRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.OpeningDashboardService;
import com.codewalnut.ats.service.StepMarks;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** PIPE-49: an opening's hiring dashboard and a candidate's journey. */
@RestController
@RequiredArgsConstructor
public class OpeningDashboardController {

    private final OpeningDashboardService dashboards;
    private final StepMarks marks;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/jobs/{id}/dashboard")
    public Dashboard dashboard(@PathVariable UUID id) {
        return dashboards.dashboard(currentUserService.require(), id);
    }

    /** page: from 0. */
    @GetMapping("/api/v1/candidates")
    public CandidateList candidates(@RequestParam(required = false) String q, @RequestParam(required = false) Stage stage,
            @RequestParam(defaultValue = "0") int page) {
        return dashboards.candidates(currentUserService.require(), q, stage, page);
    }

    /** INT-54: who is ready for each step. need: a step of the flow (default: the furthest one someone is ready for); q finds anyone. */
    @GetMapping("/api/v1/hiring-flow")
    public Flow flow(@RequestParam(required = false) String need, @RequestParam(required = false) UUID jobId,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page) {
        return dashboards.flow(currentUserService.require(), need, jobId, q, page);
    }

    @GetMapping("/api/v1/applications/{id}/journey")
    public Journey journey(@PathVariable UUID id) {
        return dashboards.journey(currentUserService.require(), id);
    }

    /** PIPE-58: the hiring team says how a step went. */
    @PutMapping("/api/v1/applications/{id}/steps/{step}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setStatus(@PathVariable UUID id, @PathVariable HiringStep step, @Valid @RequestBody StepStatusRequest body) {
        marks.set(currentUserService.require(), id, step, body.status(), body.note());
    }

    @DeleteMapping("/api/v1/applications/{id}/steps/{step}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearStatus(@PathVariable UUID id, @PathVariable HiringStep step) {
        marks.clear(currentUserService.require(), id, step);
    }
}
