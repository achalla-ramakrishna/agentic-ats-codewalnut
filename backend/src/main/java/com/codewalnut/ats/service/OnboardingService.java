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
import com.codewalnut.ats.dto.OnboardingDtos.ApprovalInbox;
import com.codewalnut.ats.dto.OnboardingDtos.ApprovalItem;
import com.codewalnut.ats.dto.OnboardingDtos.DraftResult;
import com.codewalnut.ats.dto.OnboardingDtos.DraftTaskView;
import com.codewalnut.ats.dto.OnboardingDtos.Suggestion;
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
import com.codewalnut.ats.dto.OnboardingDtos.TaskWork;
import com.codewalnut.ats.dto.OnboardingDtos.TemplateSummary;
import com.codewalnut.ats.dto.OnboardingDtos.TemplateSessionInput;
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
    private final OnboardingTypeService typeService;
    private final OnboardingApprovalService approvals;
    private final OnboardingFileService fileService;
    private final com.codewalnut.ats.client.OnboardingWorkAssistant workAssistant;
    private final com.codewalnut.ats.repository.OnboardingArticleRepository articleRepository;
    private final com.codewalnut.ats.repository.ClientRepository clientRepository;
    private final InductionService inductionService;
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
        List<Option> levels = Arrays.stream(com.codewalnut.ats.domain.OnboardingApprovalLevel.values())
                .map(l -> new Option(l.name(), l.label())).toList();
        // Clients to pick from: the ATS's clients and any named on earlier packets, one entry per name.
        java.util.TreeMap<String, String> clients = new java.util.TreeMap<>();
        clientRepository.findAllByOrderByNameAsc().forEach(c -> clients.putIfAbsent(
                c.getName().strip().toLowerCase(java.util.Locale.ROOT), c.getName().strip()));
        packetRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(OnboardingPacket::getClientName).filter(StringUtils::hasText)
                .forEach(n -> clients.putIfAbsent(n.strip().toLowerCase(java.util.Locale.ROOT), n.strip()));
        return new OnboardingOptions(assignees, categories, statuses, typeService.views(typeService.all()), levels,
                List.copyOf(clients.values()), inductionService.mentorChoices());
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
        replaceTemplateTasks(template, request.tasks(), List.of(), actor);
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
        List<OnboardingFiles.Ref> existingFiles = template.getTasks().stream()
                .flatMap(t -> java.util.stream.Stream.concat(OnboardingFiles.parse(t.getFilesJson()).stream(),
                        TemplateSessions.files(t.getSessionsJson()).stream())).toList();
        template.getTasks().clear();
        templateRepository.saveAndFlush(template);
        replaceTemplateTasks(template, request.tasks(), existingFiles, actor);
        templateRepository.saveAndFlush(template);
        auditService.record(actor, AuditAction.ONBOARDING_TEMPLATE_UPDATED, "OnboardingTemplate", template.getId(),
                Map.of("name", template.getName(), "tasks", template.getTasks().size(), "active", template.isActive()));
        return templateView(template);
    }

    /** The template's sessions; older templates have the session titles as a checklist. */
    private static List<TemplateSessions.Session> templateSessions(OnboardingTemplateTask source) {
        List<TemplateSessions.Session> sessions = TemplateSessions.parse(source.getSessionsJson());
        return sessions.isEmpty() ? OnboardingSteps.titles(source.getSubtasksJson()).stream()
                .map(t -> new TemplateSessions.Session(t, null, List.of())).toList() : sessions;
    }

    private static boolean induction(TemplateTaskInput input, boolean newHire) {
        return Boolean.TRUE.equals(input.induction()) && !newHire;
    }

    /** ONB-36: the induction task's sessions, with their descriptions and materials; titles only when none are sent. */
    private String sessionsJson(TemplateTaskInput input, AppUser actor, List<OnboardingFiles.Ref> existingFiles) {
        if (input.sessions() == null) {
            List<String> titles = input.subtasks() == null ? List.of() : input.subtasks();
            return TemplateSessions.write(titles.stream().filter(StringUtils::hasText)
                    .map(t -> new TemplateSessions.Session(t.strip(), null, List.of())).toList());
        }
        List<TemplateSessions.Session> sessions = new ArrayList<>();
        for (TemplateSessionInput s : input.sessions()) {
            sessions.add(new TemplateSessions.Session(s.title().strip(), trimToNull(s.description()),
                    fileService.refs(s.fileIds(), OnboardingFiles.Kind.REFERENCE, actor, existingFiles)));
        }
        return TemplateSessions.write(sessions);
    }

    /** The sessions a template's induction task sets up; older templates have titles only. */
    private static List<com.codewalnut.ats.dto.OnboardingDtos.TemplateSessionView> sessionViews(OnboardingTemplateTask t) {
        List<TemplateSessions.Session> sessions = TemplateSessions.parse(t.getSessionsJson());
        if (sessions.isEmpty()) {
            return OnboardingSteps.titles(t.getSubtasksJson()).stream()
                    .map(title -> new com.codewalnut.ats.dto.OnboardingDtos.TemplateSessionView(title, null, List.of()))
                    .toList();
        }
        return sessions.stream().map(s -> new com.codewalnut.ats.dto.OnboardingDtos.TemplateSessionView(s.title(),
                s.description(), OnboardingFileService.views(OnboardingFiles.write(s.files())))).toList();
    }

    private void replaceTemplateTasks(OnboardingTemplate template, List<TemplateTaskInput> inputs,
            List<OnboardingFiles.Ref> existingFiles, AppUser actor) {
        if (inputs.isEmpty()) {
            throw new IllegalArgumentException("tasks: a template needs at least one task");
        }
        Set<UUID> assigneeIds = inputs.stream().map(TemplateTaskInput::defaultAssigneeId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        validateAssignees(assigneeIds);
        validateApprovers(inputs.stream().map(TemplateTaskInput::approverId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        int position = 1;
        for (TemplateTaskInput input : inputs) {
            boolean newHire = Boolean.TRUE.equals(input.newHire());
            com.codewalnut.ats.domain.OnboardingTaskType type = typeService.resolve(input.typeId(), input.category());
            template.getTasks().add(OnboardingTemplateTask.builder()
                    .typeId(type.getId())
                    .doneMeans(trimToNull(input.doneMeans()))
                    .approvalLevel(input.approvalLevel())
                    .approverId(input.approverId())
                    .filesJson(OnboardingFiles.write(fileService.refs(input.fileIds(), OnboardingFiles.Kind.REFERENCE,
                            actor, existingFiles)))
                    .template(template)
                    .position(position++)
                    .step(OnboardingSteps.cleanStep(input.step()))
                    .subtasksJson(OnboardingSteps.writeTitles(induction(input, newHire) && input.sessions() != null
                            ? input.sessions().stream().map(TemplateSessionInput::title).toList() : input.subtasks()))
                    .sessionsJson(induction(input, newHire) ? sessionsJson(input, actor, existingFiles) : null)
                    .induction(induction(input, newHire))
                    .workEmail(!newHire && !induction(input, newHire) && Boolean.TRUE.equals(input.workEmail()))
                    .title(input.title().trim())
                    .description(trimToNull(input.description()))
                    .category(type.getKind())
                    .defaultAssigneeId(newHire ? null : input.defaultAssigneeId())
                    .dueOffsetDays(input.dueOffsetDays())
                    .doneBy(newHire ? OnboardingDoer.NEW_HIRE : OnboardingDoer.STAFF)
                    .asksJson(newHire ? OnboardingAsks.write(OnboardingAsks.fromInputs(input.asks())) : null)
                    .build());
        }
    }

    private TemplateView templateView(OnboardingTemplate template) {
        Map<UUID, AppUser> people = users(template.getTasks().stream()
                .flatMap(t -> java.util.stream.Stream.of(t.getDefaultAssigneeId(), t.getApproverId())).toList());
        Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> types = typeService.byId();
        List<TemplateTaskView> tasks = template.getTasks().stream()
                .map(t -> new TemplateTaskView(t.getId(), t.getPosition(), t.getTitle(), t.getDescription(),
                        t.getCategory().name(), typeLabel(t.getTypeId(), t.getCategory(), types),
                        person(people.get(t.getDefaultAssigneeId())),
                        t.getDueOffsetDays(), t.getDoneBy() == OnboardingDoer.NEW_HIRE,
                        OnboardingAsks.views(OnboardingAsks.parse(t.getAsksJson())), t.getTypeId(), t.getDoneMeans(),
                        t.getApprovalLevel() == null ? null : t.getApprovalLevel().name(),
                        person(people.get(t.getApproverId())), OnboardingFileService.views(t.getFilesJson()),
                        OnboardingSteps.stepOf(t.getStep(), t.getCategory()), OnboardingSteps.titles(t.getSubtasksJson()),
                        t.isInduction(), t.isInduction() ? sessionViews(t) : List.of(), t.isWorkEmail()))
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
        return packetView(findPacket(id), actor);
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
        inductionService.requireMentor(request.mentorId());
        String name = trimToNull(request.newHireName());
        String email = trimToNull(request.newHireEmail());
        String phone = trimToNull(request.newHirePhone());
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
            phone = phone != null ? phone : phoneOrNull(application.getCandidate().getPhone());
            jobTitle = jobTitle != null ? jobTitle : application.getJob().getTitle();
            if (clientName == null && application.getJob().getClient() != null) {
                clientName = application.getJob().getClient().getName();
            }
        }
        if (name == null) {
            throw new IllegalArgumentException("newHireName: who is joining?");
        }

        // ONB-23: add-on templates (e.g. a client's steps) are stacked after the main one; a task with the same
        // title as one already in the packet is not added twice.
        List<OnboardingTemplateTask> sources = new ArrayList<>(template.getTasks());
        List<String> addOnNames = new ArrayList<>();
        Set<String> titles = sources.stream().map(t -> titleKey(t.getTitle())).collect(Collectors.toSet());
        for (UUID addOnId : request.addOnTemplateIds() == null ? List.<UUID>of() : request.addOnTemplateIds()) {
            if (addOnId == null || addOnId.equals(template.getId())) {
                continue;
            }
            OnboardingTemplate addOn = findTemplate(addOnId);
            if (!addOn.isActive()) {
                throw new ConflictException("The template " + addOn.getName() + " is archived; pick an active one");
            }
            addOnNames.add(addOn.getName());
            for (OnboardingTemplateTask t : addOn.getTasks()) {
                if (titles.add(titleKey(t.getTitle()))) {
                    sources.add(t);
                }
            }
        }

        Map<UUID, UUID> chosen = new HashMap<>();
        Map<UUID, TaskAssignment> extras = new HashMap<>();
        Set<UUID> templateTaskIds = sources.stream().map(OnboardingTemplateTask::getId)
                .collect(Collectors.toSet());
        for (TaskAssignment assignment : request.assignments() == null ? List.<TaskAssignment>of() : request.assignments()) {
            if (!templateTaskIds.contains(assignment.templateTaskId())) {
                throw new IllegalArgumentException("assignments: a task is not in this template");
            }
            chosen.put(assignment.templateTaskId(), assignment.assigneeId());
            extras.put(assignment.templateTaskId(), assignment);
        }
        validateAssignees(chosen.values().stream().filter(Objects::nonNull).collect(Collectors.toSet()));
        validateApprovers(extras.values().stream().map(TaskAssignment::approverId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));

        OnboardingPacket packet = packetRepository.saveAndFlush(OnboardingPacket.builder()
                .templateId(template.getId())
                .templateName(addOnNames.isEmpty() ? template.getName()
                        : template.getName() + " + " + String.join(" + ", addOnNames))
                .name(packetName(request.name(), name, jobTitle, clientName))
                .applicationId(request.applicationId())
                .newHireName(name)
                .newHireEmail(email)
                .newHirePhone(phone)
                .mentorId(request.mentorId())
                .jobTitle(jobTitle)
                .clientName(clientName)
                .joiningDate(request.joiningDate())
                .createdById(actor.getId())
                .inviteStatus(OnboardingPacket.InviteStatus.PENDING) // ONB-17: emailed once there is an email
                .build());

        // A default assignee who has since lost the task-owner role is left unassigned rather than failing.
        Set<UUID> eligibleDefaults = eligible(sources.stream()
                .map(OnboardingTemplateTask::getDefaultAssigneeId).filter(Objects::nonNull).collect(Collectors.toSet()));
        List<OnboardingTask> tasks = new ArrayList<>();
        int position = 0;
        for (OnboardingTemplateTask source : sources) {
            if (extras.containsKey(source.getId()) && Boolean.TRUE.equals(extras.get(source.getId()).leaveOut())) {
                continue; // HR left it out of this packet
            }
            boolean newHire = source.getDoneBy() == OnboardingDoer.NEW_HIRE;
            UUID assignee = newHire ? null : chosen.containsKey(source.getId())
                    ? chosen.get(source.getId())
                    : source.getDefaultAssigneeId() != null && eligibleDefaults.contains(source.getDefaultAssigneeId())
                            ? source.getDefaultAssigneeId() : null;
            tasks.add(OnboardingTask.builder()
                    .packetId(packet.getId())
                    .position(++position)
                    .step(source.getStep())
                    .subtasksJson(source.isInduction() ? null
                            : OnboardingSteps.checklist(OnboardingSteps.titles(source.getSubtasksJson())))
                    .induction(source.isInduction())
                    .workEmail(source.isWorkEmail() && !newHire)
                    .title(source.getTitle())
                    .description(source.getDescription())
                    .category(source.getCategory())
                    .typeId(source.getTypeId())
                    .doneMeans(source.getDoneMeans())
                    .approvalLevel(source.getApprovalLevel())
                    .approverId(extras.containsKey(source.getId()) && extras.get(source.getId()).approverId() != null
                            ? extras.get(source.getId()).approverId() : source.getApproverId())
                    .filesJson(withFiles(OnboardingFiles.references(source.getFilesJson()),
                            extras.containsKey(source.getId()) ? extras.get(source.getId()).fileIds() : null, actor))
                    .assigneeId(assignee)
                    .dueDate(dueDate(request.joiningDate(), source.getDueOffsetDays()))
                    .doneBy(source.getDoneBy())
                    .asksJson(source.getAsksJson())
                    .build());
        }
        taskRepository.saveAllAndFlush(tasks);
        // ONB-29: the Induction Program's sessions, from the template's session names.
        for (OnboardingTask t : List.copyOf(tasks)) {
            if (t.isInduction()) {
                OnboardingTemplateTask source = sources.stream().filter(x -> x.isInduction()
                        && x.getTitle().equals(t.getTitle())).findFirst().orElse(null);
                inductionService.seedSessions(packet, t, source == null ? List.of() : templateSessions(source));
            }
        }
        // ONB-36: sessions from a readiness plan, into the induction (added when the template has none).
        if (request.inductionSessions() != null && !request.inductionSessions().isEmpty()) {
            OnboardingTask induction = tasks.stream().filter(OnboardingTask::isInduction).findFirst()
                    .orElseGet(() -> inductionService.newInductionTask(packet, tasks.size() + 1));
            inductionService.addPlanned(packet, induction, request.inductionSessions());
        }
        // ONB-25: tasks the template doesn't have, added while starting the packet.
        for (AddTaskRequest extra : request.extraTasks() == null ? List.<AddTaskRequest>of() : request.extraTasks()) {
            tasks.add(newTask(actor, packet.getId(), extra, ++position));
        }
        // ONB-26: extra tasks join their step, in the template's order of steps (even a step whose template tasks
        // were left out, e.g. replaced by a readiness plan); new steps come last.
        List<String> stepOrder = new ArrayList<>();
        sources.forEach(t -> addStep(stepOrder, OnboardingSteps.stepOf(t.getStep(), t.getCategory())));
        tasks.forEach(t -> addStep(stepOrder, OnboardingSteps.stepOf(t.getStep(), t.getCategory())));
        List<OnboardingTask> ordered = tasks.stream()
                .sorted(Comparator.comparingInt((OnboardingTask t) ->
                                stepOrder.indexOf(OnboardingSteps.stepOf(t.getStep(), t.getCategory())))
                        .thenComparingInt(OnboardingTask::getPosition))
                .toList();
        for (int i = 0; i < ordered.size(); i++) {
            ordered.get(i).setPosition(i + 1);
        }
        taskRepository.saveAllAndFlush(ordered);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("template", template.getName());
        if (!addOnNames.isEmpty()) {
            details.put("addOns", addOnNames);
        }
        details.put("tasks", tasks.size());
        details.put("assigned", tasks.stream().filter(t -> t.getAssigneeId() != null).count());
        details.put("forNewHire", tasks.stream().filter(t -> t.getDoneBy() == OnboardingDoer.NEW_HIRE).count());
        if (request.applicationId() != null) {
            details.put("applicationId", request.applicationId().toString());
        }
        auditService.record(actor, AuditAction.ONBOARDING_PACKET_CREATED, "OnboardingPacket", packet.getId(), details);
        return packetView(packet, actor);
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
        packet.setNewHirePhone(trimToNull(request.newHirePhone()));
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
        if (!java.util.Objects.equals(oldJoining, packet.getJoiningDate())) {
            inductionService.joiningMoved(packet); // ONB-29: unscheduled sessions are spread again
        }
        auditService.record(actor, AuditAction.ONBOARDING_PACKET_UPDATED, "OnboardingPacket", packet.getId(),
                Map.of("joiningDate", String.valueOf(packet.getJoiningDate())));
        return packetView(packet, actor);
    }

    @Transactional
    public PacketView cancelPacket(AppUser actor, UUID id) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = findPacket(id);
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            return packetView(packet, actor);
        }
        packet.setStatus(OnboardingPacketStatus.CANCELLED);
        packetRepository.saveAndFlush(packet);
        auditService.record(actor, AuditAction.ONBOARDING_PACKET_CANCELLED, "OnboardingPacket", packet.getId(), Map.of());
        return packetView(packet, actor);
    }

    // -------------------------------------------------------------------- tasks

    /** A task the template didn't have, e.g. a client-specific step (ONB-06). */
    @Transactional
    public PacketView addTask(AppUser actor, UUID packetId, AddTaskRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = openPacket(packetId);
        int position = taskRepository.findByPacketIdOrderByPositionAsc(packetId).stream()
                .mapToInt(OnboardingTask::getPosition).max().orElse(0) + 1;
        newTask(actor, packetId, request, position);
        refreshPacketStatus(packet);
        return packetView(packet, actor);
    }

    /** Saves one task a coordinator adds to a packet (ONB-06, ONB-25). */
    private OnboardingTask newTask(AppUser actor, UUID packetId, AddTaskRequest request, int position) {
        boolean newHire = Boolean.TRUE.equals(request.newHire());
        if (request.assigneeId() != null && !newHire) {
            validateAssignees(Set.of(request.assigneeId()));
        }
        if (request.approverId() != null) {
            validateApprovers(Set.of(request.approverId()));
        }
        com.codewalnut.ats.domain.OnboardingTaskType type = typeService.resolve(request.typeId(), request.category());
        OnboardingTask task = taskRepository.saveAndFlush(OnboardingTask.builder()
                .packetId(packetId)
                .position(position)
                .step(OnboardingSteps.cleanStep(request.step()))
                .subtasksJson(OnboardingSteps.checklist(request.subtasks()))
                .title(request.title().trim())
                .description(trimToNull(request.description()))
                .category(type.getKind())
                .typeId(type.getId())
                .doneMeans(trimToNull(request.doneMeans()))
                .approvalLevel(request.approvalLevel())
                .approverId(request.approverId())
                .filesJson(OnboardingFiles.write(fileService.refs(request.fileIds(), OnboardingFiles.Kind.REFERENCE,
                        actor, List.of())))
                .assigneeId(newHire ? null : request.assigneeId())
                .dueDate(request.dueDate())
                .doneBy(newHire ? OnboardingDoer.NEW_HIRE : OnboardingDoer.STAFF)
                .asksJson(newHire ? OnboardingAsks.write(OnboardingAsks.fromInputs(request.asks())) : null)
                .build());
        auditService.record(actor, AuditAction.ONBOARDING_TASK_ADDED, "OnboardingTask", task.getId(),
                Map.of("packetId", packetId.toString(), "title", task.getTitle()));
        return task;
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
            return packetView(packet, actor);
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
        return packetView(packet, actor);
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
                || Boolean.TRUE.equals(request.clearDueDate()) || request.typeId() != null
                || request.doneMeans() != null || request.step() != null || request.subtasks() != null;
        if (editsPlan && !manager) {
            accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        }
        OnboardingPacket packet = openPacket(packetId);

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
        if (request.typeId() != null) {
            com.codewalnut.ats.domain.OnboardingTaskType type = typeService.find(request.typeId());
            task.setTypeId(type.getId());
            task.setCategory(type.getKind());
        }
        if (request.doneMeans() != null) {
            task.setDoneMeans(trimToNull(request.doneMeans()));
        }
        if (request.step() != null) {
            task.setStep(OnboardingSteps.cleanStep(request.step()));
        }
        if (request.subtasks() != null) {
            task.setSubtasksJson(OnboardingSteps.retitle(task.getSubtasksJson(), request.subtasks()));
        }
        // After the note and plan, so the AI check sees them (ONB-20).
        OnboardingTaskStatus wanted = request.status() == OnboardingTaskStatus.WAITING_APPROVAL
                ? OnboardingTaskStatus.DONE : request.status();
        if (wanted == OnboardingTaskStatus.DONE && task.getStatus() != OnboardingTaskStatus.DONE) {
            if (task.getDoneBy() == OnboardingDoer.NEW_HIRE && !manager) {
                throw new AccessDeniedException("The new hire completes this task");
            }
            approvals.submit(task, packet, actor);
        } else if (wanted == OnboardingTaskStatus.NOT_NEEDED && task.getStatus() != wanted) {
            approvals.reopen(task, OnboardingTaskStatus.NOT_NEEDED);
            task.setCompletedById(actor.getId());
            task.setCompletedAt(Instant.now());
        } else if (wanted != null && wanted != task.getStatus() && !wanted.finished()) {
            approvals.reopen(task, wanted);
        }
        taskRepository.saveAndFlush(task);
        auditService.record(actor, AuditAction.ONBOARDING_TASK_UPDATED, "OnboardingTask", task.getId(),
                Map.of("packetId", packetId.toString(), "title", task.getTitle(), "status", task.getStatus().name()));
        refreshPacketStatus(packet);
        return taskView(task, actor, manager ? documents(List.of(task)) : null);
    }

    /**
     * Ticks or unticks one sub-task (ONB-27): the task's owner or a coordinator. Ticking starts the task; finishing
     * it stays a separate step, so the owner can add a note or proof first.
     */
    @Transactional
    public TaskView tickSubtask(AppUser actor, UUID packetId, UUID taskId, UUID subtaskId, boolean done) {
        OnboardingTask task = findTask(packetId, taskId);
        boolean manager = requireWorker(actor, task);
        openPacket(packetId);
        task.setSubtasksJson(OnboardingSteps.tick(task.getSubtasksJson(), subtaskId, done, displayName(person(actor))));
        if (task.getStatus() == OnboardingTaskStatus.TODO && OnboardingSteps.anyDone(task.getSubtasksJson())) {
            task.setStatus(OnboardingTaskStatus.IN_PROGRESS);
        }
        taskRepository.saveAndFlush(task);
        auditService.record(actor, AuditAction.ONBOARDING_TASK_UPDATED, "OnboardingTask", task.getId(),
                Map.of("packetId", packetId.toString(), "subtask", subtaskId.toString(), "done", done));
        return taskView(task, actor, manager ? documents(List.of(task)) : null);
    }

    /** One task as its owner or a coordinator sees it, e.g. after the company email switch finished it (ONB-37). */
    @Transactional(readOnly = true)
    public TaskView task(AppUser actor, UUID packetId, UUID taskId) {
        OnboardingTask task = findTask(packetId, taskId);
        boolean manager = requireWorker(actor, task);
        return taskView(task, actor, manager ? documents(List.of(task)) : null);
    }

    /** The tasks assigned to the signed-in person, in packets that are not cancelled (ONB-08). */
    @Transactional(readOnly = true)
    public List<MyTask> myTasks(AppUser actor) {
        accessPolicy.require(actor, Capability.WORK_ONBOARDING_TASKS);
        List<OnboardingTask> tasks = taskRepository.findByAssigneeIdOrderByDueDateAscPositionAsc(actor.getId());
        Map<UUID, OnboardingPacket> packets = packetRepository.findAllById(
                        tasks.stream().map(OnboardingTask::getPacketId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(OnboardingPacket::getId, p -> p));
        Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> types = typeService.byId();
        Map<UUID, AppUser> people = users(peopleIds(tasks, types));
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
                    return new MyTask(taskView(t, people, null, types, actor), p.getId(), p.getNewHireName(), p.getJobTitle(),
                            p.getClientName(), p.getJoiningDate(), shared,
                            !t.isWorkEmail() ? null : p.getWorkEmail() != null ? p.getWorkEmail() : p.getPendingWorkEmail(),
                            t.isWorkEmail() && p.getWorkEmail() != null);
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

    // ------------------------------------------------------------ files (ONB-19)

    /** Proof of the work, added by the task's owner or a coordinator while the task is not done. */
    @Transactional
    public TaskView attachEvidence(AppUser actor, UUID packetId, UUID taskId, List<UUID> fileIds) {
        OnboardingTask task = findTask(packetId, taskId);
        boolean manager = requireWorker(actor, task);
        openPacket(packetId);
        if (task.getStatus().finished()) {
            throw new ConflictException("This task is done; reopen it to add files");
        }
        List<OnboardingFiles.Ref> files = OnboardingFiles.parse(task.getFilesJson());
        for (OnboardingFiles.Ref ref : fileService.refs(fileIds, OnboardingFiles.Kind.EVIDENCE, actor, files)) {
            if (files.stream().noneMatch(f -> f.id().equals(ref.id()))) {
                files.add(ref);
            }
        }
        task.setFilesJson(OnboardingFiles.write(files));
        taskRepository.saveAndFlush(task);
        auditService.record(actor, AuditAction.ONBOARDING_TASK_UPDATED, "OnboardingTask", task.getId(),
                Map.of("packetId", packetId.toString(), "files", files.size()));
        return taskView(task, actor, manager ? documents(List.of(task)) : null);
    }

    /** Proof can be removed by whoever may add it; the template's files only by a coordinator. */
    @Transactional
    public TaskView removeFile(AppUser actor, UUID packetId, UUID taskId, UUID fileId) {
        OnboardingTask task = findTask(packetId, taskId);
        boolean manager = requireWorker(actor, task);
        openPacket(packetId);
        List<OnboardingFiles.Ref> files = OnboardingFiles.parse(task.getFilesJson());
        OnboardingFiles.Ref ref = files.stream().filter(f -> f.id().equals(fileId)).findFirst()
                .orElseThrow(() -> new NotFoundException("File not found"));
        if (ref.kind() == OnboardingFiles.Kind.REFERENCE && !manager) {
            throw new AccessDeniedException("Only a coordinator removes the template's files");
        }
        if (ref.kind() == OnboardingFiles.Kind.EVIDENCE && task.getStatus().finished()) {
            throw new ConflictException("This task is done; reopen it to change its files");
        }
        files.remove(ref);
        task.setFilesJson(OnboardingFiles.write(files));
        taskRepository.saveAndFlush(task);
        return taskView(task, actor, manager ? documents(List.of(task)) : null);
    }

    /** A file on a task: for coordinators, the task's owner and whoever may approve it. */
    @Transactional(readOnly = true)
    public com.codewalnut.ats.domain.OnboardingFile taskFile(AppUser actor, UUID packetId, UUID taskId, UUID fileId) {
        OnboardingTask task = findTask(packetId, taskId);
        boolean allowed = accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)
                || (actor.getId().equals(task.getAssigneeId())
                        && accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS))
                || approvals.mayApprove(actor, task, typeService.byId());
        if (!allowed) {
            accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        }
        if (!OnboardingFiles.contains(task.getFilesJson(), fileId)) {
            throw new NotFoundException("File not found");
        }
        return fileService.load(fileId);
    }

    @Transactional(readOnly = true)
    public com.codewalnut.ats.domain.OnboardingFile templateFile(AppUser actor, UUID templateId, UUID fileId) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        boolean found = findTemplate(templateId).getTasks().stream()
                .anyMatch(t -> OnboardingFiles.contains(t.getFilesJson(), fileId)
                        || TemplateSessions.files(t.getSessionsJson()).stream().anyMatch(f -> f.id().equals(fileId)));
        if (!found) {
            throw new NotFoundException("File not found");
        }
        return fileService.load(fileId);
    }

    /** @return true for a coordinator, false for the task's owner; otherwise access is denied */
    private boolean requireWorker(AppUser actor, OnboardingTask task) {
        if (accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)) {
            return true;
        }
        if (actor.getId().equals(task.getAssigneeId()) && accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS)) {
            return false;
        }
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        throw new AccessDeniedException("Not your task");
    }

    // -------------------------------------------------------- approvals (ONB-20..22)

    /**
     * What the signed-in person approves: tasks waiting for them, and tasks the AI approved in the last 24 hours
     * that they can still undo. Super admins see every company task, with those waiting too long flagged.
     */
    @Transactional(readOnly = true)
    public ApprovalInbox inbox(AppUser actor) {
        boolean superAdmin = accessPolicy.has(actor, Capability.SIGN_OFF_ONBOARDING);
        if (!superAdmin && !accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS)
                && !accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)) {
            accessPolicy.require(actor, Capability.WORK_ONBOARDING_TASKS);
        }
        Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> types = typeService.byId();
        List<OnboardingTask> waiting = taskRepository.findByStatusOrderBySubmittedAtAsc(OnboardingTaskStatus.WAITING_APPROVAL)
                .stream().filter(t -> approvals.mayApprove(actor, t, types)).toList();
        List<OnboardingTask> byAi = taskRepository.findByApprovedByAiTrueAndUndoUntilAfterOrderByApprovedAtDesc(Instant.now())
                .stream().filter(t -> t.getStatus() == OnboardingTaskStatus.DONE)
                .filter(t -> approvals.mayApprove(actor, t, types)).toList();
        List<OnboardingTask> all = new ArrayList<>(waiting);
        all.addAll(byAi);
        Map<UUID, OnboardingPacket> packets = packetRepository.findAllById(
                        all.stream().map(OnboardingTask::getPacketId).collect(Collectors.toSet()))
                .stream().filter(p -> p.getStatus() != OnboardingPacketStatus.CANCELLED)
                .collect(Collectors.toMap(OnboardingPacket::getId, p -> p));
        Map<UUID, AppUser> people = users(peopleIds(all, types));
        Map<UUID, CandidateDocumentRepository.Info> docs = documents(all);
        java.util.function.Function<OnboardingTask, ApprovalItem> item = t -> {
            OnboardingPacket p = packets.get(t.getPacketId());
            int days = OnboardingApprovalService.waitingDays(t.getSubmittedAt());
            return new ApprovalItem(taskView(t, people, docs, types, actor), p.getId(), p.getName(),
                    p.getNewHireName(), p.getClientName(), p.getJoiningDate(), days,
                    t.getStatus() == OnboardingTaskStatus.WAITING_APPROVAL
                            && days > OnboardingApprovalService.ESCALATE_AFTER_WORKING_DAYS);
        };
        return new ApprovalInbox(
                waiting.stream().filter(t -> packets.containsKey(t.getPacketId())).map(item).toList(),
                byAi.stream().filter(t -> packets.containsKey(t.getPacketId())).map(item).toList(),
                superAdmin);
    }

    @Transactional
    public TaskView approve(AppUser actor, UUID packetId, UUID taskId) {
        OnboardingPacket packet = openPacket(packetId);
        OnboardingTask task = findTask(packetId, taskId);
        approvals.approve(actor, task, typeService.byId());
        taskRepository.saveAndFlush(task);
        refreshPacketStatus(packet);
        return taskView(task, actor, documents(List.of(task)));
    }

    @Transactional
    public TaskView sendBack(AppUser actor, UUID packetId, UUID taskId, String reason) {
        OnboardingPacket packet = openPacket(packetId);
        OnboardingTask task = findTask(packetId, taskId);
        approvals.sendBack(actor, task, typeService.byId(), reason);
        taskRepository.saveAndFlush(task);
        refreshPacketStatus(packet);
        return taskView(task, actor, documents(List.of(task)));
    }

    @Transactional
    public TaskView undoApproval(AppUser actor, UUID packetId, UUID taskId) {
        OnboardingPacket packet = openPacket(packetId);
        OnboardingTask task = findTask(packetId, taskId);
        approvals.undo(actor, task, typeService.byId());
        taskRepository.saveAndFlush(task);
        refreshPacketStatus(packet);
        return taskView(task, actor, documents(List.of(task)));
    }

    /** "Approve all that passed": only tasks waiting for this person whose every AI check passed. */
    @Transactional
    public ApprovalInbox approveMany(AppUser actor, List<UUID> taskIds) {
        Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> types = typeService.byId();
        Set<UUID> touched = new HashSet<>();
        for (OnboardingTask task : taskRepository.findAllById(taskIds)) {
            OnboardingChecks.Result result = OnboardingChecks.parse(task.getCheckJson());
            if (task.getStatus() != OnboardingTaskStatus.WAITING_APPROVAL || result == null || !result.allPassed()
                    || !approvals.mayApprove(actor, task, types)) {
                continue;
            }
            approvals.approve(actor, task, types);
            taskRepository.save(task);
            touched.add(task.getPacketId());
        }
        taskRepository.flush();
        packetRepository.findAllById(touched).forEach(this::refreshPacketStatus);
        return inbox(actor);
    }

    /** The super admin's one Day-1 sign-off, once every task is done and approved (ONB-22). */
    @Transactional
    public PacketView signOff(AppUser actor, UUID packetId) {
        OnboardingPacket packet = findPacket(packetId);
        approvals.signOff(actor, packet, taskRepository.findByPacketIdOrderByPositionAsc(packetId));
        return packetView(packet, actor);
    }

    // ------------------------------------------------- AI help for coordinators (ONB-23, ONB-24)

    /** Tasks drafted from a sentence such as "Add Sabre VPN and the Sabre security course"; nothing is saved. */
    @Transactional(readOnly = true)
    public DraftResult draftTasks(AppUser actor, UUID packetId, String text) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = openPacket(packetId);
        List<com.codewalnut.ats.domain.OnboardingTaskType> types = typeService.all().stream()
                .filter(com.codewalnut.ats.domain.OnboardingTaskType::isActive).toList();
        List<AppUser> staff = members.activeUsers().stream()
                .filter(u -> accessPolicy.has(u, Capability.WORK_ONBOARDING_TASKS)).toList();
        String facts = "New hire: " + packet.getNewHireName()
                + (packet.getJobTitle() == null ? "" : "; role: " + packet.getJobTitle())
                + (packet.getClientName() == null ? "" : "; client: " + packet.getClientName())
                + (packet.getJoiningDate() == null ? "" : "; joins on " + packet.getJoiningDate());
        List<com.codewalnut.ats.client.OnboardingWorkAssistant.Draft> drafts = workAssistant.draft(text.strip(),
                types.stream().map(t -> new com.codewalnut.ats.client.OnboardingWorkAssistant.TypeOption(
                        t.getId().toString(), t.getName(), t.getKind().name())).toList(),
                staff.stream().map(u -> new com.codewalnut.ats.client.OnboardingWorkAssistant.PersonOption(
                        u.getId().toString(), StringUtils.hasText(u.getName()) ? u.getName() : u.getEmail())).toList(),
                facts);
        Set<UUID> typeIds = types.stream().map(com.codewalnut.ats.domain.OnboardingTaskType::getId)
                .collect(Collectors.toSet());
        Set<UUID> staffIds = staff.stream().map(AppUser::getId).collect(Collectors.toSet());
        List<DraftTaskView> views = drafts.stream().filter(d -> StringUtils.hasText(d.title())).limit(10).map(d -> {
            UUID typeId = uuid(d.typeId());
            UUID assignee = uuid(d.assigneeId());
            return new DraftTaskView(cut(d.title().strip(), 200), d.description() == null ? null : cut(d.description(), 4000),
                    typeIds.contains(typeId) ? typeId : null, staffIds.contains(assignee) ? assignee : null,
                    packet.getJoiningDate() == null || d.dueOffsetDays() == null ? null
                            : packet.getJoiningDate().plusDays(Math.max(-365, Math.min(365, d.dueOffsetDays()))),
                    d.doneMeans() == null ? null : cut(d.doneMeans(), 2000));
        }).toList();
        return new DraftResult(views, workAssistant.usesAi());
    }

    /**
     * Tasks that earlier packets for the same client had and this one doesn't, most common first: what the
     * company has learnt a client needs.
     */
    @Transactional(readOnly = true)
    public List<Suggestion> suggestions(AppUser actor, UUID packetId) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = findPacket(packetId);
        if (!StringUtils.hasText(packet.getClientName())) {
            return List.of();
        }
        String client = packet.getClientName().strip();
        List<OnboardingPacket> earlier = packetRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(p -> !p.getId().equals(packetId) && p.getStatus() != OnboardingPacketStatus.CANCELLED)
                .filter(p -> p.getClientName() != null && p.getClientName().strip().equalsIgnoreCase(client))
                .limit(50).toList();
        if (earlier.isEmpty()) {
            return List.of();
        }
        Set<String> have = taskRepository.findByPacketIdOrderByPositionAsc(packetId).stream()
                .map(t -> titleKey(t.getTitle())).collect(Collectors.toSet());
        Map<String, List<OnboardingTask>> seen = new LinkedHashMap<>();
        Map<String, Set<UUID>> inPackets = new HashMap<>();
        for (OnboardingTask t : taskRepository.findByPacketIdIn(earlier.stream().map(OnboardingPacket::getId).toList())) {
            String key = titleKey(t.getTitle());
            if (have.contains(key) || t.getStatus() == OnboardingTaskStatus.NOT_NEEDED) {
                continue;
            }
            seen.computeIfAbsent(key, k -> new ArrayList<>()).add(t);
            inPackets.computeIfAbsent(key, k -> new HashSet<>()).add(t.getPacketId());
        }
        Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> types = typeService.byId();
        return seen.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<String, List<OnboardingTask>> e) -> -inPackets.get(e.getKey()).size()))
                .limit(8)
                .map(e -> {
                    OnboardingTask t = e.getValue().get(0);
                    return new Suggestion(t.getTitle(), t.getTypeId(), typeLabel(t.getTypeId(), t.getCategory(), types),
                            t.getDescription(), t.getDoneMeans(), inPackets.get(e.getKey()).size(), earlier.size());
                })
                .toList();
    }

    /**
     * A readiness plan for a client and project (ONB-28): steps, tasks and sub-tasks drafted from the brief and from
     * what the company already knows (handbook articles, and the tasks earlier hires for the client had). Nothing is
     * saved; HR keeps what they want in a template or a packet. Falls back to the built-in plan if the AI fails.
     */
    @Transactional(readOnly = true)
    public com.codewalnut.ats.dto.OnboardingDtos.PlanResult plan(AppUser actor,
            com.codewalnut.ats.dto.OnboardingDtos.PlanRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        List<com.codewalnut.ats.domain.OnboardingTaskType> types = typeService.all().stream()
                .filter(com.codewalnut.ats.domain.OnboardingTaskType::isActive).toList();
        List<com.codewalnut.ats.client.OnboardingWorkAssistant.TypeOption> options = types.stream()
                .map(t -> new com.codewalnut.ats.client.OnboardingWorkAssistant.TypeOption(t.getId().toString(),
                        t.getName(), t.getKind().name()))
                .toList();
        List<String> focus = request.focus() == null ? List.of() : request.focus().stream()
                .map(f -> f.strip().toUpperCase(java.util.Locale.ROOT))
                .filter(com.codewalnut.ats.client.ReadinessLibrary.AREAS::contains).distinct().toList();
        var brief = new com.codewalnut.ats.client.OnboardingWorkAssistant.PlanBrief(trimToNull(request.clientName()),
                trimToNull(request.project()), trimToNull(request.role()), trimToNull(request.techStack()),
                trimToNull(request.clientSite()), trimToNull(request.notes()), focus);

        // What the company already knows about this client.
        List<String> knowledge = new ArrayList<>();
        List<String> used = new ArrayList<>();
        String client = brief.client() == null ? null : brief.client().toLowerCase(java.util.Locale.ROOT);
        String project = brief.project() == null ? null : brief.project().toLowerCase(java.util.Locale.ROOT);
        for (var article : articleRepository.findAllByOrderByPositionAscTitleAsc()) {
            String text = (article.getTitle() + "\n" + article.getBody()).toLowerCase(java.util.Locale.ROOT);
            boolean relevant = (client != null && text.contains(client)) || (project != null && text.contains(project));
            if (relevant && used.size() < 8) {
                knowledge.add("Article: " + article.getTitle() + "\n" + cut(article.getBody(), 1500));
                used.add("Handbook: " + article.getTitle());
            }
        }
        if (client != null) {
            List<UUID> earlier = packetRepository.findAllByOrderByCreatedAtDesc().stream()
                    .filter(p -> p.getStatus() != OnboardingPacketStatus.CANCELLED && p.getClientName() != null
                            && p.getClientName().strip().equalsIgnoreCase(brief.client()))
                    .limit(30).map(OnboardingPacket::getId).toList();
            if (!earlier.isEmpty()) {
                Set<String> titles = new java.util.LinkedHashSet<>();
                taskRepository.findByPacketIdIn(earlier).stream()
                        .filter(t -> t.getStatus() != OnboardingTaskStatus.NOT_NEEDED)
                        .forEach(t -> titles.add(t.getTitle()));
                knowledge.add("Tasks earlier " + brief.client() + " hires had: "
                        + String.join("; ", titles.stream().limit(40).toList()));
                used.add("Tasks from " + earlier.size() + " earlier " + brief.client() + " packet"
                        + (earlier.size() == 1 ? "" : "s"));
            }
        }

        List<com.codewalnut.ats.client.OnboardingWorkAssistant.PlannedTask> planned;
        boolean ai = workAssistant.usesAi();
        try {
            planned = workAssistant.plan(brief, options, knowledge);
        } catch (com.codewalnut.ats.client.CalendarException e) {
            planned = new com.codewalnut.ats.client.BuiltInOnboardingWorkAssistant().plan(brief, options, knowledge);
            ai = false;
        }
        Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> byId = types.stream()
                .collect(Collectors.toMap(com.codewalnut.ats.domain.OnboardingTaskType::getId, t -> t));
        List<com.codewalnut.ats.dto.OnboardingDtos.PlanTaskView> views = planned.stream().limit(25).map(p -> {
            UUID typeId = uuid(p.typeId());
            var type = typeId == null ? null : byId.get(typeId);
            return new com.codewalnut.ats.dto.OnboardingDtos.PlanTaskView(OnboardingSteps.cleanStep(p.step()),
                    cut(p.title(), 200), p.description() == null ? null : cut(p.description(), 4000),
                    type == null ? null : type.getId(), type == null ? null : type.getName(), p.newHire(),
                    p.dueOffsetDays(), p.newHire() || p.doneMeans() == null ? null : cut(p.doneMeans(), 2000),
                    p.subtasks() == null ? List.of() : p.subtasks().stream()
                            .limit(OnboardingSteps.MAX_SUBTASKS).map(x -> cut(x, OnboardingSteps.MAX_TITLE)).toList(),
                    p.newHire() && com.codewalnut.ats.client.ReadinessLibrary.INDUCTION
                            .equalsIgnoreCase(OnboardingSteps.cleanStep(p.step())),
                    com.codewalnut.ats.client.ReadinessLibrary.replaces(p.title()));
        }).toList();
        return new com.codewalnut.ats.dto.OnboardingDtos.PlanResult(views, ai, used);
    }

    /** The template's files plus documents the coordinator added for this hire. */
    private String withFiles(String referencesJson, List<UUID> fileIds, AppUser actor) {
        if (fileIds == null || fileIds.isEmpty()) {
            return referencesJson;
        }
        List<OnboardingFiles.Ref> files = OnboardingFiles.parse(referencesJson);
        for (OnboardingFiles.Ref ref : fileService.refs(fileIds, OnboardingFiles.Kind.REFERENCE, actor, files)) {
            if (files.stream().noneMatch(f -> f.id().equals(ref.id()))) {
                files.add(ref);
            }
        }
        return OnboardingFiles.write(files);
    }

    private static void addStep(List<String> order, String step) {
        if (!order.contains(step)) {
            order.add(step);
        }
    }

    /** A candidate's phone, if it fits the packet's rules; otherwise left for HR to type. */
    private static String phoneOrNull(String phone) {
        String p = trimToNull(phone);
        return p != null && p.matches("^[+0-9 ()-]{7,20}$") ? p : null;
    }

    private static String cut(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }

    // ------------------------------------------------------------------ helpers

    void refreshPacketStatus(OnboardingPacket packet) {
        approvals.refreshPacketStatus(packet);
    }

    private PacketView packetView(OnboardingPacket packet, AppUser viewer) {
        List<OnboardingTask> tasks = taskRepository.findByPacketIdOrderByPositionAsc(packet.getId());
        Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> types = typeService.byId();
        List<UUID> ids = peopleIds(tasks, types);
        ids.add(packet.getCreatedById());
        ids.add(packet.getSignedOffById());
        ids.add(packet.getMentorId());
        ids.add(packet.getWorkEmailSetById());
        Map<UUID, AppUser> people = users(ids);
        Map<UUID, CandidateDocumentRepository.Info> docs = documents(tasks);
        return new PacketView(summary(packet, tasks, people), packet.getNewHireEmail(), packet.getApplicationId(),
                tasks.stream().map(t -> taskView(t, people, docs, types, viewer)).toList(),
                packet.getNewHireFirstSeenAt(), packet.getNewHireLastSeenAt(), inviteView(packet),
                approvals.readiness(packet, tasks, viewer, people), packet.getNewHirePhone(),
                person(people.get(packet.getMentorId())),
                packet.getWorkEmail() == null && packet.getPendingWorkEmail() == null ? null
                        : new com.codewalnut.ats.dto.OnboardingDtos.WorkEmailView(
                                packet.getWorkEmail() != null ? packet.getWorkEmail() : packet.getPendingWorkEmail(),
                                packet.getWorkEmailSetAt(),
                                java.util.Optional.ofNullable(people.get(packet.getWorkEmailSetById()))
                                        .map(u -> u.getName() != null ? u.getName() : u.getEmail()).orElse(null),
                                packet.getWorkEmail() != null));
    }

    /** Everyone a list of task views names: assignees, who completed them, approvers. */
    private List<UUID> peopleIds(List<OnboardingTask> tasks, Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> types) {
        List<UUID> ids = new ArrayList<>();
        for (OnboardingTask t : tasks) {
            ids.add(t.getAssigneeId());
            ids.add(t.getCompletedById());
            ids.addAll(approvals.people(t, types));
        }
        return ids;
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
                person(people.get(p.getCreatedById())), p.getCreatedAt(), p.getName());
    }

    private TaskView taskView(OnboardingTask t, AppUser viewer, Map<UUID, CandidateDocumentRepository.Info> docs) {
        Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> types = typeService.byId();
        return taskView(t, users(peopleIds(List.of(t), types)), docs, types, viewer);
    }

    /** @param docs the new hire's uploaded files by id; null hides the new hire's answers */
    private TaskView taskView(OnboardingTask t, Map<UUID, AppUser> people,
            Map<UUID, CandidateDocumentRepository.Info> docs, Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> types,
            AppUser viewer) {
        com.codewalnut.ats.domain.OnboardingTaskType type = t.getTypeId() == null ? null : types.get(t.getTypeId());
        TaskWork work = new TaskWork(t.getTypeId(), type == null ? t.getCategory().label() : type.getName(),
                t.getDoneMeans(), t.getApprovalLevel() == null ? null : t.getApprovalLevel().name(), t.getApproverId(),
                OnboardingFileService.views(t.getFilesJson()), approvals.view(t, types, people, viewer));
        return new TaskView(t.getId(), t.getPosition(), t.getTitle(), t.getDescription(), t.getCategory().name(),
                work.typeName(), person(people.get(t.getAssigneeId())), t.getDueDate(),
                overdue(t, LocalDate.now(clock)), t.getStatus().name(), t.getStatus().label(), t.getNote(),
                person(people.get(t.getCompletedById())), t.getCompletedAt(), t.getDoneBy() == OnboardingDoer.NEW_HIRE,
                OnboardingAsks.views(OnboardingAsks.parse(t.getAsksJson())),
                docs == null ? null : answerViews(t, docs), work, OnboardingSteps.stepOf(t.getStep(), t.getCategory()),
                subtaskViews(t), t.isInduction(), t.isWorkEmail());
    }

    public static List<com.codewalnut.ats.dto.OnboardingDtos.SubtaskView> subtaskViews(OnboardingTask t) {
        return OnboardingSteps.parse(t.getSubtasksJson()).stream()
                .map(x -> new com.codewalnut.ats.dto.OnboardingDtos.SubtaskView(x.id(), x.title(), x.done(), x.doneBy(),
                        x.doneAt()))
                .toList();
    }

    private static String typeLabel(UUID typeId, OnboardingCategory category,
            Map<UUID, com.codewalnut.ats.domain.OnboardingTaskType> types) {
        com.codewalnut.ats.domain.OnboardingTaskType type = typeId == null ? null : types.get(typeId);
        return type == null ? category.label() : type.getName();
    }

    private static String titleKey(String title) {
        return title == null ? "" : title.strip().toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ");
    }

    /** "Priya Sharma · Java engineer · Sabre" unless a name was given. */
    private static String packetName(String given, String newHire, String jobTitle, String client) {
        String name = trimToNull(given);
        if (name != null) {
            return name.length() > 250 ? name.substring(0, 250) : name;
        }
        String joined = java.util.stream.Stream.of(newHire, jobTitle, client).filter(StringUtils::hasText)
                .collect(Collectors.joining(" · "));
        return joined.length() > 250 ? joined.substring(0, 250) : joined;
    }

    /** Approvers must be active staff of the company (not AI interview reviewers). */
    private void validateApprovers(Set<UUID> ids) {
        if (ids.isEmpty()) {
            return;
        }
        Set<UUID> staff = members.activeUsers().stream()
                .filter(u -> accessPolicy.has(u, Capability.WORK_ONBOARDING_TASKS)
                        || accessPolicy.has(u, Capability.MANAGE_ONBOARDING))
                .map(AppUser::getId).collect(Collectors.toSet());
        if (!staff.containsAll(ids)) {
            throw new IllegalArgumentException("approverId: approvers must be active staff of your company");
        }
    }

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
