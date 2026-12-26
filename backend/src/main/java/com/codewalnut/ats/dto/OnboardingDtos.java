package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.OnboardingCategory;
import com.codewalnut.ats.domain.OnboardingTaskStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Onboarding (ONB): templates, packets and their tasks. Staff only. */
public final class OnboardingDtos {

    private OnboardingDtos() {}

    /** A staff member who can be assigned onboarding tasks. */
    public record Person(UUID id, String name, String email) {}

    public record Option(String id, String label) {}

    // ---- Templates (ONB-01, ONB-02)

    // ---- What a new-hire task asks for (ONB-11)

    public record AskView(String key, String label, String hint, String type, String documentKind,
            String documentLabel, boolean required) {}

    /** key is kept when editing an existing ask, so answers still match; leave it out for a new one. */
    public record AskInput(
            @Size(max = 60) String key,
            @NotBlank @Size(max = 120) String label,
            @Size(max = 300) String hint,
            com.codewalnut.ats.service.OnboardingAsks.Type type,
            com.codewalnut.ats.domain.DocumentKind documentKind,
            Boolean required) {}

    /** A confirmed answer; for a document, the file's name and id (value is then the file name). */
    public record AnswerView(String key, String label, String type, String value, UUID documentId, String documentKind) {}

    public record TemplateTaskView(UUID id, int position, String title, String description, String category,
            String categoryLabel, Person defaultAssignee, Integer dueOffsetDays, boolean newHire, List<AskView> asks,
            UUID typeId, String doneMeans, String approvalLevel, Person approver, List<FileView> files, String step,
            List<String> subtasks, boolean induction, List<TemplateSessionView> sessions, boolean workEmail) {}

    /** ONB-36: an induction session as the template sets it up: what it covers, and materials every new hire gets. */
    public record TemplateSessionView(String title, String description, List<FileView> files) {}

    public record TemplateSessionInput(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            @Size(max = 20) List<UUID> fileIds) {}

    public record TemplateSummary(UUID id, String name, String description, boolean active, int taskCount,
            Instant updatedAt) {}

    public record TemplateView(UUID id, String name, String description, boolean active, List<TemplateTaskView> tasks) {}

    public record TemplateTaskInput(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            OnboardingCategory category,
            UUID defaultAssigneeId,
            @Min(-365) @Max(365) Integer dueOffsetDays,
            Boolean newHire,
            @Size(max = 20) List<@Valid AskInput> asks,
            UUID typeId,
            @Size(max = 2000) String doneMeans,
            com.codewalnut.ats.domain.OnboardingApprovalLevel approvalLevel,
            UUID approverId,
            @Size(max = 20) List<UUID> fileIds,
            @Size(max = 60) String step,
            @Size(max = 20) List<@Size(max = 300) String> subtasks,
            Boolean induction,
            @Size(max = 20) List<@Valid TemplateSessionInput> sessions,
            Boolean workEmail) {

        /** Before the work-email task (ONB-37). */
        public TemplateTaskInput(String title, String description, OnboardingCategory category, UUID defaultAssigneeId,
                Integer dueOffsetDays, Boolean newHire, List<AskInput> asks, UUID typeId, String doneMeans,
                com.codewalnut.ats.domain.OnboardingApprovalLevel approvalLevel, UUID approverId, List<UUID> fileIds,
                String step, List<String> subtasks, Boolean induction, List<TemplateSessionInput> sessions) {
            this(title, description, category, defaultAssigneeId, dueOffsetDays, newHire, asks, typeId, doneMeans,
                    approvalLevel, approverId, fileIds, step, subtasks, induction, sessions, null);
        }

        /** Before template sessions had descriptions and materials (ONB-36). */
        public TemplateTaskInput(String title, String description, OnboardingCategory category, UUID defaultAssigneeId,
                Integer dueOffsetDays, Boolean newHire, List<AskInput> asks, UUID typeId, String doneMeans,
                com.codewalnut.ats.domain.OnboardingApprovalLevel approvalLevel, UUID approverId, List<UUID> fileIds,
                String step, List<String> subtasks, Boolean induction) {
            this(title, description, category, defaultAssigneeId, dueOffsetDays, newHire, asks, typeId, doneMeans,
                    approvalLevel, approverId, fileIds, step, subtasks, induction, null);
        }

        /** Before the Induction Program (ONB-29). */
        public TemplateTaskInput(String title, String description, OnboardingCategory category, UUID defaultAssigneeId,
                Integer dueOffsetDays, Boolean newHire, List<AskInput> asks, UUID typeId, String doneMeans,
                com.codewalnut.ats.domain.OnboardingApprovalLevel approvalLevel, UUID approverId, List<UUID> fileIds,
                String step, List<String> subtasks) {
            this(title, description, category, defaultAssigneeId, dueOffsetDays, newHire, asks, typeId, doneMeans,
                    approvalLevel, approverId, fileIds, step, subtasks, null);
        }

        /** The fields every template task had before types, files and approvals (ONB-18..20). */
        public TemplateTaskInput(String title, String description, OnboardingCategory category, UUID defaultAssigneeId,
                Integer dueOffsetDays, Boolean newHire, List<AskInput> asks) {
            this(title, description, category, defaultAssigneeId, dueOffsetDays, newHire, asks, null, null, null, null,
                    null, null, null);
        }

        /** Before steps and sub-tasks (ONB-26, ONB-27). */
        public TemplateTaskInput(String title, String description, OnboardingCategory category, UUID defaultAssigneeId,
                Integer dueOffsetDays, Boolean newHire, List<AskInput> asks, UUID typeId, String doneMeans,
                com.codewalnut.ats.domain.OnboardingApprovalLevel approvalLevel, UUID approverId, List<UUID> fileIds) {
            this(title, description, category, defaultAssigneeId, dueOffsetDays, newHire, asks, typeId, doneMeans,
                    approvalLevel, approverId, fileIds, null, null);
        }
    }

