package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.domain.OnboardingTask;
import com.codewalnut.ats.domain.OnboardingTaskStatus;
import com.codewalnut.ats.dto.OnboardingDtos.PacketView;
import com.codewalnut.ats.service.ConflictException;
import com.codewalnut.ats.service.NotFoundException;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.CompanyRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.repository.OnboardingTaskRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ONB-37: records the company email created for a new hire. From then on they sign in to the portal with it, not
 * their personal email. The owner of the "create the company email" task records it, or anyone who runs onboarding.
 */
@Service
@RequiredArgsConstructor
public class NewHireWorkEmailService {

    private final OnboardingPacketRepository packetRepository;
    private final OnboardingTaskRepository taskRepository;
    private final AppUserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final AuthService authService;
    private final AccessPolicy accessPolicy;
    private final OnboardingApprovalService approvals;
    private final OnboardingService onboardingService;
    private final InductionReminderService messages;
    private final NewHireWorkEmail workEmails;
    private final AuditService auditService;

    public record Result(PacketView packet, String workEmail, String notice) {}

    @Transactional
    public Result set(AppUser actor, UUID packetId, String rawEmail, String appUrl) {
        OnboardingPacket packet = packetRepository.findById(packetId)
                .orElseThrow(() -> new NotFoundException("Packet not found"));
        List<OnboardingTask> emailTasks = emailTasks(packetId);
        boolean manager = accessPolicy.has(actor, Capability.MANAGE_ONBOARDING);
        boolean owner = accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS)
                && emailTasks.stream().anyMatch(t -> actor.getId().equals(t.getAssigneeId()));
        if (!manager && !owner) {
            throw new AccessDeniedException("Only the owner of the company email task or onboarding coordinators");
        }
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            throw new IllegalArgumentException("This packet is cancelled");
        }
        String email = rawEmail.strip().toLowerCase(Locale.ROOT);
        validate(packet, email);
        packet.setWorkEmailSetAt(Instant.now());
        packet.setWorkEmailSetById(actor.getId());

        String notice;
        // The switch waits until the email task's checklist is ticked (the account exists), unless the address is
        // being corrected after the switch.
        boolean waiting = packet.getWorkEmail() == null && emailTasks.stream()
                .anyMatch(t -> !t.getStatus().finished() && !OnboardingSteps.allDone(t.getSubtasksJson()));
        if (waiting) {
            packet.setPendingWorkEmail(email);
            packetRepository.saveAndFlush(packet);
            for (OnboardingTask task : emailTasks) {
                if (task.getStatus() == OnboardingTaskStatus.TODO) {
                    task.setStatus(OnboardingTaskStatus.IN_PROGRESS);
                    taskRepository.saveAndFlush(task);
                }
            }
            auditService.record(actor, AuditAction.ONBOARDING_WORK_EMAIL_SET, "OnboardingPacket", packet.getId(),
                    Map.of("changed", "waiting"));
            notice = "Saved " + email + ". " + InductionReminders.firstName(packet.getNewHireName())
                    + " switches to it when the checklist is ticked.";
        } else {
            notice = activate(actor, packet, email, appUrl);
        }
        // A task owner (e.g. IT) doesn't see the whole packet; coordinators get it back to refresh the page.
        return new Result(manager ? onboardingService.packet(actor, packetId) : null, email, notice);
    }

    /**
     * After a checklist tick on the email task: once everything is ticked and the address is in, the task is done
     * and the new hire switches. Returns what was sent, or null when nothing happened.
     */
    @Transactional
    public String afterTick(AppUser actor, UUID packetId, UUID taskId, String appUrl) {
        OnboardingTask task = taskRepository.findById(taskId).filter(t -> t.getPacketId().equals(packetId))
                .orElse(null);
        if (task == null || !task.isWorkEmail() || !OnboardingSteps.allDone(task.getSubtasksJson())) {
            return null;
        }
        OnboardingPacket packet = packetRepository.findById(packetId).orElseThrow();
        return packet.getPendingWorkEmail() == null ? null
                : activate(actor, packet, packet.getPendingWorkEmail(), appUrl);
    }

    /**
     * Before the email task is marked done: the address must be in and the checklist ticked. If the address is
     * waiting, this finishes the task and switches the new hire.
     */
    @Transactional
    public void beforeDone(AppUser actor, UUID packetId, UUID taskId, String appUrl) {
        OnboardingTask task = taskRepository.findById(taskId).filter(t -> t.getPacketId().equals(packetId))
                .orElse(null);
        if (task == null || !task.isWorkEmail() || task.getStatus().finished()) {
            return;
        }
        OnboardingPacket packet = packetRepository.findById(packetId).orElseThrow();
        if (packet.getWorkEmail() == null && packet.getPendingWorkEmail() == null) {
            throw new IllegalArgumentException("Add the new hire's company email first");
        }
        if (!OnboardingSteps.allDone(task.getSubtasksJson())) {
            throw new IllegalArgumentException("Tick everything on the checklist first");
        }
        if (packet.getPendingWorkEmail() != null) {
            activate(actor, packet, packet.getPendingWorkEmail(), appUrl);
        }
    }

    private List<OnboardingTask> emailTasks(UUID packetId) {
        return taskRepository.findByPacketIdOrderByPositionAsc(packetId).stream()
                .filter(OnboardingTask::isWorkEmail).toList();
    }

    private void validate(OnboardingPacket packet, String email) {
        if (!authService.isStaffDomain(email)) {
            throw new IllegalArgumentException("email: use the company email address, on the company's own domain");
        }
        if (packet.getNewHireEmail() != null && packet.getNewHireEmail().strip().equalsIgnoreCase(email)) {
            throw new IllegalArgumentException("email: this is the new hire's personal email");
        }
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("Someone on the team already uses " + email
                    + "; a new hire's company email must be new");
        }
        boolean taken = (workEmails.isNewHire(email) && !email.equalsIgnoreCase(String.valueOf(packet.getWorkEmail())))
                || packetRepository.findByPendingWorkEmailIgnoreCaseAndStatusNot(email, OnboardingPacketStatus.CANCELLED)
                        .stream().anyMatch(p -> !p.getId().equals(packet.getId()));
        if (taken) {
            throw new ConflictException(email + " is already the company email of another new hire");
        }
    }

    /** The switch: the new hire signs in with the company email from now on; the email task is done; they are told. */
    private String activate(AppUser actor, OnboardingPacket packet, String email, String appUrl) {
        boolean changed = !email.equalsIgnoreCase(String.valueOf(packet.getWorkEmail()));
        String previous = packet.getWorkEmail();
        packet.setWorkEmail(email);
        packet.setPendingWorkEmail(null);
        packetRepository.saveAndFlush(packet);
        for (OnboardingTask task : emailTasks(packet.getId())) {
            if (!task.getStatus().finished() && task.getStatus() != OnboardingTaskStatus.WAITING_APPROVAL) {
                if (task.getNote() == null) {
                    task.setNote("Company email: " + email);
                }
                approvals.submit(task, packet, actor);
                taskRepository.saveAndFlush(task);
            }
        }
        onboardingService.refreshPacketStatus(packet);
        auditService.record(actor, AuditAction.ONBOARDING_WORK_EMAIL_SET, "OnboardingPacket", packet.getId(),
                Map.of("changed", previous == null ? "first" : "changed"));
        return changed ? tell(actor, packet, previous, appUrl) : null;
    }

    /** Tells the new hire, at the email they used until now, that they sign in with the company email from now on. */
    private String tell(AppUser actor, OnboardingPacket packet, String previous, String appUrl) {
        String to = previous != null ? previous : packet.getNewHireEmail();
        String first = InductionReminders.firstName(packet.getNewHireName());
        String company = companyRepository.findById(packet.getCompanyId()).map(c -> c.getName()).orElse("the company");
        String email = packet.getWorkEmail();
        String body = "Hi " + first + ",\n\n"
                + "Your " + company + " email is ready: " + email + "\n\n"
                + "From now on, sign in to your onboarding portal with it, using Google: " + appUrl + "welcome\n"
                + (previous == null ? "Your personal email no longer opens the portal." : previous
                        + " no longer opens the portal.")
                + " Everything you've done so far is still there.\n\n"
                + (actor.getName() != null ? actor.getName() : actor.getEmail()) + "\n" + company;
        String note = messages.tellNewHireAt(actor, packet, to, "Your " + company + " email is ready", body,
                "Your " + company + " email is ready: " + email + ". Sign in to your onboarding portal with it from now on: "
                        + appUrl + "welcome");
        return "Company email: " + note;
    }
}
