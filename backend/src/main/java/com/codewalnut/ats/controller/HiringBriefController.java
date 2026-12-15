package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.HiringBriefDtos.Brief;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.HiringBriefService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** PIPE-42: the daily hiring brief. */
@RestController
@RequiredArgsConstructor
public class HiringBriefController {

    private final HiringBriefService briefs;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/hiring-brief")
    public Brief brief() {
        return briefs.brief(currentUserService.require());
    }
}