    public record SaveTemplateRequest(
            @NotBlank @Size(max = 200) String name,
            @Size(max = 4000) String description,
            Boolean active,
            @NotNull @Size(max = 100) List<@Valid TemplateTaskInput> tasks) {}

    /** Everything the onboarding screens need to pick from. */
    /** clients: the company's clients (from the ATS and earlier packets), to pick from when starting a packet. */
    public record OnboardingOptions(List<Person> assignees, List<Option> categories, List<Option> statuses,
            List<TypeView> types, List<Option> approvalLevels, List<String> clients, List<Person> mentors) {

        public OnboardingOptions(List<Person> assignees, List<Option> categories, List<Option> statuses,
                List<TypeView> types, List<Option> approvalLevels) {
            this(assignees, categories, statuses, types, approvalLevels, List.of(), List.of());
        }
    }

    // ---- Task types, files and approvals (ONB-18..ONB-24, ADR-0040)

    /** approver null = the company's admins approve. */
    public record TypeView(UUID id, String name, String kind, String kindLabel, String approvalLevel,
            String approvalLabel, Person approver, Person backupApprover, boolean active, int position) {}

    public record SaveTypeRequest(
            @NotBlank @Size(max = 80) String name,
            OnboardingCategory kind,
            com.codewalnut.ats.domain.OnboardingApprovalLevel approvalLevel,
            UUID approverId,
            UUID backupApproverId,
            Boolean active) {}

    /** kind: REFERENCE (from the template) or EVIDENCE (proof of the work). */
    public record FileView(UUID id, String name, String contentType, long size, String kind, String addedBy,
            Instant addedAt) {}

    public record CheckView(String check, boolean passed, String reason) {}

    /**
     * Where a task's approval stands. level: NONE, AI_CHECKED or HUMAN; approver null with adminsApprove = the
     * company's admins; canApprove = the person looking may approve it now.
     */
    public record ApprovalView(String level, String levelLabel, Person approver, Person backupApprover,
            boolean adminsApprove, Instant submittedAt, String verdict, boolean checkedByAi, List<CheckView> checks,
            Person approvedBy, boolean approvedByAi, Instant approvedAt, Instant undoUntil, String sentBackReason,
            Instant sentBackAt, boolean canApprove, boolean canUndo) {}

