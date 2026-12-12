package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.OnboardingCategory;
import com.codewalnut.ats.domain.OnboardingDoer;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.domain.OnboardingTask;
import com.codewalnut.ats.domain.OnboardingTaskStatus;
import com.codewalnut.ats.domain.OnboardingTemplate;
import com.codewalnut.ats.domain.OnboardingTemplateTask;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.dto.OnboardingDtos.AddTaskRequest;
import com.codewalnut.ats.dto.OnboardingDtos.AnswerView;
import com.codewalnut.ats.dto.OnboardingDtos.AssignTaskRequest;
import com.codewalnut.ats.dto.OnboardingDtos.CreatePacketRequest;
import com.codewalnut.ats.dto.OnboardingDtos.MyTask;
import com.codewalnut.ats.dto.OnboardingDtos.OfferedCandidate;
import com.codewalnut.ats.dto.OnboardingDtos.OnboardingOptions;
import com.codewalnut.ats.dto.OnboardingDtos.Option;
import com.codewalnut.ats.dto.OnboardingDtos.PacketSummary;
import com.codewalnut.ats.dto.OnboardingDtos.PacketView;
import com.codewalnut.ats.dto.OnboardingDtos.Person;
import com.codewalnut.ats.dto.OnboardingDtos.SaveTemplateRequest;
import com.codewalnut.ats.dto.OnboardingDtos.TaskAssignment;
import com.codewalnut.ats.dto.OnboardingDtos.TaskView;
import com.codewalnut.ats.dto.OnboardingDtos.TemplateSummary;
import com.codewalnut.ats.dto.OnboardingDtos.TemplateTaskInput;
import com.codewalnut.ats.dto.OnboardingDtos.TemplateTaskView;
import com.codewalnut.ats.dto.OnboardingDtos.TemplateView;
import com.codewalnut.ats.dto.OnboardingDtos.UpdatePacketRequest;
import com.codewalnut.ats.dto.OnboardingDtos.UpdateTaskRequest;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.repository.OnboardingTaskRepository;
import com.codewalnut.ats.repository.OnboardingTemplateRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Onboarding (docs/features/onboarding.md, ADR-0032): templates of tasks, packets created from them for each new
 * hire, and the tasks' assignment and progress. Coordinators (MANAGE_ONBOARDING) run templates and packets; task
 * owners (WORK_ONBOARDING_TASKS) see and work only the tasks assigned to them.
 */
@Service
@RequiredArgsConstructor
public class OnboardingService {

    /** ATS stages whose candidates are ready to onboard (ONB-04). */
    static final Set<Stage> READY_STAGES = Set.of(Stage.OFFER_SENT, Stage.JOINED);

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final OnboardingTemplateRepository templateRepository;
    private final OnboardingPacketRepository packetRepository;
    private final OnboardingTaskRepository taskRepository;
    private final AppUserRepository userRepository;
    private final ApplicationRepository applicationRepository;
    private final AccessPolicy accessPolicy;
    private final com.codewalnut.ats.security.Members members;
    private final AuditService auditService;
    private final CandidateDocumentRepository documentRepository;
    private final Clock clock = Clock.system(INDIA);

    // ------------------------------------------------------------------ options

    @Transactional(readOnly = true)
    public OnboardingOptions options(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        List<Person> assignees = members.activeUsers().stream()
                .filter(u -> accessPolicy.has(u, Capability.WORK_ONBOARDING_TASKS))
                .map(OnboardingService::person)
                .sorted(Comparator.comparing(p -> displayName(p).toLowerCase(java.util.Locale.ROOT)))
                .toList();
        List<Option> categories = Arrays.stream(OnboardingCategory.values())
                .map(c -> new Option(c.name(), c.label())).toList();
        List<Option> statuses = Arrays.stream(OnboardingTaskStatus.values())
                .map(s -> new Option(s.name(), s.label())).toList();
        return new OnboardingOptions(assignees, categories, statuses);
    }

    // ---------------------------------------------------------------- templates

