package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.JoiningDtos.Joining;
import com.codewalnut.ats.dto.JoiningDtos.JoiningRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.JoiningService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** CAND-13 "Will they join?" on a candidate's page. */
@RestController
@RequiredArgsConstructor
public class JoiningController {

    private final JoiningService joining;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/applications/{id}/joining")
    public Joining of(@PathVariable UUID id) {
        return joining.of(currentUserService.require(), id);
    }

    @PutMapping("/api/v1/applications/{id}/joining")
    public Joining save(@PathVariable UUID id, @Valid @RequestBody JoiningRequest request) {
        return joining.save(currentUserService.require(), id, request);
    }
}
