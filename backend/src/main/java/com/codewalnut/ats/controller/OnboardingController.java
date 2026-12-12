package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.OnboardingDtos.AddTaskRequest;
import com.codewalnut.ats.dto.OnboardingDtos.AssignTaskRequest;
import com.codewalnut.ats.dto.OnboardingDtos.CreatePacketRequest;
import com.codewalnut.ats.dto.OnboardingDtos.MyTask;
import com.codewalnut.ats.dto.OnboardingDtos.OfferedCandidate;
import com.codewalnut.ats.dto.OnboardingDtos.OnboardingOptions;
import com.codewalnut.ats.dto.OnboardingDtos.PacketSummary;
import com.codewalnut.ats.dto.OnboardingDtos.PacketView;
import com.codewalnut.ats.dto.OnboardingDtos.SaveTemplateRequest;
import com.codewalnut.ats.dto.OnboardingDtos.TaskView;
import com.codewalnut.ats.dto.OnboardingDtos.TemplateSummary;
import com.codewalnut.ats.dto.OnboardingDtos.TemplateView;
import com.codewalnut.ats.dto.OnboardingDtos.UpdatePacketRequest;
import com.codewalnut.ats.dto.OnboardingDtos.UpdateTaskRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.OnboardingService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Onboarding templates, packets and tasks (docs/features/onboarding.md). Access is decided in the service. */
@RestController
@RequestMapping("/api/v1/onboarding")
@RequiredArgsConstructor
public class OnboardingController {

    private final OnboardingService onboarding;
    private final com.codewalnut.ats.service.OnboardingDashboardService dashboardService;
    private final CurrentUserService currentUserService;
    private final com.codewalnut.ats.service.OnboardingHandbookService handbookService;
    private final com.codewalnut.ats.service.OnboardingInviteService inviteService;

    /** ONB-15: how much onboarding is complete, and what is stuck. */
    @GetMapping("/dashboard")
    public com.codewalnut.ats.dto.OnboardingDashboardDtos.Dashboard dashboard() {
        return dashboardService.dashboard(currentUserService.require());
    }

    @GetMapping("/options")
    public OnboardingOptions options() {
        return onboarding.options(currentUserService.require());
    }

    @GetMapping("/templates")
    public List<TemplateSummary> templates() {
        return onboarding.templates(currentUserService.require());
    }

    @PostMapping("/templates")
    @ResponseStatus(HttpStatus.CREATED)
    public TemplateView createTemplate(@Valid @RequestBody SaveTemplateRequest request) {
        return onboarding.createTemplate(currentUserService.require(), request);
    }

    @GetMapping("/templates/{id}")
    public TemplateView template(@PathVariable UUID id) {
        return onboarding.template(currentUserService.require(), id);
    }

    @PutMapping("/templates/{id}")
    public TemplateView updateTemplate(@PathVariable UUID id, @Valid @RequestBody SaveTemplateRequest request) {
        return onboarding.updateTemplate(currentUserService.require(), id, request);
    }

    @GetMapping("/ready")
    public List<OfferedCandidate> ready() {
        return onboarding.readyToOnboard(currentUserService.require());
    }

    @GetMapping("/packets")
    public List<PacketSummary> packets() {
        return onboarding.packets(currentUserService.require());
    }

    @PostMapping("/packets")
    @ResponseStatus(HttpStatus.CREATED)
    public PacketView createPacket(@Valid @RequestBody CreatePacketRequest request) {
        var actor = currentUserService.require();
        return withInvite(actor, onboarding.createPacket(actor, request));
    }

    /** ONB-17: emails the portal invite again, or for the first time. */
    @PostMapping("/packets/{id}/invite")
    public PacketView sendInvite(@PathVariable UUID id) {
        var actor = currentUserService.require();
        inviteService.sendNow(actor, id, baseUrl());
        return onboarding.packet(actor, id);
    }

    /**
     * ONB-17: once the packet's change is saved, emails the new hire's invite if it is waiting. Runs in its own
     * transaction, so a failed email never undoes the change.
     */
    private PacketView withInvite(com.codewalnut.ats.domain.AppUser actor, PacketView saved) {
        if (!"PENDING".equals(saved.invite().status())) {
            return saved;
        }
        inviteService.sendIfWaiting(actor, saved.summary().id(), baseUrl());
        return onboarding.packet(actor, saved.summary().id());
    }

    private static String baseUrl() {
        return org.springframework.web.servlet.support.ServletUriComponentsBuilder.fromCurrentContextPath().path("/")
                .toUriString();
    }

    @GetMapping("/packets/{id}")
    public PacketView packet(@PathVariable UUID id) {
        return onboarding.packet(currentUserService.require(), id);
    }

    @PutMapping("/packets/{id}")
    public PacketView updatePacket(@PathVariable UUID id, @Valid @RequestBody UpdatePacketRequest request) {
        var actor = currentUserService.require();
        return withInvite(actor, onboarding.updatePacket(actor, id, request));
    }

    @PostMapping("/packets/{id}/cancel")
    public PacketView cancelPacket(@PathVariable UUID id) {
        return onboarding.cancelPacket(currentUserService.require(), id);
    }

    @PostMapping("/packets/{id}/tasks")
    public PacketView addTask(@PathVariable UUID id, @Valid @RequestBody AddTaskRequest request) {
        var actor = currentUserService.require();
        return withInvite(actor, onboarding.addTask(actor, id, request));
    }

    @PutMapping("/packets/{id}/tasks/{taskId}/assignee")
    public PacketView assignTask(@PathVariable UUID id, @PathVariable UUID taskId,
            @RequestBody AssignTaskRequest request) {
        var actor = currentUserService.require();
        return withInvite(actor, onboarding.assignTask(actor, id, taskId, request));
    }

    @PatchMapping("/packets/{id}/tasks/{taskId}")
    public TaskView updateTask(@PathVariable UUID id, @PathVariable UUID taskId,
            @Valid @RequestBody UpdateTaskRequest request) {
        return onboarding.updateTask(currentUserService.require(), id, taskId, request);
    }

    /** A file the new hire uploaded for a task (ONB-11). */
    @GetMapping("/packets/{id}/documents/{documentId}")
    public org.springframework.http.ResponseEntity<byte[]> document(@PathVariable UUID id, @PathVariable UUID documentId,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean inline) {
        return DocumentController.file(onboarding.document(currentUserService.require(), id, documentId), inline);
    }

    // ---- Handbook (ONB-16)

    @GetMapping("/handbook")
    public List<com.codewalnut.ats.dto.OnboardingDtos.ArticleView> handbook() {
        return handbookService.list(currentUserService.require());
    }

    @PostMapping("/handbook")
    @ResponseStatus(HttpStatus.CREATED)
    public com.codewalnut.ats.dto.OnboardingDtos.ArticleView addArticle(
            @Valid @RequestBody com.codewalnut.ats.dto.OnboardingDtos.SaveArticleRequest request) {
        return handbookService.create(currentUserService.require(), request);
    }

    @PutMapping("/handbook/{id}")
    public com.codewalnut.ats.dto.OnboardingDtos.ArticleView updateArticle(@PathVariable UUID id,
            @Valid @RequestBody com.codewalnut.ats.dto.OnboardingDtos.SaveArticleRequest request) {
        return handbookService.update(currentUserService.require(), id, request);
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/handbook/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteArticle(@PathVariable UUID id) {
        handbookService.delete(currentUserService.require(), id);
    }

    @GetMapping("/my-tasks")
    public List<MyTask> myTasks() {
        return onboarding.myTasks(currentUserService.require());
    }
}
