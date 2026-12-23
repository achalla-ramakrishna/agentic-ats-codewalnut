package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.OnboardingDoer;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.domain.OnboardingTask;
import com.codewalnut.ats.dto.OnboardingDtos.OwnerEmailResult;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.repository.OnboardingTaskRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ✉️ Email owner (ONB-38): a coordinator emails a task's owner, from their own Gmail, what to do for the new hire
 * and a link to My onboarding tasks. On the whole packet, each owner gets one email with all their open tasks.
 */
@Service
@RequiredArgsConstructor
public class OnboardingOwnerEmailService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    private final OnboardingPacketRepository packetRepository;
    private final OnboardingTaskRepository taskRepository;
    private final AppUserRepository userRepository;
    private final MailClient mailClient;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    /** taskId: one task; null: every open task in the packet that has a staff owner. */
    @Transactional(readOnly = true)
    public OwnerEmailResult send(AppUser actor, UUID packetId, UUID taskId, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = packetRepository.findById(packetId).orElseThrow(() -> new NotFoundException("Packet not found"));
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            throw new IllegalArgumentException("This packet is cancelled");
        }
        List<OnboardingTask> tasks = taskRepository.findByPacketIdOrderByPositionAsc(packetId).stream()
                .filter(t -> taskId == null || t.getId().equals(taskId))
                .toList();
        if (taskId != null && tasks.isEmpty()) {
            throw new NotFoundException("Task not found");
        }
        if (taskId != null) {
            OnboardingTask t = tasks.get(0);
            if (t.getDoneBy() == OnboardingDoer.NEW_HIRE || t.getAssigneeId() == null) {
                throw new IllegalArgumentException("This task has no owner to email; choose who does it first");
            }
        }
        Map<UUID, List<OnboardingTask>> byOwner = new LinkedHashMap<>();
        for (OnboardingTask t : tasks) {
            if (t.getDoneBy() != OnboardingDoer.NEW_HIRE && t.getAssigneeId() != null && (taskId != null || !t.getStatus().finished())) {
                byOwner.computeIfAbsent(t.getAssigneeId(), k -> new ArrayList<>()).add(t);
            }
        }
        Map<UUID, AppUser> owners = new LinkedHashMap<>();
        userRepository.findAllById(byOwner.keySet()).forEach(u -> owners.put(u.getId(), u));
        List<String> sent = new ArrayList<>();
        List<String> notSent = new ArrayList<>();
        for (Map.Entry<UUID, List<OnboardingTask>> e : byOwner.entrySet()) {
            AppUser owner = owners.get(e.getKey());
            if (owner == null || !owner.isActive()) {
                notSent.add((owner == null ? "An owner" : name(owner)) + ": no longer an active user");
                continue;
            }
            try {
                mailClient.send(new MailClient.Email(owner.getEmail(), subject(packet, e.getValue()), body(actor, owner, packet, e.getValue(), baseUrl)));
                sent.add(name(owner));
                auditService.record(actor, AuditAction.ONBOARDING_OWNER_EMAILED, "OnboardingPacket", packet.getId(),
                        Map.of("to", owner.getEmail(), "tasks", e.getValue().size()));
            } catch (CalendarNotConnectedException ex) {
                return new OwnerEmailResult(sent, notSent, true);
            } catch (CalendarException ex) {
                notSent.add(name(owner) + ": " + ex.getMessage());
            }
        }
        return new OwnerEmailResult(sent, notSent, false);
    }

    private static String name(AppUser u) {
        return u.getName() == null || u.getName().isBlank() ? u.getEmail() : u.getName();
    }

    private static String subject(OnboardingPacket p, List<OnboardingTask> tasks) {
        return tasks.size() == 1
                ? "Onboarding task for " + p.getNewHireName() + ": " + tasks.get(0).getTitle()
                : tasks.size() + " onboarding tasks for " + p.getNewHireName();
    }

    static String body(AppUser actor, AppUser owner, OnboardingPacket p, List<OnboardingTask> tasks, String baseUrl) {
        String first = name(owner).strip().split("\\s+")[0];
        StringBuilder b = new StringBuilder("Hi ").append(first).append(",\n\n")
                .append("Please take care of ").append(tasks.size() == 1 ? "this onboarding task" : "these onboarding tasks")
                .append(" for ").append(p.getNewHireName());
        List<String> about = new ArrayList<>();
        if (p.getJobTitle() != null && !p.getJobTitle().isBlank()) {
            about.add(p.getJobTitle());
        }
        if (p.getClientName() != null && !p.getClientName().isBlank()) {
            about.add(p.getClientName());
        }
        if (!about.isEmpty()) {
            b.append(" (").append(String.join(", ", about)).append(')');
        }
        if (p.getJoiningDate() != null) {
            b.append(", joining on ").append(DAY.format(p.getJoiningDate()));
        }
        b.append(":\n\n");
        for (OnboardingTask t : tasks) {
            b.append("  • ").append(t.getTitle());
            if (t.getDueDate() != null) {
                b.append(" (due ").append(DAY.format(t.getDueDate())).append(')');
            }
            b.append('\n');
            if (t.getDescription() != null && !t.getDescription().isBlank()) {
                b.append("    ").append(t.getDescription().strip()).append('\n');
            }
        }
        // ONB-46: one task opens straight on that task; several open the list.
        b.append("\nOpen ").append(baseUrl).append("onboarding/my-tasks")
                .append(tasks.size() == 1 ? "?task=" + tasks.get(0).getId() : "").append(" to do ")
                .append(tasks.size() == 1 ? "it" : "them").append(": add notes, attach files or proof, and mark ")
                .append(tasks.size() == 1 ? "it" : "each").append(" done when finished. Sign in with Google as ")
                .append(owner.getEmail()).append('.');
        if (tasks.stream().anyMatch(OnboardingTask::isInduction)) {
            b.append(" For the induction program, ").append(baseUrl).append("onboarding/induction/").append(p.getId())
                    .append(" is where sessions are planned, with materials, quizzes and exercises.");
        }
        b.append("\n\nThanks,\n").append(name(actor));
        return b.toString();
    }
}
