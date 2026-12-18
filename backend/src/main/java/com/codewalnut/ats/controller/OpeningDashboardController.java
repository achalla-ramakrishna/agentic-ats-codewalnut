package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.OpeningDashboardDtos.Dashboard;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Journey;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.OpeningDashboardService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** PIPE-49: an opening's hiring dashboard and a candidate's journey. */
@RestController
@RequiredArgsConstructor
public class OpeningDashboardController {

    private final OpeningDashboardService dashboards;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/jobs/{id}/dashboard")
    public Dashboard dashboard(@PathVariable UUID id) {
        return dashboards.dashboard(currentUserService.require(), id);
    }

    @GetMapping("/api/v1/applications/{id}/journey")
    public Journey journey(@PathVariable UUID id) {
        return dashboards.journey(currentUserService.require(), id);
    }
}
