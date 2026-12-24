package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.HomeDtos.Home;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.HomeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** PIPE-56: what needs the signed-in person today. */
@RestController
@RequiredArgsConstructor
public class HomeController {

    private final HomeService homes;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/home")
    public Home home() {
        return homes.home(currentUserService.require());
    }
}
