package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.AutopilotDtos.Rules;
import com.codewalnut.ats.dto.AutopilotDtos.RunResult;
import com.codewalnut.ats.dto.AutopilotDtos.View;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.AutopilotEngine;
import com.codewalnut.ats.service.AutopilotService;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** PIPE-43: the hiring Autopilot on an opening. */
@RestController
@RequiredArgsConstructor
public class AutopilotController {

    private final AutopilotService autopilot;
    private final AutopilotEngine engine;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/jobs/{id}/autopilot")
    public View view(@PathVariable UUID id) {
        return autopilot.view(currentUserService.require(), id);
    }

    @PutMapping("/api/v1/jobs/{id}/autopilot")
    public View save(@PathVariable UUID id, @Valid @RequestBody Rules rules) {
        return autopilot.save(currentUserService.require(), id, rules);
    }

    @PostMapping("/api/v1/jobs/{id}/autopilot/run")
    public RunResult run(@PathVariable UUID id) {
        autopilot.requireManage(currentUserService.require());
        return engine.run(id, ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString());
    }

    @PostMapping("/api/v1/jobs/{id}/autopilot/approve-all")
    public Map<String, Integer> approveAll(@PathVariable UUID id) {
        return Map.of("approved", engine.approveAll(currentUserService.require(), id));
    }

    @PostMapping("/api/v1/autopilot/actions/{id}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(@PathVariable UUID id) {
        engine.approve(currentUserService.require(), id);
    }

    @PostMapping("/api/v1/autopilot/actions/{id}/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dismiss(@PathVariable UUID id) {
        engine.dismiss(currentUserService.require(), id);
    }

    @DeleteMapping("/api/v1/autopilot/account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnect() {
        autopilot.disconnect(currentUserService.require());
    }
}
