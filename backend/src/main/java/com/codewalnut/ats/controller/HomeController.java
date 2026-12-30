package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.HomeDtos.Home;
import com.codewalnut.ats.dto.HomeDtos.Progress;
import com.codewalnut.ats.dto.HomeDtos.StartOfDay;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.DayProgressService;
import com.codewalnut.ats.service.HomeService;
import com.codewalnut.ats.service.StartOfDayService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** PIPE-56: what needs the signed-in person today. */
@RestController
@RequiredArgsConstructor
public class HomeController {

    private final HomeService homes;
    private final StartOfDayService startOfDay;
    private final DayProgressService progress;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/home")
    public Home home() {
        return homes.home(currentUserService.require());
    }

    /** PIPE-59: who the hiring team contacts first today, in every open opening or one of them. */
    @GetMapping("/api/v1/home/start-of-day")
    public StartOfDay startOfDay(@RequestParam(required = false) UUID jobId) {
        return startOfDay.people(currentUserService.require(), jobId);
    }

    /** PIPE-65: what happened today, and who waits for the hiring team's decision. */
    @GetMapping("/api/v1/home/progress")
    public Progress progress() {
        return progress.today(currentUserService.require());
    }
}
