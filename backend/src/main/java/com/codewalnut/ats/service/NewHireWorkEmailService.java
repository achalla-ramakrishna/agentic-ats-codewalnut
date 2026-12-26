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
        List<OnboardingTask> emailTasks = taskRepository.findByPacketIdOrderByPositionAsc(packetId).stream()
                .filter(OnboardingTask::isWorkEmail).toList();
        boolean manager = accessPolicy.has(actor, Capability.MANAGE_ONBOARDING);
        boolean owner = accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS)
                && emailTasks.stream().anyMatch(t -> actor.getId().equals(t.getAssigneeId()));
        if (!manager && !owner) {
            throw new AccessDeniedException("Only the owner of the company email task or onboarding coordinators");
        }
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            throw new IllegalArgumentException(OnboardingService.closed(packet));
        }
        String email = rawEmail.strip().toLowerCase(Locale.ROOT);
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
        if (workEmails.isNewHire(email) && !email.equalsIgnoreCase(String.valueOf(packet.getWorkEmail()))) {
            throw new ConflictException(email + " is already the company email of another new hire");
        }
        boolean changed = !email.equalsIgnoreCase(String.valueOf(packet.getWorkEmail()));
        String previous = packet.getWorkEmail();
        packet.setWorkEmail(email);
        packet.setWorkEmailSetAt(Instant.now());
        packet.setWorkEmailSetById(actor.getId());
        packetRepository.saveAndFlush(packet);

        // The company email task is done once the address is recorded.
        for (OnboardingTask task : emailTasks) {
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

        String notice = null;
        if (changed) {
            notice = tell(actor, packet, previous, appUrl);
        }
        // A task owner (e.g. IT) doesn't see the whole packet; coordinators get it back to refresh the page.
        return new Result(manager ? onboardingService.packet(actor, packetId) : null, email, notice);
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
