package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.InterviewerDtos.Interviewer;
import com.codewalnut.ats.dto.InterviewerDtos.SkillsRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.InterviewerService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** PIPE-44: interviewers and their skills. */
@RestController
@RequiredArgsConstructor
public class InterviewerController {

    private final InterviewerService interviewers;
    private final CurrentUserService currentUserService;

    /** jobId / applicationId: put the interviewers whose skills match first, and say which skills match. */
    @GetMapping("/api/v1/interviewers")
    public List<Interviewer> list(@RequestParam(required = false) UUID jobId, @RequestParam(required = false) UUID applicationId) {
        return interviewers.list(currentUserService.require(), jobId, applicationId);
    }

    @PutMapping("/api/v1/interviewers/skills")
    public Map<String, List<String>> setSkills(@Valid @RequestBody SkillsRequest request) {
        return Map.of("skills", interviewers.setSkills(currentUserService.require(), request.email(), request.skills()));
    }
}
