package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.AiInterviewDtos.CreateInterviewRequest;
import com.codewalnut.ats.dto.AiInterviewDtos.CreateInterviewResult;
import com.codewalnut.ats.dto.AiInterviewDtos.JobInterviews;
import com.codewalnut.ats.dto.AiInterviewDtos.VideoSaved;
import com.codewalnut.ats.security.CurrentCandidateService;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.AiInterviewService;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** AI interviews (ADR-0030): build one for an opening, video answers, the ranking and the recorded videos. */
@RestController
@RequiredArgsConstructor
public class AiInterviewController {

    private final AiInterviewService interviews;
    private final com.codewalnut.ats.client.SpeechToText speech;
    private final com.codewalnut.ats.service.AiCallService calls;
    private final com.codewalnut.ats.service.AiTechInterviewService techInterviews;
    private final com.codewalnut.ats.service.ReviewAssignmentService assignments;
    private final CurrentUserService currentUserService;
    private final CurrentCandidateService currentCandidateService;
    private final com.codewalnut.ats.service.InterviewAnswerChecks answerChecks;

    /** A 15-minute live AI call for the opening (AINT-29), ready to send. */
    @PostMapping("/api/v1/ai-interviews/call")
    public com.codewalnut.ats.dto.AssessmentDtos.AssessmentDetail createCall(@RequestBody java.util.Map<String, UUID> body) {
        UUID jobId = body.get("jobId");
        if (jobId == null) {
            throw new IllegalArgumentException("jobId: choose the opening");
        }
        return interviews.createCall(currentUserService.require(), jobId);
    }

    // ---- the candidate's side of a live AI call ----

    @GetMapping("/api/v1/candidate/calls/{id}")
    public com.codewalnut.ats.dto.AiCallDtos.CallState callState(@PathVariable UUID id) {
        return calls.state(currentCandidateService.require(), id);
    }

    @PostMapping("/api/v1/candidate/calls/{id}/start")
    public com.codewalnut.ats.dto.AiCallDtos.CallState startCall(@PathVariable UUID id,
            @RequestParam(value = "honest", defaultValue = "false") boolean honest) {
        return calls.start(currentCandidateService.require(), id, honest);
    }

