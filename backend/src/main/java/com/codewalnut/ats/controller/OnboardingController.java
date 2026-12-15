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
    private final com.codewalnut.ats.service.OnboardingTypeService typeService;
    private final com.codewalnut.ats.service.OnboardingFileService fileService;
    private final com.codewalnut.ats.service.InductionReminderService reminders;
    private final com.codewalnut.ats.service.NewHireWorkEmailService workEmailService;
    private final com.codewalnut.ats.service.OnboardingOwnerEmailService ownerEmails;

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
        PacketView saved = withInvite(actor, onboarding.createPacket(actor, request));
        // ONB-39: each task owner hears what to do, with a link to their tasks (one email each).
        emailOwnersQuietly(actor, saved.summary().id(), null);
        if (request.mentorId() != null) {
            // ONB-35: tell the mentor (the new hire hears about their mentor in the portal and the invite).
            reminders.announceMentor(actor, saved.summary().id(), false, baseUrl());
        }
        return saved;
    }

    /** ONB-17: emails the portal invite again, or for the first time. */
    @PostMapping("/packets/{id}/invite")
    public PacketView sendInvite(@PathVariable UUID id) {
        var actor = currentUserService.require();
        inviteService.sendNow(actor, id, baseUrl());
        return onboarding.packet(actor, id);
    }

    /** ONB-37: records the new hire's company email; they sign in with it from now on. */
    @PostMapping("/packets/{id}/work-email")
    public com.codewalnut.ats.service.NewHireWorkEmailService.Result setWorkEmail(@PathVariable UUID id,
            @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody
            com.codewalnut.ats.dto.OnboardingDtos.WorkEmailRequest request) {
        return workEmailService.set(currentUserService.require(), id, request.email(), baseUrl());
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

    /** ✉️ Email all task owners (ONB-38): each owner of an open task gets one email from the coordinator's Gmail. */
    @PostMapping("/packets/{id}/email-owners")
    public com.codewalnut.ats.dto.OnboardingDtos.OwnerEmailResult emailOwners(@PathVariable UUID id) {
        return ownerEmails.send(currentUserService.require(), id, null, baseUrl());
    }

    /** ✉️ Email owner (ONB-38): the task's owner gets what to do and a link to My onboarding tasks. */
    @PostMapping("/packets/{id}/tasks/{taskId}/email-owner")
    public com.codewalnut.ats.dto.OnboardingDtos.OwnerEmailResult emailOwner(@PathVariable UUID id, @PathVariable UUID taskId) {
        return ownerEmails.send(currentUserService.require(), id, taskId, baseUrl());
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
        PacketView saved = withInvite(actor, onboarding.addTask(actor, id, request));
        if (request.assigneeId() != null) {
            saved.tasks().stream().max(java.util.Comparator.comparingInt(t -> t.position()))
                    .ifPresent(t -> emailOwnersQuietly(actor, id, t.id()));
        }
        return saved;
    }

    /** ONB-39: emails a new owner after the change is saved; a missing Google connection never undoes it. */
    private void emailOwnersQuietly(com.codewalnut.ats.domain.AppUser actor, UUID packetId, UUID taskId) {
        try {
            ownerEmails.send(actor, packetId, taskId, baseUrl());
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(OnboardingController.class).info("Owner email for packet {} not sent: {}", packetId, e.getMessage());
        }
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

    // ---- Task types, files and approvals (ONB-18..ONB-24)

    @GetMapping("/types")
    public List<com.codewalnut.ats.dto.OnboardingDtos.TypeView> types() {
        return typeService.list(currentUserService.require());
    }

    @PostMapping("/types")
    @ResponseStatus(HttpStatus.CREATED)
    public com.codewalnut.ats.dto.OnboardingDtos.TypeView createType(
            @Valid @RequestBody com.codewalnut.ats.dto.OnboardingDtos.SaveTypeRequest request) {
        return typeService.create(currentUserService.require(), request);
    }

    @PutMapping("/types/{typeId}")
    public com.codewalnut.ats.dto.OnboardingDtos.TypeView updateType(@PathVariable UUID typeId,
            @Valid @RequestBody com.codewalnut.ats.dto.OnboardingDtos.SaveTypeRequest request) {
        return typeService.update(currentUserService.require(), typeId, request);
    }

    @PostMapping(path = "/files", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public com.codewalnut.ats.dto.OnboardingDtos.FileView upload(
            @org.springframework.web.bind.annotation.RequestParam("file")
            org.springframework.web.multipart.MultipartFile file) {
        return fileService.upload(currentUserService.require(), file);
    }

    public record AttachRequest(@jakarta.validation.constraints.NotNull
            @jakarta.validation.constraints.Size(min = 1, max = 10) List<UUID> fileIds) {}

    @PostMapping("/packets/{id}/tasks/{taskId}/files")
    public TaskView attach(@PathVariable UUID id, @PathVariable UUID taskId, @Valid @RequestBody AttachRequest request) {
        return onboarding.attachEvidence(currentUserService.require(), id, taskId, request.fileIds());
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/packets/{id}/tasks/{taskId}/files/{fileId}")
    public TaskView removeFile(@PathVariable UUID id, @PathVariable UUID taskId, @PathVariable UUID fileId) {
        return onboarding.removeFile(currentUserService.require(), id, taskId, fileId);
    }

    @GetMapping("/packets/{id}/tasks/{taskId}/files/{fileId}")
    public org.springframework.http.ResponseEntity<byte[]> taskFile(@PathVariable UUID id, @PathVariable UUID taskId,
            @PathVariable UUID fileId,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean inline) {
        var f = onboarding.taskFile(currentUserService.require(), id, taskId, fileId);
        return DocumentController.file(f.getFileName(), f.getContentType(), f.getData(), inline);
    }

    @GetMapping("/templates/{id}/files/{fileId}")
    public org.springframework.http.ResponseEntity<byte[]> templateFile(@PathVariable UUID id, @PathVariable UUID fileId,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean inline) {
        var f = onboarding.templateFile(currentUserService.require(), id, fileId);
        return DocumentController.file(f.getFileName(), f.getContentType(), f.getData(), inline);
    }

    @GetMapping("/approvals")
    public com.codewalnut.ats.dto.OnboardingDtos.ApprovalInbox approvals() {
        return onboarding.inbox(currentUserService.require());
    }

    @PostMapping("/approvals/approve-many")
    public com.codewalnut.ats.dto.OnboardingDtos.ApprovalInbox approveMany(
            @Valid @RequestBody com.codewalnut.ats.dto.OnboardingDtos.ApproveManyRequest request) {
        return onboarding.approveMany(currentUserService.require(), request.taskIds());
    }

    @PostMapping("/packets/{id}/tasks/{taskId}/approve")
    public TaskView approve(@PathVariable UUID id, @PathVariable UUID taskId) {
        return onboarding.approve(currentUserService.require(), id, taskId);
    }

    @PostMapping("/packets/{id}/tasks/{taskId}/send-back")
    public TaskView sendBack(@PathVariable UUID id, @PathVariable UUID taskId,
            @Valid @RequestBody com.codewalnut.ats.dto.OnboardingDtos.SendBackRequest request) {
        return onboarding.sendBack(currentUserService.require(), id, taskId, request.reason());
    }

    @PostMapping("/packets/{id}/tasks/{taskId}/undo-approval")
    public TaskView undoApproval(@PathVariable UUID id, @PathVariable UUID taskId) {
        return onboarding.undoApproval(currentUserService.require(), id, taskId);
    }

    @PostMapping("/packets/{id}/sign-off")
    public PacketView signOff(@PathVariable UUID id) {
        return onboarding.signOff(currentUserService.require(), id);
    }

    @PostMapping("/packets/{id}/tasks/draft")
    public com.codewalnut.ats.dto.OnboardingDtos.DraftResult draftTasks(@PathVariable UUID id,
            @Valid @RequestBody com.codewalnut.ats.dto.OnboardingDtos.DraftTasksRequest request) {
        return onboarding.draftTasks(currentUserService.require(), id, request.text());
    }

    @GetMapping("/packets/{id}/suggestions")
    public List<com.codewalnut.ats.dto.OnboardingDtos.Suggestion> suggestions(@PathVariable UUID id) {
        return onboarding.suggestions(currentUserService.require(), id);
    }

    /** Ticks or unticks one sub-task (ONB-27). */
    @PutMapping("/packets/{id}/tasks/{taskId}/subtasks/{subtaskId}")
    public TaskView tickSubtask(@PathVariable UUID id, @PathVariable UUID taskId, @PathVariable UUID subtaskId,
            @Valid @RequestBody com.codewalnut.ats.dto.OnboardingDtos.TickSubtaskRequest request) {
        return onboarding.tickSubtask(currentUserService.require(), id, taskId, subtaskId, request.done());
    }

    /** A readiness plan drafted from the client, project and tech stack (ONB-28); nothing is saved. */
    @PostMapping("/plan")
    public com.codewalnut.ats.dto.OnboardingDtos.PlanResult plan(
            @Valid @RequestBody com.codewalnut.ats.dto.OnboardingDtos.PlanRequest request) {
        return onboarding.plan(currentUserService.require(), request);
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