    @Transactional(readOnly = true)
    public List<TemplateSummary> templates(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        return templateRepository.findAllByOrderByActiveDescNameAsc().stream()
                .map(t -> new TemplateSummary(t.getId(), t.getName(), t.getDescription(), t.isActive(),
                        t.getTasks().size(), t.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public TemplateView template(AppUser actor, UUID id) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        return templateView(findTemplate(id));
    }

    @Transactional
    public TemplateView createTemplate(AppUser actor, SaveTemplateRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingTemplate template = OnboardingTemplate.builder()
                .name(request.name().trim())
                .description(trimToNull(request.description()))
                .active(request.active() == null || request.active())
                .createdBy(actor.getEmail())
                .build();
        replaceTemplateTasks(template, request.tasks());
        templateRepository.saveAndFlush(template);
        auditService.record(actor, AuditAction.ONBOARDING_TEMPLATE_CREATED, "OnboardingTemplate", template.getId(),
                Map.of("name", template.getName(), "tasks", template.getTasks().size()));
        return templateView(template);
    }

    /** Replaces the template's name, description and whole task list. Packets already started keep their copy. */
    @Transactional
    public TemplateView updateTemplate(AppUser actor, UUID id, SaveTemplateRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingTemplate template = findTemplate(id);
        template.setName(request.name().trim());
        template.setDescription(trimToNull(request.description()));
        if (request.active() != null) {
            template.setActive(request.active());
        }
        template.getTasks().clear();
        templateRepository.saveAndFlush(template);
        replaceTemplateTasks(template, request.tasks());
        templateRepository.saveAndFlush(template);
        auditService.record(actor, AuditAction.ONBOARDING_TEMPLATE_UPDATED, "OnboardingTemplate", template.getId(),
                Map.of("name", template.getName(), "tasks", template.getTasks().size(), "active", template.isActive()));
        return templateView(template);
    }

    private void replaceTemplateTasks(OnboardingTemplate template, List<TemplateTaskInput> inputs) {
        if (inputs.isEmpty()) {
            throw new IllegalArgumentException("tasks: a template needs at least one task");
        }
        Set<UUID> assigneeIds = inputs.stream().map(TemplateTaskInput::defaultAssigneeId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        validateAssignees(assigneeIds);
        int position = 1;
        for (TemplateTaskInput input : inputs) {
            boolean newHire = Boolean.TRUE.equals(input.newHire());
            template.getTasks().add(OnboardingTemplateTask.builder()
                    .template(template)
                    .position(position++)
                    .title(input.title().trim())
                    .description(trimToNull(input.description()))
                    .category(input.category())
                    .defaultAssigneeId(newHire ? null : input.defaultAssigneeId())
                    .dueOffsetDays(input.dueOffsetDays())
                    .doneBy(newHire ? OnboardingDoer.NEW_HIRE : OnboardingDoer.STAFF)
                    .asksJson(newHire ? OnboardingAsks.write(OnboardingAsks.fromInputs(input.asks())) : null)
                    .build());
        }
    }

    private TemplateView templateView(OnboardingTemplate template) {
        Map<UUID, AppUser> people = users(template.getTasks().stream()
                .map(OnboardingTemplateTask::getDefaultAssigneeId).toList());
        List<TemplateTaskView> tasks = template.getTasks().stream()
                .map(t -> new TemplateTaskView(t.getId(), t.getPosition(), t.getTitle(), t.getDescription(),
                        t.getCategory().name(), t.getCategory().label(), person(people.get(t.getDefaultAssigneeId())),
                        t.getDueOffsetDays(), t.getDoneBy() == OnboardingDoer.NEW_HIRE,
                        OnboardingAsks.views(OnboardingAsks.parse(t.getAsksJson()))))
                .toList();
        return new TemplateView(template.getId(), template.getName(), template.getDescription(), template.isActive(),
                tasks);
    }

    private OnboardingTemplate findTemplate(UUID id) {
        return templateRepository.findById(id).orElseThrow(() -> new NotFoundException("Template not found"));
    }

    // ------------------------------------------------------------------ packets

    /** Candidates at Offer sent or Joined with no packet yet (ONB-04). */
    @Transactional(readOnly = true)
    public List<OfferedCandidate> readyToOnboard(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        List<Application> applications = applicationRepository.findByStageInOrderByUpdatedAtDesc(READY_STAGES);
        if (applications.isEmpty()) {
            return List.of();
        }
        Set<UUID> started = packetRepository.findByApplicationIdInAndStatusNot(
                        applications.stream().map(Application::getId).toList(), OnboardingPacketStatus.CANCELLED)
                .stream().map(OnboardingPacket::getApplicationId).collect(Collectors.toSet());
        return applications.stream()
                .filter(a -> !started.contains(a.getId()))
                .map(a -> new OfferedCandidate(a.getId(), a.getCandidate().getName(), a.getCandidate().getEmail(),
                        a.getJob().getTitle(), a.getJob().getClient() == null ? null : a.getJob().getClient().getName(),
                        a.getStage().name(), a.getStage().getLabel(), a.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PacketSummary> packets(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        List<OnboardingPacket> packets = packetRepository.findAllByOrderByCreatedAtDesc();
        Map<UUID, List<OnboardingTask>> tasks = taskRepository.findByPacketIdIn(
                        packets.stream().map(OnboardingPacket::getId).toList())
                .stream().collect(Collectors.groupingBy(OnboardingTask::getPacketId));
        Map<UUID, AppUser> creators = users(packets.stream().map(OnboardingPacket::getCreatedById).toList());
        return packets.stream()
                .map(p -> summary(p, tasks.getOrDefault(p.getId(), List.of()), creators))
                .toList();
    }

    @Transactional(readOnly = true)
    public PacketView packet(AppUser actor, UUID id) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        return packetView(findPacket(id));
    }

    /**
     * Starts a packet: the template's tasks are copied in (ONB-05), each with its default assignee unless the
     * creator chose someone else, and due dates worked out from the joining date.
     */
    @Transactional
    public PacketView createPacket(AppUser actor, CreatePacketRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingTemplate template = findTemplate(request.templateId());
        if (!template.isActive()) {
            throw new ConflictException("This template is archived; pick an active one");
        }
        String name = trimToNull(request.newHireName());
        String email = trimToNull(request.newHireEmail());
        String jobTitle = trimToNull(request.jobTitle());
        String clientName = trimToNull(request.clientName());
        if (request.applicationId() != null) {
            Application application = applicationRepository.findById(request.applicationId())
                    .orElseThrow(() -> new NotFoundException("Candidate not found"));
            if (packetRepository.existsByApplicationIdAndStatusNot(application.getId(), OnboardingPacketStatus.CANCELLED)) {
                throw new ConflictException(application.getCandidate().getName() + " already has an onboarding packet");
            }
            name = name != null ? name : application.getCandidate().getName();
            email = email != null ? email : application.getCandidate().getEmail();
            jobTitle = jobTitle != null ? jobTitle : application.getJob().getTitle();
            if (clientName == null && application.getJob().getClient() != null) {
                clientName = application.getJob().getClient().getName();
            }
        }
        if (name == null) {
            throw new IllegalArgumentException("newHireName: who is joining?");
        }

        Map<UUID, UUID> chosen = new HashMap<>();
        Set<UUID> templateTaskIds = template.getTasks().stream().map(OnboardingTemplateTask::getId)
                .collect(Collectors.toSet());
        for (TaskAssignment assignment : request.assignments() == null ? List.<TaskAssignment>of() : request.assignments()) {
            if (!templateTaskIds.contains(assignment.templateTaskId())) {
                throw new IllegalArgumentException("assignments: a task is not in this template");
            }
            chosen.put(assignment.templateTaskId(), assignment.assigneeId());
        }
        validateAssignees(chosen.values().stream().filter(Objects::nonNull).collect(Collectors.toSet()));

        OnboardingPacket packet = packetRepository.saveAndFlush(OnboardingPacket.builder()
                .templateId(template.getId())
                .templateName(template.getName())
                .applicationId(request.applicationId())
                .newHireName(name)
                .newHireEmail(email)
                .jobTitle(jobTitle)
                .clientName(clientName)
                .joiningDate(request.joiningDate())
                .createdById(actor.getId())
                .inviteStatus(OnboardingPacket.InviteStatus.PENDING) // ONB-17: emailed once there is an email
                .build());

        // A default assignee who has since lost the task-owner role is left unassigned rather than failing.
        Set<UUID> eligibleDefaults = eligible(template.getTasks().stream()
                .map(OnboardingTemplateTask::getDefaultAssigneeId).filter(Objects::nonNull).collect(Collectors.toSet()));
        List<OnboardingTask> tasks = new ArrayList<>();
        for (OnboardingTemplateTask source : template.getTasks()) {
            boolean newHire = source.getDoneBy() == OnboardingDoer.NEW_HIRE;
            UUID assignee = newHire ? null : chosen.containsKey(source.getId())
                    ? chosen.get(source.getId())
                    : source.getDefaultAssigneeId() != null && eligibleDefaults.contains(source.getDefaultAssigneeId())
                            ? source.getDefaultAssigneeId() : null;
            tasks.add(OnboardingTask.builder()
                    .packetId(packet.getId())
                    .position(source.getPosition())
                    .title(source.getTitle())
                    .description(source.getDescription())
                    .category(source.getCategory())
                    .assigneeId(assignee)
                    .dueDate(dueDate(request.joiningDate(), source.getDueOffsetDays()))
                    .doneBy(source.getDoneBy())
                    .asksJson(source.getAsksJson())
                    .build());
        }
        taskRepository.saveAllAndFlush(tasks);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("template", template.getName());
        details.put("tasks", tasks.size());
        details.put("assigned", tasks.stream().filter(t -> t.getAssigneeId() != null).count());
        details.put("forNewHire", tasks.stream().filter(t -> t.getDoneBy() == OnboardingDoer.NEW_HIRE).count());
        if (request.applicationId() != null) {
            details.put("applicationId", request.applicationId().toString());
        }
        auditService.record(actor, AuditAction.ONBOARDING_PACKET_CREATED, "OnboardingPacket", packet.getId(), details);
        return packetView(packet);
    }

    @Transactional
    public PacketView updatePacket(AppUser actor, UUID id, UpdatePacketRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = openPacket(id);
        LocalDate oldJoining = packet.getJoiningDate();
        String oldEmail = packet.getNewHireEmail();
        packet.setNewHireName(request.newHireName().trim());
        packet.setNewHireEmail(trimToNull(request.newHireEmail()));
        // ONB-17: a new or corrected email gets the invite automatically.
        if (packet.getNewHireEmail() != null && !packet.getNewHireEmail().equalsIgnoreCase(String.valueOf(oldEmail))) {
            packet.setInviteStatus(OnboardingPacket.InviteStatus.PENDING);
            packet.setInviteProblem(null);
        }
        packet.setJobTitle(trimToNull(request.jobTitle()));
        packet.setClientName(trimToNull(request.clientName()));
        packet.setJoiningDate(request.joiningDate());
        // Joining date moved: open tasks' due dates move by the same number of days.
        if (oldJoining != null && request.joiningDate() != null && !oldJoining.equals(request.joiningDate())) {
            long shift = request.joiningDate().toEpochDay() - oldJoining.toEpochDay();
            for (OnboardingTask task : taskRepository.findByPacketIdOrderByPositionAsc(packet.getId())) {
                if (task.getDueDate() != null && !task.getStatus().finished()) {
                    task.setDueDate(task.getDueDate().plusDays(shift));
                }
            }
        }
        packetRepository.saveAndFlush(packet);
        auditService.record(actor, AuditAction.ONBOARDING_PACKET_UPDATED, "OnboardingPacket", packet.getId(),
                Map.of("joiningDate", String.valueOf(packet.getJoiningDate())));
        return packetView(packet);
    }

    @Transactional
    public PacketView cancelPacket(AppUser actor, UUID id) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = findPacket(id);
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            return packetView(packet);
        }
        packet.setStatus(OnboardingPacketStatus.CANCELLED);
        packetRepository.saveAndFlush(packet);
        auditService.record(actor, AuditAction.ONBOARDING_PACKET_CANCELLED, "OnboardingPacket", packet.getId(), Map.of());
        return packetView(packet);
    }

    // -------------------------------------------------------------------- tasks

    /** A task the template didn't have, e.g. a client-specific step (ONB-06). */
    @Transactional
    public PacketView addTask(AppUser actor, UUID packetId, AddTaskRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = openPacket(packetId);
        boolean newHire = Boolean.TRUE.equals(request.newHire());
        if (request.assigneeId() != null && !newHire) {
            validateAssignees(Set.of(request.assigneeId()));
        }
        int position = taskRepository.findByPacketIdOrderByPositionAsc(packetId).stream()
                .mapToInt(OnboardingTask::getPosition).max().orElse(0) + 1;
        OnboardingTask task = taskRepository.saveAndFlush(OnboardingTask.builder()
                .packetId(packetId)
                .position(position)
                .title(request.title().trim())
                .description(trimToNull(request.description()))
                .category(request.category())
                .assigneeId(newHire ? null : request.assigneeId())
                .dueDate(request.dueDate())
                .doneBy(newHire ? OnboardingDoer.NEW_HIRE : OnboardingDoer.STAFF)
                .asksJson(newHire ? OnboardingAsks.write(OnboardingAsks.fromInputs(request.asks())) : null)
                .build());
        auditService.record(actor, AuditAction.ONBOARDING_TASK_ADDED, "OnboardingTask", task.getId(),
                Map.of("packetId", packetId.toString(), "title", task.getTitle()));
        refreshPacketStatus(packet);
        return packetView(packet);
    }

    /** Only coordinators assign or reassign (ONB-07). */
    @Transactional
    public PacketView assignTask(AppUser actor, UUID packetId, UUID taskId, AssignTaskRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = openPacket(packetId);
        OnboardingTask task = findTask(packetId, taskId);
        if (Boolean.TRUE.equals(request.newHire())) {
            if (task.getDoneBy() != OnboardingDoer.NEW_HIRE) {
                task.setDoneBy(OnboardingDoer.NEW_HIRE);
                task.setAssigneeId(null);
                taskRepository.saveAndFlush(task);
                auditService.record(actor, AuditAction.ONBOARDING_TASK_ASSIGNED, "OnboardingTask", task.getId(),
                        Map.of("packetId", packetId.toString(), "title", task.getTitle(), "to", "NEW_HIRE"));
            }
            return packetView(packet);
        }
        if (request.assigneeId() != null) {
            validateAssignees(Set.of(request.assigneeId()));
        }
        if (task.getDoneBy() == OnboardingDoer.NEW_HIRE) {
            task.setDoneBy(OnboardingDoer.STAFF);
            task.setAssigneeId(null);
        }
        if (!Objects.equals(task.getAssigneeId(), request.assigneeId())) {
            UUID from = task.getAssigneeId();
            task.setAssigneeId(request.assigneeId());
            taskRepository.saveAndFlush(task);
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("packetId", packetId.toString());
            details.put("title", task.getTitle());
            details.put("from", from == null ? null : from.toString());
            details.put("to", request.assigneeId() == null ? null : request.assigneeId().toString());
            auditService.record(actor, AuditAction.ONBOARDING_TASK_ASSIGNED, "OnboardingTask", task.getId(), details);
        }
        return packetView(packet);
    }

    /** Task owners update their own tasks' status and note; coordinators can update any task (ONB-08). */
    @Transactional
    public TaskView updateTask(AppUser actor, UUID packetId, UUID taskId, UpdateTaskRequest request) {
        OnboardingTask task = findTask(packetId, taskId);
        boolean manager = accessPolicy.has(actor, Capability.MANAGE_ONBOARDING);
        boolean assignee = actor.getId().equals(task.getAssigneeId())
                && accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS);
        if (!manager && !assignee) {
            accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
            throw new AccessDeniedException("Not your task");
        }
        boolean editsPlan = request.title() != null || request.description() != null || request.dueDate() != null
                || Boolean.TRUE.equals(request.clearDueDate());
        if (editsPlan && !manager) {
            accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        }
        OnboardingPacket packet = openPacket(packetId);

        if (request.status() != null && request.status() != task.getStatus()) {
            task.setStatus(request.status());
            if (request.status().finished()) {
                task.setCompletedById(actor.getId());
                task.setCompletedAt(Instant.now());
            } else {
                task.setCompletedById(null);
                task.setCompletedAt(null);
            }
        }
        if (request.note() != null) {
            task.setNote(trimToNull(request.note()));
        }
        if (request.title() != null) {
            if (!StringUtils.hasText(request.title())) {
                throw new IllegalArgumentException("title: a task needs a title");
            }
            task.setTitle(request.title().trim());
        }
        if (request.description() != null) {
            task.setDescription(trimToNull(request.description()));
        }
        if (Boolean.TRUE.equals(request.clearDueDate())) {
            task.setDueDate(null);
        } else if (request.dueDate() != null) {
            task.setDueDate(request.dueDate());
        }
        taskRepository.saveAndFlush(task);
        auditService.record(actor, AuditAction.ONBOARDING_TASK_UPDATED, "OnboardingTask", task.getId(),
                Map.of("packetId", packetId.toString(), "title", task.getTitle(), "status", task.getStatus().name()));
        refreshPacketStatus(packet);
        return taskView(task, users(Arrays.asList(task.getAssigneeId(), task.getCompletedById())),
                manager ? documents(List.of(task)) : null);
    }

    /** The tasks assigned to the signed-in person, in packets that are not cancelled (ONB-08). */
    @Transactional(readOnly = true)
    public List<MyTask> myTasks(AppUser actor) {
        accessPolicy.require(actor, Capability.WORK_ONBOARDING_TASKS);
        List<OnboardingTask> tasks = taskRepository.findByAssigneeIdOrderByDueDateAscPositionAsc(actor.getId());
        Map<UUID, OnboardingPacket> packets = packetRepository.findAllById(
                        tasks.stream().map(OnboardingTask::getPacketId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(OnboardingPacket::getId, p -> p));
        Map<UUID, AppUser> people = users(tasks.stream()
                .flatMap(t -> java.util.stream.Stream.of(t.getAssigneeId(), t.getCompletedById())).toList());
        // What the new hire shared for the same kind of work, e.g. payroll details for the payroll task (ONB-11).
        Map<UUID, List<OnboardingTask>> newHireTasks = taskRepository.findByPacketIdIn(packets.keySet()).stream()
                .filter(t -> t.getDoneBy() == OnboardingDoer.NEW_HIRE && t.getAnswersJson() != null)
                .collect(Collectors.groupingBy(OnboardingTask::getPacketId));
        Map<UUID, CandidateDocumentRepository.Info> docs = documents(
                newHireTasks.values().stream().flatMap(List::stream).toList());
        return tasks.stream()
                .filter(t -> packets.containsKey(t.getPacketId())
                        && packets.get(t.getPacketId()).getStatus() != OnboardingPacketStatus.CANCELLED)
                .sorted(Comparator.comparing((OnboardingTask t) -> t.getStatus().finished())
                        .thenComparing(OnboardingTask::getDueDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(t -> {
                    OnboardingPacket p = packets.get(t.getPacketId());
                    List<AnswerView> shared = newHireTasks.getOrDefault(p.getId(), List.of()).stream()
                            .filter(n -> n.getCategory() == t.getCategory())
                            .flatMap(n -> answerViews(n, docs).stream())
                            .toList();
                    return new MyTask(taskView(t, people, null), p.getId(), p.getNewHireName(), p.getJobTitle(),
                            p.getClientName(), p.getJoiningDate(), shared);
                })
                .toList();
    }

    /**
     * A file the new hire uploaded (ONB-11): for coordinators, and for the owner of a task in the same packet and
     * category (e.g. payroll for the bank proof). ID documents also need VIEW_ID_DOCUMENTS. Every view is audited.
     */
    @Transactional(readOnly = true)
    public com.codewalnut.ats.domain.CandidateDocument document(AppUser actor, UUID packetId, UUID documentId) {
        findPacket(packetId);
        List<OnboardingTask> tasks = taskRepository.findByPacketIdOrderByPositionAsc(packetId);
        OnboardingTask source = tasks.stream()
                .filter(t -> t.getDoneBy() == OnboardingDoer.NEW_HIRE)
                .filter(t -> OnboardingAsks.answers(t.getAnswersJson()).containsValue(documentId.toString()))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("File not found"));
        boolean manager = accessPolicy.has(actor, Capability.MANAGE_ONBOARDING);
        boolean related = accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS) && tasks.stream()
                .anyMatch(t -> actor.getId().equals(t.getAssigneeId()) && t.getCategory() == source.getCategory());
        if (!manager && !related) {
            accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        }
        com.codewalnut.ats.domain.CandidateDocument document = documentRepository.findById(documentId)
                .orElseThrow(() -> new NotFoundException("File not found"));
        if (document.getKind().isSensitive()) {
            accessPolicy.require(actor, Capability.VIEW_ID_DOCUMENTS);
        }
        auditService.record(actor, AuditAction.ONBOARDING_DOCUMENT_VIEWED, "OnboardingPacket", packetId,
                Map.of("documentId", documentId.toString(), "kind", document.getKind().name()));
        document.getData();
        return document;
    }

    // ------------------------------------------------------------------ helpers

    void refreshPacketStatus(OnboardingPacket packet) {
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            return;
        }
        List<OnboardingTask> tasks = taskRepository.findByPacketIdOrderByPositionAsc(packet.getId());
        boolean allDone = !tasks.isEmpty() && tasks.stream().allMatch(t -> t.getStatus().finished());
        if (allDone && packet.getStatus() == OnboardingPacketStatus.ACTIVE) {
            packet.setStatus(OnboardingPacketStatus.COMPLETED);
            packet.setCompletedAt(Instant.now());
            packetRepository.saveAndFlush(packet);
        } else if (!allDone && packet.getStatus() == OnboardingPacketStatus.COMPLETED) {
            packet.setStatus(OnboardingPacketStatus.ACTIVE);
            packet.setCompletedAt(null);
            packetRepository.saveAndFlush(packet);
        }
    }

    private PacketView packetView(OnboardingPacket packet) {
        List<OnboardingTask> tasks = taskRepository.findByPacketIdOrderByPositionAsc(packet.getId());
        List<UUID> ids = new ArrayList<>();
        ids.add(packet.getCreatedById());
        tasks.forEach(t -> {
            ids.add(t.getAssigneeId());
            ids.add(t.getCompletedById());
        });
        Map<UUID, AppUser> people = users(ids);
        Map<UUID, CandidateDocumentRepository.Info> docs = documents(tasks);
        return new PacketView(summary(packet, tasks, people), packet.getNewHireEmail(), packet.getApplicationId(),
                tasks.stream().map(t -> taskView(t, people, docs)).toList(), packet.getNewHireFirstSeenAt(),
                packet.getNewHireLastSeenAt(), inviteView(packet));
    }

    private static com.codewalnut.ats.dto.OnboardingDtos.InviteView inviteView(OnboardingPacket p) {
        return new com.codewalnut.ats.dto.OnboardingDtos.InviteView(
                p.getInviteStatus() == null ? null : p.getInviteStatus().name(), p.getInviteSentAt(), p.getInviteSentTo(),
                p.getInviteSentBy(), p.getInviteProblem());
    }

    private PacketSummary summary(OnboardingPacket p, List<OnboardingTask> tasks, Map<UUID, AppUser> people) {
        LocalDate today = LocalDate.now(clock);
        int done = (int) tasks.stream().filter(t -> t.getStatus().finished()).count();
        int unassigned = (int) tasks.stream().filter(t -> t.getAssigneeId() == null && !t.getStatus().finished()
                && t.getDoneBy() == OnboardingDoer.STAFF).count();
        int overdue = (int) tasks.stream().filter(t -> overdue(t, today)).count();
        return new PacketSummary(p.getId(), p.getNewHireName(), p.getJobTitle(), p.getClientName(), p.getJoiningDate(),
                p.getTemplateName(), p.getStatus().name(), p.getStatus().label(), done, tasks.size(), unassigned, overdue,
                person(people.get(p.getCreatedById())), p.getCreatedAt());
    }

    /** @param docs the new hire's uploaded files by id; null hides the new hire's answers */
    private TaskView taskView(OnboardingTask t, Map<UUID, AppUser> people,
            Map<UUID, CandidateDocumentRepository.Info> docs) {
        return new TaskView(t.getId(), t.getPosition(), t.getTitle(), t.getDescription(), t.getCategory().name(),
                t.getCategory().label(), person(people.get(t.getAssigneeId())), t.getDueDate(),
                overdue(t, LocalDate.now(clock)), t.getStatus().name(), t.getStatus().label(), t.getNote(),
                person(people.get(t.getCompletedById())), t.getCompletedAt(), t.getDoneBy() == OnboardingDoer.NEW_HIRE,
                OnboardingAsks.views(OnboardingAsks.parse(t.getAsksJson())),
                docs == null ? null : answerViews(t, docs));
    }

    /** The new hire's confirmed answers on a task, in the order the task asks for them. */
    static List<AnswerView> answerViews(OnboardingTask t, Map<UUID, CandidateDocumentRepository.Info> docs) {
        Map<String, String> answers = OnboardingAsks.answers(t.getAnswersJson());
        if (answers.isEmpty()) {
            return List.of();
        }
        List<AnswerView> result = new ArrayList<>();
        for (OnboardingAsks.Ask ask : OnboardingAsks.parse(t.getAsksJson())) {
            String value = answers.get(ask.key());
            if (!StringUtils.hasText(value)) {
                continue;
            }
            if (ask.type() == OnboardingAsks.Type.DOCUMENT) {
                UUID id = uuid(value);
                CandidateDocumentRepository.Info info = id == null ? null : docs.get(id);
                if (info != null) {
                    result.add(new AnswerView(ask.key(), ask.label(), ask.type().name(), info.getFileName(), id,
                            info.getKind().name()));
                }
            } else {
                result.add(new AnswerView(ask.key(), ask.label(), ask.type().name(), value, null, null));
            }
        }
        return result;
    }

    /** Metadata of the files the new hire uploaded for these tasks. */
    Map<UUID, CandidateDocumentRepository.Info> documents(Collection<OnboardingTask> tasks) {
        Set<UUID> ids = new HashSet<>();
        for (OnboardingTask t : tasks) {
            if (t.getDoneBy() != OnboardingDoer.NEW_HIRE || t.getAnswersJson() == null) {
                continue;
            }
            Map<String, String> answers = OnboardingAsks.answers(t.getAnswersJson());
            OnboardingAsks.parse(t.getAsksJson()).stream()
                    .filter(a -> a.type() == OnboardingAsks.Type.DOCUMENT)
                    .map(a -> uuid(answers.get(a.key())))
                    .filter(Objects::nonNull)
                    .forEach(ids::add);
        }
        Map<UUID, CandidateDocumentRepository.Info> result = new HashMap<>();
        if (!ids.isEmpty()) {
            documentRepository.findByIdIn(ids).forEach(d -> result.put(d.getId(), d));
        }
        return result;
    }

    static UUID uuid(String value) {
        try {
            return value == null ? null : UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean overdue(OnboardingTask t, LocalDate today) {
        return t.getDueDate() != null && !t.getStatus().finished() && t.getDueDate().isBefore(today);
    }

    private static LocalDate dueDate(LocalDate joining, Integer offset) {
        return joining == null || offset == null ? null : joining.plusDays(offset);
    }

    private OnboardingPacket findPacket(UUID id) {
        return packetRepository.findById(id).orElseThrow(() -> new NotFoundException("Onboarding packet not found"));
    }

    private OnboardingPacket openPacket(UUID id) {
        OnboardingPacket packet = findPacket(id);
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            throw new ConflictException("This packet is cancelled");
        }
        return packet;
    }

    private OnboardingTask findTask(UUID packetId, UUID taskId) {
        return taskRepository.findById(taskId)
                .filter(t -> t.getPacketId().equals(packetId))
                .orElseThrow(() -> new NotFoundException("Task not found"));
    }

    /** Only active staff who may work onboarding tasks can be assigned one. */
    private void validateAssignees(Set<UUID> ids) {
        if (ids.isEmpty()) {
            return;
        }
        if (eligible(ids).size() != ids.size()) {
            throw new IllegalArgumentException(
                    "assignee: tasks can only go to active staff of your company (not AI interview reviewers)");
        }
    }

    private Set<UUID> eligible(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Set.of();
        }
        Set<UUID> result = new HashSet<>();
        for (AppUser user : members.activeUsers()) {
            if (ids.contains(user.getId()) && accessPolicy.has(user, Capability.WORK_ONBOARDING_TASKS)) {
                result.add(user.getId());
            }
        }
        return result;
    }

    private Map<UUID, AppUser> users(Collection<UUID> ids) {
        Set<UUID> wanted = ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        // A HashMap, since lookups pass null for unassigned tasks (Map.of() would throw).
        Map<UUID, AppUser> result = new HashMap<>();
        if (!wanted.isEmpty()) {
            userRepository.findAllById(wanted).forEach(u -> result.put(u.getId(), u));
        }
        return result;
    }

    private static Person person(AppUser user) {
        return user == null ? null : new Person(user.getId(), user.getName(), user.getEmail());
    }

    private static String displayName(Person p) {
        return p.name() != null ? p.name() : p.email();
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