    /** The answer to the current question: the transcript, its length and (optionally) the recording. */
    @PostMapping("/api/v1/candidate/calls/{id}/answer")
    public com.codewalnut.ats.dto.AiCallDtos.CallState answerCall(@PathVariable UUID id, @RequestParam("turnId") UUID turnId,
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "transcript", required = false) String transcript, @RequestParam("seconds") int seconds)
            throws IOException {
        return calls.answer(currentCandidateService.require(), id, turnId, file, transcript, seconds);
    }

    @PostMapping("/api/v1/ai-interviews")
    public CreateInterviewResult create(@Valid @RequestBody CreateInterviewRequest request) {
        return interviews.create(currentUserService.require(), request);
    }

    /** The questions of hand-written senior Java set 1–4, to read before creating one. */
    @GetMapping("/api/v1/ai-interviews/sets/{set}")
    public com.codewalnut.ats.dto.AiInterviewDtos.QuestionSetPreview previewSet(@PathVariable int set,
            @RequestParam(value = "jobId", required = false) UUID jobId) {
        return interviews.previewSet(currentUserService.require(), set, jobId);
    }

    /** Room left for interview videos, with a warning when it's running low. */
    @GetMapping("/api/v1/ai-interviews/storage")
    public com.codewalnut.ats.dto.AiInterviewDtos.Storage storage() {
        return interviews.storage(currentUserService.require());
    }

    /** What deleting the videos of AI interviews finished more than `days` ago (all openings) would free. */
    @GetMapping("/api/v1/ai-interviews/old-videos")
    public com.codewalnut.ats.dto.AiInterviewDtos.Cleanup oldVideos(@RequestParam(value = "days", defaultValue = "7") int days,
            @RequestParam(value = "includeShortlisted", defaultValue = "false") boolean includeShortlisted) {
        return interviews.oldVideosPreview(currentUserService.require(), days, includeShortlisted);
    }

    /** Free space: delete those videos; transcripts, scores and reviews stay. */
    @org.springframework.web.bind.annotation.DeleteMapping("/api/v1/ai-interviews/old-videos")
    public com.codewalnut.ats.dto.AiInterviewDtos.Cleanup deleteOldVideos(@RequestParam(value = "days", defaultValue = "7") int days,
            @RequestParam(value = "includeShortlisted", defaultValue = "false") boolean includeShortlisted) {
        return interviews.deleteOldVideos(currentUserService.require(), days, includeShortlisted);
    }

    /** What deleting the opening's rejected and withdrawn candidates' videos would free. */
    @GetMapping("/api/v1/jobs/{id}/ai-interviews/closed-videos")
    public com.codewalnut.ats.dto.AiInterviewDtos.Cleanup closedVideos(@PathVariable UUID id) {
        return interviews.cleanupPreview(currentUserService.require(), id);
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/api/v1/jobs/{id}/ai-interviews/closed-videos")
    public com.codewalnut.ats.dto.AiInterviewDtos.Cleanup deleteClosedVideos(@PathVariable UUID id) {
        return interviews.deleteClosedVideos(currentUserService.require(), id);
    }

    /** Delete candidates' AI interviews for good (answers, videos, review, verdicts); the candidates stay. */
    @PostMapping("/api/v1/ai-interviews/delete")
    public com.codewalnut.ats.dto.AiInterviewDtos.Deleted delete(
            @Valid @RequestBody com.codewalnut.ats.dto.AiInterviewDtos.DeleteInterviewsRequest request) {
        return interviews.deleteInterviews(currentUserService.require(), request.inviteIds());
    }

    /** The opening's must-haves and nice-to-haves for AI interview reviewers, and what the description gives (AINT-39). */
    @GetMapping("/api/v1/jobs/{id}/requirements")
    public java.util.Map<String, com.codewalnut.ats.service.JobRequirements.Split> requirements(@PathVariable UUID id) {
        return assignments.requirements(currentUserService.require(), id);
    }

    /** Saves them, one per line; both empty: read them from the description again. */
    @org.springframework.web.bind.annotation.PutMapping("/api/v1/jobs/{id}/requirements")
    public com.codewalnut.ats.service.JobRequirements.Split saveRequirements(@PathVariable UUID id,
            @org.springframework.web.bind.annotation.RequestBody java.util.Map<String, String> body) {
        String must = body.get("mustHaves");
        String nice = body.get("niceToHaves");
        if ((must != null && must.length() > 8000) || (nice != null && nice.length() > 8000)) {
            throw new IllegalArgumentException("Keep each list under 8000 characters");
        }
        return assignments.saveRequirements(currentUserService.require(), id, must, nice);
    }

    /** The opening's candidates who haven't taken any AI interview yet, to send the Coffee Chat to (AINT-34). */
    @GetMapping("/api/v1/jobs/{id}/ai-interviews/not-taken")
    public java.util.List<com.codewalnut.ats.dto.AiInterviewDtos.NotTaken> notTaken(@PathVariable UUID id) {
        return interviews.notTaken(currentUserService.require(), id);
    }

    /** Send the opening's AI Coffee Chat to these candidates (AINT-34), made on first use. */
    @PostMapping("/api/v1/ai-interviews/coffee-chats")
    public com.codewalnut.ats.dto.AiInterviewDtos.TechSendResult sendCoffeeChats(
            @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody com.codewalnut.ats.dto.AiInterviewDtos.TechSendRequest request) {
        return techInterviews.sendCoffeeChats(currentUserService.require(), request.applicationIds(), request.dueDays(), request.sendEmail(),
                org.springframework.web.servlet.support.ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString());
    }

    /** Send the AI Tech Interview to the candidates picked from the Coffee Chat results (AINT-33). */
    @PostMapping("/api/v1/ai-interviews/tech-interviews")
    public com.codewalnut.ats.dto.AiInterviewDtos.TechSendResult sendTech(
            @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody com.codewalnut.ats.dto.AiInterviewDtos.TechSendRequest request) {
        return techInterviews.send(currentUserService.require(), request.applicationIds(), request.dueDays(), request.sendEmail(),
                org.springframework.web.servlet.support.ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString());
    }

    /** Every opening's AI interviews and calls, for the AI interviews page and its analytics (AINT-31). */
    @GetMapping("/api/v1/ai-interviews/all")
    public com.codewalnut.ats.dto.AiInterviewDtos.AllInterviews all() {
        return interviews.all(currentUserService.require());
    }

    @GetMapping("/api/v1/jobs/{id}/ai-interviews")
    public JobInterviews ranking(@PathVariable UUID id) {
        return interviews.ranking(currentUserService.require(), id);
    }

    /** AINT-42: transcribe the answers again (e.g. once Google Speech-to-Text is set up), then review again. */
    @PostMapping("/api/v1/tests/{id}/transcribe-again")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void transcribeOneAgain(@PathVariable UUID id) {
        interviews.transcribeAgain(currentUserService.require(), id);
    }

    @PostMapping("/api/v1/tests/{id}/review-again")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reviewAgain(@PathVariable UUID id) {
        interviews.reviewAgain(currentUserService.require(), id);
    }

    /** Review again with the AI every submitted interview in the opening it hasn't reviewed (failed or basic). */
    @PostMapping("/api/v1/jobs/{id}/ai-interviews/review-again")
    public java.util.Map<String, Integer> reviewAllAgain(@PathVariable UUID id) {
        return java.util.Map.of("queued", interviews.reviewAllAgain(currentUserService.require(), id));
    }

    /** AINT-41: transcribe the opening's submitted interviews again with Google Speech-to-Text, then review them again. */
    @PostMapping("/api/v1/jobs/{id}/ai-interviews/transcribe-again")
    public java.util.Map<String, Integer> transcribeAgain(@PathVariable UUID id) {
        return java.util.Map.of("queued", interviews.transcribeAgain(currentUserService.require(), id, speech.enabled()));
    }

    /** Let the candidate finish: reopens a submitted interview for the given minutes, keeping saved answers. */
    @PostMapping("/api/v1/tests/{id}/reopen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reopen(@PathVariable UUID id, @RequestParam(value = "minutes", defaultValue = "60") int minutes) {
        interviews.reopen(currentUserService.require(), id, minutes);
    }

    /** A recorded answer; supports byte ranges so the player can seek. */
    @GetMapping("/api/v1/tests/{id}/videos/{videoId}")
    public ResponseEntity<Resource> video(@PathVariable UUID id, @PathVariable UUID videoId,
            @RequestParam(value = "as", required = false) String as) {
        // ?as=mp4: a copy iPhones and Safari can play (Chrome records WebM).
        AiInterviewService.VideoFile file = "mp4".equals(as)
                ? interviews.mp4(interviews.videoRecord(currentUserService.require(), id, videoId))
                : interviews.video(currentUserService.require(), id, videoId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                .body(file.resource());
    }

    @PostMapping("/api/v1/candidate/tests/{id}/questions/{questionId}/video")
    public VideoSaved upload(@PathVariable UUID id, @PathVariable UUID questionId, @RequestPart("file") MultipartFile file,
            @RequestParam(value = "transcript", required = false) String transcript, @RequestParam("seconds") int seconds,
            @RequestParam(value = "focusLosses", defaultValue = "0") int focusLosses) throws IOException {
        return interviews.upload(currentCandidateService.require(), id, questionId, file, transcript, seconds, focusLosses);
    }

    /** The candidate opens a spoken question (AINT-24): its text, and the thinking time before recording starts. */
    @PostMapping("/api/v1/candidate/tests/{id}/questions/{questionId}/reveal")
    public com.codewalnut.ats.dto.AiInterviewDtos.RevealedQuestion reveal(@PathVariable UUID id, @PathVariable UUID questionId) {
        return answerChecks.reveal(currentCandidateService.require(), id, questionId);
    }

    /** Staff: end a running AI interview now, e.g. after watching answers read out (AINT-24). */
    @PostMapping("/api/v1/tests/{id}/end")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void end(@PathVariable UUID id, @RequestBody(required = false) @Valid com.codewalnut.ats.dto.AiInterviewDtos.EndRequest request) {
        interviews.end(currentUserService.require(), id, request == null ? null : request.reason());
    }
}
