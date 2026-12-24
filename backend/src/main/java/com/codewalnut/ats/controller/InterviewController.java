package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.FeedbackDtos.FeedbackRequest;
import com.codewalnut.ats.dto.FeedbackDtos.FeedbackSummary;
import com.codewalnut.ats.dto.FeedbackDtos.InterviewFeedbackPage;
import com.codewalnut.ats.dto.FeedbackDtos.RecentInterview;
import com.codewalnut.ats.dto.InterviewDtos.CancelInterviewRequest;
import com.codewalnut.ats.dto.InterviewDtos.InterviewResponse;
import com.codewalnut.ats.dto.InterviewDtos.LogInterviewRequest;
import com.codewalnut.ats.dto.InterviewDtos.RescheduleInterviewRequest;
import com.codewalnut.ats.dto.InterviewDtos.ScheduleInterviewRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.InterviewFeedbackService;
import com.codewalnut.ats.service.InterviewService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class InterviewController {

    private final InterviewService interviewService;
    private final InterviewFeedbackService feedbackService;
    private final com.codewalnut.ats.service.FeedbackAskService feedbackAsks;
    private final com.codewalnut.ats.service.InterviewPackService packs;
    private final com.codewalnut.ats.service.HrRounds hrRounds;
    private final com.codewalnut.ats.service.InterviewBriefingService briefings;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/interviews")
    public List<InterviewResponse> upcoming() {
        return interviewService.upcoming(currentUserService.require());
    }

    /** INT-51: candidates the interviewers accepted who still need an HR round. */
    @GetMapping("/api/v1/interviews/hr-to-book")
    public List<com.codewalnut.ats.dto.InterviewDtos.HrRoundToBook> hrToBook() {
        return hrRounds.toBook(currentUserService.require());
    }

    @GetMapping("/api/v1/applications/{id}/interviews")
    public List<InterviewResponse> forApplication(@PathVariable UUID id) {
        return interviewService.forApplication(currentUserService.require(), id);
    }

    @PostMapping("/api/v1/applications/{id}/interviews")
    @ResponseStatus(HttpStatus.CREATED)
    public InterviewResponse schedule(@PathVariable UUID id, @Valid @RequestBody ScheduleInterviewRequest request) {
        return interviewService.schedule(currentUserService.require(), id, request);
    }

    @PostMapping("/api/v1/interviews/{id}/reschedule")
    public InterviewResponse reschedule(@PathVariable UUID id, @Valid @RequestBody RescheduleInterviewRequest request) {
        return interviewService.reschedule(currentUserService.require(), id, request);
    }

    @PostMapping("/api/v1/interviews/{id}/cancel")
    public InterviewResponse cancel(@PathVariable UUID id, @Valid @RequestBody(required = false) CancelInterviewRequest request) {
        return interviewService.cancel(currentUserService.require(), id, request == null ? null : request.reason());
    }

    @GetMapping("/api/v1/interviews/recent")
    public List<RecentInterview> recent() {
        return feedbackService.recent(currentUserService.require());
    }

    @PostMapping("/api/v1/applications/{id}/interviews/log")
    @ResponseStatus(HttpStatus.CREATED)
    public InterviewResponse log(@PathVariable UUID id, @Valid @RequestBody LogInterviewRequest request) {
        return interviewService.log(currentUserService.require(), id, request);
    }

    @GetMapping("/api/v1/interviews/feedback-due")
    public List<InterviewResponse> feedbackDue() {
        return feedbackService.due(currentUserService.require());
    }

    @GetMapping("/api/v1/interviews/{id}/feedback")
    public InterviewFeedbackPage feedback(@PathVariable UUID id) {
        return feedbackService.page(currentUserService.require(), id);
    }

    @PutMapping("/api/v1/interviews/{id}/feedback")
    public InterviewFeedbackPage submitFeedback(@PathVariable UUID id, @Valid @RequestBody FeedbackRequest request) {
        return feedbackService.submit(currentUserService.require(), id, request);
    }

    /** INT-41: emails the interviewers who haven't given feedback a link to the form. */
    @PostMapping("/api/v1/interviews/{id}/ask-feedback")
    public com.codewalnut.ats.dto.FeedbackDtos.AskFeedbackResult askFeedback(@PathVariable UUID id) {
        return feedbackAsks.ask(currentUserService.require(), id, org.springframework.web.servlet.support.ServletUriComponentsBuilder
                .fromCurrentContextPath().path("/").toUriString());
    }

    /** INT-46: the candidate pack, for the people on this interview and staff who see candidates. */
    @GetMapping("/api/v1/interviews/{id}/pack")
    public com.codewalnut.ats.dto.InterviewPackDtos.Pack pack(@PathVariable UUID id) {
        return packs.pack(currentUserService.require(), id);
    }

    @GetMapping("/api/v1/interviews/{id}/pack/resume")
    public org.springframework.http.ResponseEntity<byte[]> packResume(@PathVariable UUID id) {
        return DocumentController.file(packs.resumeFile(currentUserService.require(), id), true);
    }

    /** INT-47: emails the interviewers the pack and the feedback form (again). */
    @PostMapping("/api/v1/interviews/{id}/pack/email")
    public com.codewalnut.ats.dto.InterviewPackDtos.SendResult emailPack(@PathVariable UUID id) {
        return briefings.send(currentUserService.require(), id, org.springframework.web.servlet.support.ServletUriComponentsBuilder
                .fromCurrentContextPath().path("/").toUriString());
    }

    /** INT-48: the recording link and transcript. */
    @PutMapping("/api/v1/interviews/{id}/recording")
    public com.codewalnut.ats.dto.InterviewPackDtos.Pack saveRecording(@PathVariable UUID id,
            @Valid @RequestBody com.codewalnut.ats.dto.InterviewPackDtos.RecordingRequest request) {
        return packs.saveRecording(currentUserService.require(), id, request);
    }

    /** INT-47: what the pack would lack for these candidates, before booking. */
    @GetMapping("/api/v1/interview-readiness")
    public List<com.codewalnut.ats.dto.InterviewPackDtos.Readiness> readiness(
            @org.springframework.web.bind.annotation.RequestParam List<UUID> applicationIds,
            @org.springframework.web.bind.annotation.RequestParam(required = false) com.codewalnut.ats.domain.InterviewRound round) {
        return packs.readiness(currentUserService.require(), applicationIds, round);
    }

    @GetMapping("/api/v1/applications/{id}/interview-feedback")
    public List<FeedbackSummary> feedbackSummaries(@PathVariable UUID id) {
        return feedbackService.summaries(currentUserService.require(), id);
    }
}
