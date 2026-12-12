package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.NewHireAssistant;
import com.codewalnut.ats.client.OnboardingWorkAssistant;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.OnboardingApprovalLevel;
import com.codewalnut.ats.domain.OnboardingDoer;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.domain.OnboardingTask;
import com.codewalnut.ats.domain.OnboardingTaskStatus;
import com.codewalnut.ats.domain.OnboardingTaskType;
import com.codewalnut.ats.dto.OnboardingDtos.ApprovalView;
import com.codewalnut.ats.dto.OnboardingDtos.CheckView;
import com.codewalnut.ats.dto.OnboardingDtos.Person;
import com.codewalnut.ats.dto.OnboardingDtos.Readiness;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.repository.OnboardingFileRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.repository.OnboardingTaskRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Approval of finished onboarding tasks (ONB-20..ONB-22, ADR-0040). When a task is marked done the AI checks it
 * against what "done" means; depending on the task's level it is then done, approved by the AI (a person can undo
 * that for 24 hours), or waits for a person. The person who did a task never approves it. Callers own the
 * transaction.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OnboardingApprovalService {

    static final Duration UNDO_WINDOW = Duration.ofHours(24);
    /** Waiting longer than this many working days goes to the super admin. */
    static final int ESCALATE_AFTER_WORKING_DAYS = 2;
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int MAX_FILES_CHECKED = 4;
    private static final long MAX_FILE_CHECKED = 5L * 1024 * 1024;

    private final OnboardingTaskRepository taskRepository;
    private final OnboardingPacketRepository packetRepository;
    private final OnboardingFileRepository fileRepository;
    private final CandidateDocumentRepository documentRepository;
    private final OnboardingTypeService typeService;
    private final OnboardingWorkAssistant assistant;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    // ------------------------------------------------------------------ rules

    public OnboardingApprovalLevel level(OnboardingTask task, Map<UUID, OnboardingTaskType> types) {
        if (task.getApprovalLevel() != null) {
            return task.getApprovalLevel();
        }
        OnboardingTaskType type = task.getTypeId() == null ? null : types.get(task.getTypeId());
        return type == null ? OnboardingApprovalLevel.NONE : type.getApprovalLevel();
    }

    /** The named approver; null = the company's admins. */
    public UUID approver(OnboardingTask task, Map<UUID, OnboardingTaskType> types) {
        if (task.getApproverId() != null) {
            return task.getApproverId();
        }
        OnboardingTaskType type = task.getTypeId() == null ? null : types.get(task.getTypeId());
        return type == null ? null : type.getApproverId();
    }

    public UUID backup(OnboardingTask task, Map<UUID, OnboardingTaskType> types) {
        OnboardingTaskType type = task.getTypeId() == null ? null : types.get(task.getTypeId());
        return type == null ? null : type.getBackupApproverId();
    }

    /** The approver, the backup or a super admin may approve; never the person who did the task. */
    public boolean mayApprove(AppUser viewer, OnboardingTask task, Map<UUID, OnboardingTaskType> types) {
        if (viewer == null || viewer.getId().equals(task.getCompletedById())) {
            return false;
        }
        return accessPolicy.has(viewer, Capability.SIGN_OFF_ONBOARDING)
                || viewer.getId().equals(approver(task, types)) || viewer.getId().equals(backup(task, types));
    }

    // ------------------------------------------------------------------ submit

    /**
     * Marks a task done by {@code actor} (null = the new hire) and decides what happens next. Re-checks a task
     * that was waiting or sent back.
     */
    public void submit(OnboardingTask task, OnboardingPacket packet, AppUser actor) {
        Map<UUID, OnboardingTaskType> types = typeService.byId();
        Instant now = Instant.now();
        task.setCompletedById(actor == null ? null : actor.getId());
        task.setCompletedAt(now);
        clearApproval(task);
        OnboardingApprovalLevel level = level(task, types);
        if (level == OnboardingApprovalLevel.NONE) {
            task.setStatus(OnboardingTaskStatus.DONE);
            task.setCheckJson(null);
            return;
        }
        OnboardingChecks.Result result = check(task, packet);
        task.setCheckJson(OnboardingChecks.write(result));
        task.setSubmittedAt(now);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("packetId", packet.getId().toString());
        details.put("level", level.name());
        details.put("checks", result.checks().size());
        details.put("passed", result.checks().stream().filter(OnboardingChecks.Check::passed).count());
        if (level == OnboardingApprovalLevel.AI_CHECKED && result.allPassed() && result.checkedAt() != null) {
            task.setStatus(OnboardingTaskStatus.DONE);
            task.setApprovedByAi(true);
            task.setApprovedAt(now);
            task.setUndoUntil(now.plus(UNDO_WINDOW));
            auditService.record(actor, AuditAction.ONBOARDING_TASK_AUTO_APPROVED, "OnboardingTask", task.getId(),
                    details);
        } else {
            task.setStatus(OnboardingTaskStatus.WAITING_APPROVAL);
            auditService.record(actor, AuditAction.ONBOARDING_TASK_SUBMITTED, "OnboardingTask", task.getId(), details);
        }
    }

    /** Back to work: the task is no longer done (answers removed, or reopened). */
    public void reopen(OnboardingTask task, OnboardingTaskStatus status) {
        task.setStatus(status);
        task.setCompletedAt(null);
        task.setCompletedById(null);
        clearApproval(task);
    }

    private static void clearApproval(OnboardingTask task) {
        task.setApprovedAt(null);
        task.setApprovedById(null);
        task.setApprovedByAi(false);
        task.setUndoUntil(null);
        task.setSubmittedAt(null);
    }

    /** Runs the AI check. If it can't run, the result has a failed line, so a person decides. */
    OnboardingChecks.Result check(OnboardingTask task, OnboardingPacket packet) {
        List<String> lines = OnboardingChecks.lines(task.getDoneMeans());
        if (lines.isEmpty()) {
            return new OnboardingChecks.Result(List.of(),
                    "Nothing is listed under what \"done\" means for this task, so there was nothing to check.", false,
                    Instant.now());
        }
        List<String> answers = new ArrayList<>();
        answers.add("New hire: " + packet.getNewHireName());
        List<NewHireAssistant.Upload> files = new ArrayList<>();
        Map<String, String> given = OnboardingAsks.answers(task.getAnswersJson());
        for (OnboardingAsks.Ask ask : OnboardingAsks.parse(task.getAsksJson())) {
            String value = given.get(ask.key());
            if (!StringUtils.hasText(value)) {
                continue;
            }
            if (ask.type() == OnboardingAsks.Type.DOCUMENT) {
                UUID id = OnboardingService.uuid(value);
                if (id != null && files.size() < MAX_FILES_CHECKED) {
                    documentRepository.findById(id).filter(d -> d.getSizeBytes() <= MAX_FILE_CHECKED).ifPresent(d -> {
                        files.add(new NewHireAssistant.Upload(d.getFileName(), d.getContentType(), d.getData()));
                        answers.add(ask.label() + ": uploaded " + d.getFileName());
                    });
                }
            } else {
                answers.add(ask.label() + ": " + value);
            }
        }
        for (OnboardingFiles.Ref ref : OnboardingFiles.parse(task.getFilesJson())) {
            if (ref.kind() == OnboardingFiles.Kind.EVIDENCE && files.size() < MAX_FILES_CHECKED
                    && ref.size() <= MAX_FILE_CHECKED) {
                fileRepository.findById(ref.id()).ifPresent(f ->
                        files.add(new NewHireAssistant.Upload(f.getFileName(), f.getContentType(), f.getData())));
            }
        }
        try {
            OnboardingWorkAssistant.CheckResult result = assistant.check(task.getTitle(), task.getDescription(), lines,
                    new OnboardingWorkAssistant.Evidence(task.getNote(), answers, files));
            return new OnboardingChecks.Result(result.checks().stream()
                    .map(c -> new OnboardingChecks.Check(c.check(), c.passed(), c.reason())).toList(),
                    result.verdict(), assistant.usesAi(), Instant.now());
        } catch (CalendarException e) {
            log.info("Onboarding check for task {} could not run: {}", task.getId(), e.getMessage());
            return new OnboardingChecks.Result(List.of(new OnboardingChecks.Check("The AI check", false,
                    e.getMessage())), "The AI check couldn't run, so a person needs to look.", false, null);
        }
    }

    // ------------------------------------------------------------------ decide

    public void approve(AppUser actor, OnboardingTask task, Map<UUID, OnboardingTaskType> types) {
        requireMay(actor, task, types);
        if (task.getStatus() != OnboardingTaskStatus.WAITING_APPROVAL) {
            throw new ConflictException("This task isn't waiting for approval");
        }
        task.setStatus(OnboardingTaskStatus.DONE);
        task.setApprovedById(actor.getId());
        task.setApprovedAt(Instant.now());
        task.setApprovedByAi(false);
        task.setUndoUntil(null);
        task.setSentBackReason(null);
        auditService.record(actor, AuditAction.ONBOARDING_TASK_APPROVED, "OnboardingTask", task.getId(),
                Map.of("packetId", task.getPacketId().toString()));
    }

    public void sendBack(AppUser actor, OnboardingTask task, Map<UUID, OnboardingTaskType> types, String reason) {
        requireMay(actor, task, types);
        boolean undoable = task.isApprovedByAi() && task.getUndoUntil() != null
                && task.getUndoUntil().isAfter(Instant.now());
        if (task.getStatus() != OnboardingTaskStatus.WAITING_APPROVAL && !undoable) {
            throw new ConflictException("Only a task waiting for approval, or approved by the AI in the last 24 hours, "
                    + "can be sent back");
        }
        reopen(task, OnboardingTaskStatus.IN_PROGRESS);
        task.setSentBackReason(reason.strip());
        task.setSentBackAt(Instant.now());
        auditService.record(actor, AuditAction.ONBOARDING_TASK_SENT_BACK, "OnboardingTask", task.getId(),
                Map.of("packetId", task.getPacketId().toString()));
    }

    /** Undoes an approval by the AI within 24 hours: the task waits for a person instead. */
    public void undo(AppUser actor, OnboardingTask task, Map<UUID, OnboardingTaskType> types) {
        requireMay(actor, task, types);
        if (!task.isApprovedByAi() || task.getUndoUntil() == null || task.getUndoUntil().isBefore(Instant.now())) {
            throw new ConflictException("Only an approval by the AI in the last 24 hours can be undone");
        }
        task.setStatus(OnboardingTaskStatus.WAITING_APPROVAL);
        task.setApprovedByAi(false);
        task.setApprovedAt(null);
        task.setUndoUntil(null);
        auditService.record(actor, AuditAction.ONBOARDING_APPROVAL_UNDONE, "OnboardingTask", task.getId(),
                Map.of("packetId", task.getPacketId().toString()));
    }

    private void requireMay(AppUser actor, OnboardingTask task, Map<UUID, OnboardingTaskType> types) {
        if (actor != null && actor.getId().equals(task.getCompletedById())) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "You did this task, so someone else approves it");
        }
        if (!mayApprove(actor, task, types)) {
            throw new org.springframework.security.access.AccessDeniedException("You don't approve this task");
        }
    }

    // ------------------------------------------------------------------ views

    public ApprovalView view(OnboardingTask t, Map<UUID, OnboardingTaskType> types, Map<UUID, AppUser> people,
            AppUser viewer) {
        OnboardingApprovalLevel level = level(t, types);
        UUID approver = approver(t, types);
        OnboardingChecks.Result result = OnboardingChecks.parse(t.getCheckJson());
        Instant now = Instant.now();
        boolean undoable = t.isApprovedByAi() && t.getUndoUntil() != null && t.getUndoUntil().isAfter(now);
        boolean may = mayApprove(viewer, t, types);
        return new ApprovalView(level.name(), level.label(), person(people.get(approver)),
                person(people.get(backup(t, types))), level != OnboardingApprovalLevel.NONE && approver == null,
                t.getSubmittedAt(), result == null ? null : result.verdict(), result != null && result.ai(),
                result == null ? List.of() : result.checks().stream()
                        .map(c -> new CheckView(c.check(), c.passed(), c.reason())).toList(),
                person(people.get(t.getApprovedById())), t.isApprovedByAi(), t.getApprovedAt(),
                undoable ? t.getUndoUntil() : null, t.getSentBackReason(), t.getSentBackAt(),
                may && t.getStatus() == OnboardingTaskStatus.WAITING_APPROVAL, may && undoable);
    }

    /** Ids of people an approval view names, to load with the rest. */
    public List<UUID> people(OnboardingTask t, Map<UUID, OnboardingTaskType> types) {
        List<UUID> ids = new ArrayList<>();
        ids.add(approver(t, types));
        ids.add(backup(t, types));
        ids.add(t.getApprovedById());
        return ids;
    }

    /** Working days (Mon to Fri) since the task went for approval. */
    public static int waitingDays(Instant since) {
        if (since == null) {
            return 0;
        }
        LocalDate day = since.atZone(INDIA).toLocalDate();
        LocalDate today = LocalDate.now(INDIA);
        int days = 0;
        while (day.isBefore(today)) {
            day = day.plusDays(1);
            if (day.getDayOfWeek() != DayOfWeek.SATURDAY && day.getDayOfWeek() != DayOfWeek.SUNDAY) {
                days++;
            }
        }
        return days;
    }

    // ------------------------------------------------------------------ Day 1

    public Readiness readiness(OnboardingPacket packet, List<OnboardingTask> tasks, AppUser viewer,
            Map<UUID, AppUser> people) {
        int done = 0, notNeeded = 0, waiting = 0, open = 0, byAi = 0, byPeople = 0, sentBack = 0;
        for (OnboardingTask t : tasks) {
            switch (t.getStatus()) {
                case DONE -> {
                    done++;
                    if (t.isApprovedByAi()) {
                        byAi++;
                    } else if (t.getApprovedById() != null) {
                        byPeople++;
                    }
                }
                case NOT_NEEDED -> notNeeded++;
                case WAITING_APPROVAL -> waiting++;
                default -> open++;
            }
            if (t.getSentBackAt() != null) {
                sentBack++;
            }
        }
        boolean ready = !tasks.isEmpty() && waiting == 0 && open == 0;
        List<String> summary = new ArrayList<>();
        summary.add(done + " of " + tasks.size() + " tasks done" + (notNeeded > 0 ? ", " + notNeeded + " not needed" : ""));
        if (byAi > 0) {
            summary.add(byAi + " approved on the AI's checks");
        }
        if (byPeople > 0) {
            summary.add(byPeople + " approved by a person");
        }
        if (sentBack > 0) {
            summary.add(sentBack + " sent back and redone");
        }
        if (waiting > 0) {
            summary.add(waiting + " waiting for approval");
        }
        if (open > 0) {
            summary.add(open + " still to do");
        }
        boolean canSignOff = ready && packet.getSignedOffAt() == null && packet.getStatus() != OnboardingPacketStatus.CANCELLED
                && viewer != null && accessPolicy.has(viewer, Capability.SIGN_OFF_ONBOARDING);
        return new Readiness(tasks.size(), done, notNeeded, waiting, open, byAi, byPeople, sentBack, ready, summary,
                packet.getSignedOffAt(), person(people.get(packet.getSignedOffById())), canSignOff);
    }

    public void signOff(AppUser actor, OnboardingPacket packet, List<OnboardingTask> tasks) {
        accessPolicy.require(actor, Capability.SIGN_OFF_ONBOARDING);
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            throw new ConflictException("This packet is cancelled");
        }
        if (packet.getSignedOffAt() != null) {
            throw new ConflictException("This packet is already signed off");
        }
        if (tasks.isEmpty() || !tasks.stream().allMatch(t -> t.getStatus().finished())) {
            throw new ConflictException("Every task must be done and approved before signing off Day 1");
        }
        packet.setSignedOffAt(Instant.now());
        packet.setSignedOffById(actor.getId());
        packetRepository.saveAndFlush(packet);
        auditService.record(actor, AuditAction.ONBOARDING_PACKET_SIGNED_OFF, "OnboardingPacket", packet.getId(),
                Map.of("tasks", tasks.size()));
    }

    /** Completes or reopens the packet from its tasks. */
    public void refreshPacketStatus(OnboardingPacket packet) {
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
            packet.setSignedOffAt(null);
            packet.setSignedOffById(null);
            packetRepository.saveAndFlush(packet);
        }
    }

    static boolean isNewHire(OnboardingTask t) {
        return t.getDoneBy() == OnboardingDoer.NEW_HIRE;
    }

    private static Person person(AppUser user) {
        return user == null ? null : new Person(user.getId(), user.getName(), user.getEmail());
    }
}