    /** The type, what "done" means, files and approval of a task. */
    public record TaskWork(UUID typeId, String typeName, String doneMeans, String approvalOverride,
            UUID approverOverrideId, List<FileView> files, ApprovalView approval) {}

    public record SendBackRequest(@NotBlank @Size(max = 1000) String reason) {}

    public record ApproveManyRequest(@NotNull @Size(min = 1, max = 100) List<UUID> taskIds) {}

    public record ApprovalItem(TaskView task, UUID packetId, String packetName, String newHireName, String clientName,
            LocalDate joiningDate, int waitingDays, boolean escalated) {}

    /** ✉️ Email owner (ONB-38): who was emailed, who wasn't and why; connectGoogle: Gmail isn't connected, nothing went. */
    public record OwnerEmailResult(List<String> sent, List<String> notSent, boolean connectGoogle) {}

    public record ApprovalInbox(List<ApprovalItem> waiting, List<ApprovalItem> approvedByAi, boolean superAdmin) {}

    /** The Day-1 readiness summary and sign-off (ONB-22). */
    public record Readiness(int total, int done, int notNeeded, int waiting, int open, int approvedByAi,
            int approvedByPeople, int sentBack, boolean ready, List<String> summary, Instant signedOffAt,
            Person signedOffBy, boolean canSignOff) {}

    public record DraftTasksRequest(@NotBlank @Size(max = 2000) String text) {}

    public record DraftTaskView(String title, String description, UUID typeId, UUID assigneeId, LocalDate dueDate,
            String doneMeans) {}

    public record DraftResult(List<DraftTaskView> tasks, boolean ai) {}

    /** A task that earlier packets for the same client had and this one doesn't (ONB-24). */
    public record Suggestion(String title, UUID typeId, String typeName, String description, String doneMeans,
            int seenIn, int ofPackets) {}

    // ---- A readiness plan built by the AI from the client, project and tech stack (ONB-28)

    /** What the plan is for; focus names the areas wanted (empty = all). */
    public record PlanRequest(
            @Size(max = 200) String clientName,
            @Size(max = 200) String project,
            @Size(max = 200) String role,
            @Size(max = 1000) String techStack,
            @Size(max = 2000) String clientSite,
            @Size(max = 2000) String notes,
            @Size(max = 12) List<@Size(max = 40) String> focus) {}

    /** One planned task; dueOffsetDays is relative to the joining date. Nothing is saved until HR keeps it. */
    public record PlanTaskView(String step, String title, String description, UUID typeId, String typeName,
            boolean newHire, Integer dueOffsetDays, String doneMeans, List<String> subtasks, boolean session,
            String replaces) {}

    /**
     * ONB-36: an induction session to add while starting a packet (from a readiness plan). A session with the same
     * title as one from the template gets this description; replaces names a template session it stands in for.
     */
    public record InductionSessionInput(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            @Size(max = 200) String replaces) {}

    public record PlanResult(List<PlanTaskView> tasks, boolean ai, List<String> usedKnowledge) {}

    // ---- Starting a packet (ONB-04, ONB-05)

    /** A candidate at Offer sent or Joined in the ATS with no packet yet. */
    public record OfferedCandidate(UUID applicationId, String name, String email, String jobTitle, String clientName,
            String stage, String stageLabel, Instant updatedAt) {}

    /** Who does one of the template's tasks in this packet; null assigneeId leaves it unassigned. */
    /**
     * Who does one of the template's tasks in this packet, and optionally who approves it and documents to add
     * (ONB-25). null assigneeId leaves it unassigned; null approverId keeps the template's or type's approver.
     */
    /** leaveOut true drops the template task from this packet, e.g. when a readiness plan replaces it (ONB-28). */
    public record TaskAssignment(@NotNull UUID templateTaskId, UUID assigneeId, UUID approverId,
            @Size(max = 20) List<UUID> fileIds, Boolean leaveOut) {

        public TaskAssignment(UUID templateTaskId, UUID assigneeId) {
            this(templateTaskId, assigneeId, null, null, null);
        }

        public TaskAssignment(UUID templateTaskId, UUID assigneeId, UUID approverId, List<UUID> fileIds) {
            this(templateTaskId, assigneeId, approverId, fileIds, null);
        }
    }

