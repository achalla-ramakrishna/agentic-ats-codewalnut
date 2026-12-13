package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.InductionDtos.AddInductionRequest;
import com.codewalnut.ats.dto.InductionDtos.AddSessionRequest;
import com.codewalnut.ats.dto.InductionDtos.HeldRequest;
import com.codewalnut.ats.dto.InductionDtos.InductionView;
import com.codewalnut.ats.dto.InductionDtos.MaterialsRequest;
import com.codewalnut.ats.dto.InductionDtos.MentorRequest;
import com.codewalnut.ats.dto.InductionDtos.MyInduction;
import com.codewalnut.ats.dto.InductionDtos.QuizDraft;
import com.codewalnut.ats.dto.InductionDtos.ReviewRequest;
import com.codewalnut.ats.dto.InductionDtos.ScheduleRequest;
import com.codewalnut.ats.dto.InductionDtos.SessionView;
import com.codewalnut.ats.dto.InductionDtos.UpdateSessionRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.InductionReminderService;
import com.codewalnut.ats.service.InductionService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The Induction Program on a packet (ONB-29..33, ADR-0042). Access is decided in the service. */
@RestController
@RequestMapping("/api/v1/onboarding")
@RequiredArgsConstructor
public class InductionController {

    private final InductionService induction;
    private final InductionReminderService reminders;
    private final CurrentUserService currentUserService;

    @GetMapping("/induction/mine")
    public List<MyInduction> mine() {
        return induction.mine(currentUserService.require());
    }

    @GetMapping("/packets/{id}/induction")
    public InductionView get(@PathVariable UUID id) {
        return induction.induction(currentUserService.require(), id);
    }

    @PostMapping("/packets/{id}/induction")
    public InductionView add(@PathVariable UUID id, @Valid @RequestBody(required = false) AddInductionRequest request) {
        return induction.addTo(currentUserService.require(), id, request);
    }

    @PutMapping("/packets/{id}/induction/mentor")
    public InductionView mentor(@PathVariable UUID id, @RequestBody MentorRequest request) {
        var actor = currentUserService.require();
        var current = induction.induction(actor, id).mentor();
        UUID before = current == null ? null : current.id();
        InductionView view = induction.setMentor(actor, id, request.mentorId());
        if (request.mentorId() == null || request.mentorId().equals(before)) {
            return view;
        }
        return view.withNotice(reminders.announceMentor(actor, id, true, appUrl()));
    }

    @PostMapping("/packets/{id}/induction/sessions")
    public InductionView addSession(@PathVariable UUID id, @Valid @RequestBody AddSessionRequest request) {
        return induction.addSession(currentUserService.require(), id, request);
    }

    @DeleteMapping("/packets/{id}/induction/sessions/{sessionId}")
    public InductionView removeSession(@PathVariable UUID id, @PathVariable UUID sessionId) {
        return induction.removeSession(currentUserService.require(), id, sessionId);
    }

    @PatchMapping("/packets/{id}/induction/sessions/{sessionId}")
    public SessionView update(@PathVariable UUID id, @PathVariable UUID sessionId,
            @Valid @RequestBody UpdateSessionRequest request) {
        return induction.updateSession(currentUserService.require(), id, sessionId, request);
    }

    /** Sends or moves the Google Meet invite (ONB-30). */
    @PostMapping("/packets/{id}/induction/sessions/{sessionId}/schedule")
    public SessionView schedule(@PathVariable UUID id, @PathVariable UUID sessionId,
            @Valid @RequestBody ScheduleRequest request) {
        var actor = currentUserService.require();
        java.time.Instant before = induction.sessionView(actor, id, sessionId).startsAt();
        SessionView view = induction.schedule(actor, id, sessionId, request);
        if (view.startsAt() == null || view.startsAt().equals(before)) {
            return view;
        }
        return reminders.announceScheduled(actor, id, sessionId, before != null, appUrl() + "welcome");
    }

    @DeleteMapping("/packets/{id}/induction/sessions/{sessionId}/schedule")
    public SessionView unschedule(@PathVariable UUID id, @PathVariable UUID sessionId) {
        return induction.unschedule(currentUserService.require(), id, sessionId);
    }

    /** ONB-34: email (from your Gmail) and WhatsApp the people in the session now. */
    @PostMapping("/packets/{id}/induction/sessions/{sessionId}/remind")
    public SessionView remind(@PathVariable UUID id, @PathVariable UUID sessionId) {
        return reminders.remindNow(currentUserService.require(), id, sessionId, appUrl() + "welcome");
    }

    /** The app's address, ending in "/", for links in messages. */
    static String appUrl() {
        return org.springframework.web.servlet.support.ServletUriComponentsBuilder.fromCurrentContextPath().path("/")
                .toUriString();
    }

    @PutMapping("/packets/{id}/induction/sessions/{sessionId}/held")
    public SessionView held(@PathVariable UUID id, @PathVariable UUID sessionId, @RequestBody HeldRequest request) {
        return induction.held(currentUserService.require(), id, sessionId, request.held());
    }

    @PostMapping("/packets/{id}/induction/sessions/{sessionId}/materials")
    public SessionView addMaterials(@PathVariable UUID id, @PathVariable UUID sessionId,
            @Valid @RequestBody MaterialsRequest request) {
        var actor = currentUserService.require();
        induction.addMaterials(actor, id, sessionId, request.fileIds());
        return reminders.announceMaterials(actor, id, sessionId, request.fileIds(), appUrl() + "welcome");
    }

    @DeleteMapping("/packets/{id}/induction/sessions/{sessionId}/materials/{fileId}")
    public SessionView removeMaterial(@PathVariable UUID id, @PathVariable UUID sessionId, @PathVariable UUID fileId) {
        return induction.removeMaterial(currentUserService.require(), id, sessionId, fileId);
    }

    @GetMapping("/packets/{id}/induction/sessions/{sessionId}/materials/{fileId}")
    public ResponseEntity<byte[]> material(@PathVariable UUID id, @PathVariable UUID sessionId,
            @PathVariable UUID fileId, @RequestParam(defaultValue = "false") boolean inline) {
        var f = induction.material(currentUserService.require(), id, sessionId, fileId);
        return DocumentController.file(f.getFileName(), f.getContentType(), f.getData(), inline);
    }

    /** A quiz drafted by the AI; nothing is saved (ONB-31). */
    @PostMapping("/packets/{id}/induction/sessions/{sessionId}/quiz/draft")
    public QuizDraft draftQuiz(@PathVariable UUID id, @PathVariable UUID sessionId) {
        return induction.draftQuiz(currentUserService.require(), id, sessionId);
    }

    @PostMapping("/packets/{id}/induction/sessions/{sessionId}/exercise/review")
    public SessionView review(@PathVariable UUID id, @PathVariable UUID sessionId,
            @Valid @RequestBody ReviewRequest request) {
        return induction.review(currentUserService.require(), id, sessionId, request.accept(), request.comment());
    }
}
