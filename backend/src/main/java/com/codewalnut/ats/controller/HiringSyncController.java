package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.HiringSyncDtos.SyncState;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.HiringSync;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** PIPE-60: keeping the app up to date from the connected Google account. */
@RestController
@RequestMapping("/api/v1/hiring-sync")
@RequiredArgsConstructor
public class HiringSyncController {

    private final HiringSync sync;
    private final CurrentUserService currentUserService;

    @GetMapping
    public SyncState state() {
        return sync.state(currentUserService.require());
    }

    /** Sent when someone opens the app; now=true when they press "Check now". */
    @PostMapping
    public SyncState check(@RequestParam(defaultValue = "false") boolean now) {
        return sync.check(currentUserService.require(), now);
    }
}
