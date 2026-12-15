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

    /** ONB-39: HR proposes up to three times; the trainer is emailed to pick one. */
    @PostMapping("/packets/{id}/induction/sessions/{sessionId}/propose")
    public com.codewalnut.ats.dto.InductionDtos.PlanResult propose(@PathVariable UUID id, @PathVariable UUID sessionId,
            @Valid @RequestBody com.codewalnut.ats.dto.InductionDtos.ProposeRequest request) {
        return induction.propose(currentUserService.require(), id, sessionId, request, appUrl());
    }

    /** ONB-39: the trainer picks a proposed time; the Meet invite goes from their calendar when Google is connected. */
    @PostMapping("/packets/{id}/induction/sessions/{sessionId}/accept")
    public com.codewalnut.ats.dto.InductionDtos.PlanResult accept(@PathVariable UUID id, @PathVariable UUID sessionId,
            @Valid @RequestBody com.codewalnut.ats.dto.InductionDtos.AcceptRequest request) {
        var actor = currentUserService.require();
        var result = induction.accept(actor, id, sessionId, request.slot());
        if (result.session().startsAt() != null && !result.session().proposal().waitingForInvite()) {
            return new com.codewalnut.ats.dto.InductionDtos.PlanResult(
                    reminders.announceScheduled(actor, id, sessionId, false, appUrl() + "welcome"), result.message());
        }
        return result;
    }

    /** ONB-39: none of the proposed times work; HR is told. */
    @PostMapping("/packets/{id}/induction/sessions/{sessionId}/decline")
    public com.codewalnut.ats.dto.InductionDtos.PlanResult decline(@PathVariable UUID id, @PathVariable UUID sessionId,
            @Valid @RequestBody com.codewalnut.ats.dto.InductionDtos.DeclineRequest request) {
        return induction.decline(currentUserService.require(), id, sessionId, request.note());
    }

    /** ONB-39: HR sends the Meet invites for every accepted time that hasn't got one, from their calendar. */
    @PostMapping("/packets/{id}/induction/send-accepted")
    public com.codewalnut.ats.dto.InductionDtos.SendAcceptedResult sendAccepted(@PathVariable UUID id) {
        var actor = currentUserService.require();
        var result = induction.sendAccepted(actor, id);
        for (UUID sessionId : result.scheduled()) {
            reminders.announceScheduled(actor, id, sessionId, false, appUrl() + "welcome");
        }
        return result;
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