    public record CreatePacketRequest(
            @NotNull UUID templateId,
            UUID applicationId,
            @Size(max = 200) String newHireName,
            @Email @Size(max = 254) String newHireEmail,
            @Size(max = 200) String jobTitle,
            @Size(max = 200) String clientName,
            LocalDate joiningDate,
            @Size(max = 100) List<@Valid TaskAssignment> assignments,
            @Size(max = 250) String name,
            @Size(max = 5) List<UUID> addOnTemplateIds,
            @jakarta.validation.constraints.Pattern(regexp = "^[+0-9 ()-]{7,20}$",
                    message = "enter a mobile number with digits only, e.g. +91 98765 43210") String newHirePhone,
            @Size(max = 30) List<@Valid AddTaskRequest> extraTasks,
            UUID mentorId,
            @Size(max = 20) List<@Valid InductionSessionInput> inductionSessions) {

        public CreatePacketRequest(UUID templateId, UUID applicationId, String newHireName, String newHireEmail,
                String jobTitle, String clientName, LocalDate joiningDate, List<TaskAssignment> assignments) {
            this(templateId, applicationId, newHireName, newHireEmail, jobTitle, clientName, joiningDate, assignments,
                    null, null, null, null, null, null);
        }
    }

    public record UpdatePacketRequest(
            @NotBlank @Size(max = 200) String newHireName,
            @Email @Size(max = 254) String newHireEmail,
            @Size(max = 200) String jobTitle,
            @Size(max = 200) String clientName,
            LocalDate joiningDate,
            @jakarta.validation.constraints.Pattern(regexp = "^[+0-9 ()-]{7,20}$",
                    message = "enter a mobile number with digits only, e.g. +91 98765 43210") String newHirePhone) {

        public UpdatePacketRequest(String newHireName, String newHireEmail, String jobTitle, String clientName,
                LocalDate joiningDate) {
            this(newHireName, newHireEmail, jobTitle, clientName, joiningDate, null);
        }
    }

    // ---- Packets and tasks (ONB-06…ONB-09)

    /** answers is null when the viewer may not see what the new hire shared. */
    public record TaskView(UUID id, int position, String title, String description, String category,
            String categoryLabel, Person assignee, LocalDate dueDate, boolean overdue, String status,
            String statusLabel, String note, Person completedBy, Instant completedAt, boolean newHire,
            List<AskView> asks, List<AnswerView> answers, TaskWork work, String step, List<SubtaskView> subtasks,
            boolean induction, boolean workEmail, List<LinkView> links) {}

    /** ONB-40: a link or video for doing the task. video: YouTube, Loom, Vimeo, Drive or a video file. */
    public record LinkView(String label, String url, boolean video, String addedBy, Instant addedAt) {}

    public record LinkInput(@Size(max = 200) String label, @NotBlank @Size(max = 2000) String url) {}

    /** One item of a task's checklist (ONB-27). */
    public record SubtaskView(UUID id, String title, boolean done, String doneBy, Instant doneAt) {}

    public record TickSubtaskRequest(@NotNull Boolean done) {}

    public record PacketSummary(UUID id, String newHireName, String jobTitle, String clientName, LocalDate joiningDate,
            String templateName, String status, String statusLabel, int done, int total, int unassigned, int overdue,
            Person createdBy, Instant createdAt, String name) {}

    public record PacketView(PacketSummary summary, String newHireEmail, UUID applicationId, List<TaskView> tasks,
            Instant newHireFirstSeenAt, Instant newHireLastSeenAt, InviteView invite, Readiness readiness,
            String newHirePhone, Person mentor, WorkEmailView workEmail, MovedView moved) {}

    /** ONB-48: where the packet lives now; null while it is still worked on here. */
    public record MovedView(Instant at, String link) {}

    /** ONB-37: the company email, once set; the new hire signs in with it from then on. */
    public record WorkEmailView(String email, Instant setAt, String setBy) {}

