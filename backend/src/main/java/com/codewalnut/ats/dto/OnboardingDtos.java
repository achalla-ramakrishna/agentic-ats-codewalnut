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
            String categoryLabel, Person defaultAssignee, Integer dueOffsetDays, boolean newHire, List<AskView> asks) {}

    public record TemplateSummary(UUID id, String name, String description, boolean active, int taskCount,
            Instant updatedAt) {}

    public record TemplateView(UUID id, String name, String description, boolean active, List<TemplateTaskView> tasks) {}

    public record TemplateTaskInput(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            @NotNull OnboardingCategory category,
            UUID defaultAssigneeId,
            @Min(-365) @Max(365) Integer dueOffsetDays,
            Boolean newHire,
            @Size(max = 20) List<@Valid AskInput> asks) {}

    public record SaveTemplateRequest(
            @NotBlank @Size(max = 200) String name,
            @Size(max = 4000) String description,
            Boolean active,
            @NotNull @Size(max = 100) List<@Valid TemplateTaskInput> tasks) {}

    /** Everything the onboarding screens need to pick from. */
    public record OnboardingOptions(List<Person> assignees, List<Option> categories, List<Option> statuses) {}

    // ---- Starting a packet (ONB-04, ONB-05)

    /** A candidate at Offer sent or Joined in the ATS with no packet yet. */
    public record OfferedCandidate(UUID applicationId, String name, String email, String jobTitle, String clientName,
            String stage, String stageLabel, Instant updatedAt) {}

    /** Who does one of the template's tasks in this packet; null assigneeId leaves it unassigned. */
    public record TaskAssignment(@NotNull UUID templateTaskId, UUID assigneeId) {}

    public record CreatePacketRequest(
            @NotNull UUID templateId,
            UUID applicationId,
            @Size(max = 200) String newHireName,
            @Email @Size(max = 254) String newHireEmail,
            @Size(max = 200) String jobTitle,
            @Size(max = 200) String clientName,
            LocalDate joiningDate,
            @Size(max = 100) List<@Valid TaskAssignment> assignments) {}

    public record UpdatePacketRequest(
            @NotBlank @Size(max = 200) String newHireName,
            @Email @Size(max = 254) String newHireEmail,
            @Size(max = 200) String jobTitle,
            @Size(max = 200) String clientName,
            LocalDate joiningDate) {}

    // ---- Packets and tasks (ONB-06…ONB-09)

    /** answers is null when the viewer may not see what the new hire shared. */
    public record TaskView(UUID id, int position, String title, String description, String category,
            String categoryLabel, Person assignee, LocalDate dueDate, boolean overdue, String status,
            String statusLabel, String note, Person completedBy, Instant completedAt, boolean newHire,
            List<AskView> asks, List<AnswerView> answers) {}

    public record PacketSummary(UUID id, String newHireName, String jobTitle, String clientName, LocalDate joiningDate,
            String templateName, String status, String statusLabel, int done, int total, int unassigned, int overdue,
            Person createdBy, Instant createdAt) {}

    public record PacketView(PacketSummary summary, String newHireEmail, UUID applicationId, List<TaskView> tasks,
            Instant newHireFirstSeenAt, Instant newHireLastSeenAt, InviteView invite) {}

    /** ONB-17. status: null (older packet), PENDING, SENT or NOT_SENT (problem says why). */
    public record InviteView(String status, Instant sentAt, String sentTo, String sentBy, String problem) {}

    public record AddTaskRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 4000) String description,
            @NotNull OnboardingCategory category,
            UUID assigneeId,
            LocalDate dueDate,
            Boolean newHire,
            @Size(max = 20) List<@Valid AskInput> asks) {}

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
            Boolean clearDueDate) {}

    /** A task in "My onboarding tasks", with the hire it is for. */
    public record MyTask(TaskView task, UUID packetId, String newHireName, String jobTitle, String clientName,
            LocalDate joiningDate, List<AnswerView> fromNewHire) {}

    // ---- Handbook (ONB-16)

    public record ArticleView(UUID id, int position, String title, String body, String updatedBy, Instant updatedAt) {}

    public record SaveArticleRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 20000) String body,
            Integer position) {}
}
