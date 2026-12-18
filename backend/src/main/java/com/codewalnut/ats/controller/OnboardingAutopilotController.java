package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.OnboardingAutopilotDtos.Panel;
import com.codewalnut.ats.dto.OnboardingAutopilotDtos.Rules;
import com.codewalnut.ats.dto.OnboardingAutopilotDtos.RunResult;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.AutopilotInbox;
import com.codewalnut.ats.service.OnboardingAutopilotService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** ONB-41: the Onboarding Autopilot; PIPE-50: what the Autopilot read from its inbox. */
@RestController
@RequiredArgsConstructor
public class OnboardingAutopilotController {

    private final OnboardingAutopilotService service;
    private final AutopilotInbox inbox;
    private final CurrentUserService currentUserService;

    private static String base() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString();
    }

    @GetMapping("/api/v1/onboarding/autopilot")
    public Panel panel() {
        return service.panel(currentUserService.require());
    }

    @PutMapping("/api/v1/onboarding/autopilot")
    public Panel save(@RequestBody Rules rules) {
        return service.save(currentUserService.require(), rules);
    }

    @PostMapping("/api/v1/onboarding/autopilot/run")
    public RunResult run() {
        return service.runNow(currentUserService.require(), base());
    }

    @GetMapping("/api/v1/autopilot/inbox")
    public Map<String, Object> inbox() {
        List<AutopilotInbox.Item> items = inbox.recent(currentUserService.require());
        return Map.of("canRead", inbox.canRead(), "items", items);
    }

    @PostMapping("/api/v1/autopilot/inbox/read")
    public AutopilotInbox.Result read() {
        return inbox.readNow(currentUserService.require(), base());
    }
}