    /** ONB-37: record the company email created for the new hire (by the email task's owner or a coordinator). */
    public record WorkEmailRequest(@jakarta.validation.constraints.NotBlank @Email @Size(max = 254) String email) {}

    /** ONB-17. status: null (older packet), PENDING, SENT or NOT_SENT (problem says why). */
    public record InviteView(String status, Instant sentAt, String sentTo, String sentBy, String problem) {}

    public record AddTaskRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            OnboardingCategory category,
            UUID assigneeId,
            LocalDate dueDate,
            Boolean newHire,
            @Size(max = 20) List<@Valid AskInput> asks,
            UUID typeId,
            @Size(max = 2000) String doneMeans,
            com.codewalnut.ats.domain.OnboardingApprovalLevel approvalLevel,
            UUID approverId,
            @Size(max = 20) List<UUID> fileIds,
            @Size(max = 60) String step,
            @Size(max = 20) List<@Size(max = 300) String> subtasks) {

        public AddTaskRequest(String title, String description, OnboardingCategory category, UUID assigneeId,
                LocalDate dueDate, Boolean newHire, List<AskInput> asks) {
            this(title, description, category, assigneeId, dueDate, newHire, asks, null, null, null, null, null, null,
                    null);
        }

        /** Before steps and sub-tasks (ONB-26, ONB-27). */
        public AddTaskRequest(String title, String description, OnboardingCategory category, UUID assigneeId,
                LocalDate dueDate, Boolean newHire, List<AskInput> asks, UUID typeId, String doneMeans,
                com.codewalnut.ats.domain.OnboardingApprovalLevel approvalLevel, UUID approverId, List<UUID> fileIds) {
            this(title, description, category, assigneeId, dueDate, newHire, asks, typeId, doneMeans, approvalLevel,
                    approverId, fileIds, null, null);
        }
    }

    /** assigneeId null = unassigned. */
    /** newHire true hands the task to the new hire (assigneeId ignored). */
    public record AssignTaskRequest(UUID assigneeId, Boolean newHire) {}

    /**
     * Any field left null stays as it is. Assignees may change status and note; the coordinator may also change
     * the title, description and due date (clearDueDate removes it).
     */
    public record UpdateTaskRequest(
            OnboardingTaskStatus status,
            @Size(max = 4000) String note,
            @Size(max = 200) String title,
            @Size(max = 4000) String description,
            LocalDate dueDate,
            Boolean clearDueDate,
            UUID typeId,
            @Size(max = 2000) String doneMeans,
            @Size(max = 60) String step,
            @Size(max = 20) List<@Size(max = 300) String> subtasks,
            @Size(max = 20) List<@jakarta.validation.Valid LinkInput> links) {

        public UpdateTaskRequest(OnboardingTaskStatus status, String note, String title, String description,
                LocalDate dueDate, Boolean clearDueDate) {
            this(status, note, title, description, dueDate, clearDueDate, null, null, null, null, null);
        }

        public UpdateTaskRequest(OnboardingTaskStatus status, String note, String title, String description,
                LocalDate dueDate, Boolean clearDueDate, UUID typeId, String doneMeans, String step, List<String> subtasks) {
            this(status, note, title, description, dueDate, clearDueDate, typeId, doneMeans, step, subtasks, null);
        }

        public UpdateTaskRequest(OnboardingTaskStatus status, String note, String title, String description,
                LocalDate dueDate, Boolean clearDueDate, UUID typeId, String doneMeans) {
            this(status, note, title, description, dueDate, clearDueDate, typeId, doneMeans, null, null, null);
        }
    }

    /** A task in "My onboarding tasks", with the hire it is for. */
    public record MyTask(TaskView task, UUID packetId, String newHireName, String jobTitle, String clientName,
            LocalDate joiningDate, List<AnswerView> fromNewHire, String workEmail) {}

    // ---- Handbook (ONB-16)

    public record ArticleView(UUID id, int position, String title, String body, String updatedBy, Instant updatedAt) {}

    public record SaveArticleRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 20000) String body,
            Integer position) {}
}
