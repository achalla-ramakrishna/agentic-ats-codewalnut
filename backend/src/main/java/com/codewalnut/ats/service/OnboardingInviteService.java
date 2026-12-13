package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.OnboardingDoer;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacket.InviteStatus;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.domain.OnboardingTask;
import com.codewalnut.ats.repository.CompanyRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.repository.OnboardingTaskRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ONB-17 (ADR-0039): emails the new hire their portal invite from the coordinator's own Gmail (ADR-0006) as soon as
 * the packet has an email and a step for them. A failure never stops the packet: it is recorded on the packet, in
 * plain words, and HR can send it again.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OnboardingInviteService {

    private static final DateTimeFormatter JOINING = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH);

    private final OnboardingPacketRepository packetRepository;
    private final OnboardingTaskRepository taskRepository;
    private final CompanyRepository companyRepository;
    private final MailClient mailClient;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    /** Sends the invite if it is waiting (a new packet, or a new email) and can go now; otherwise does nothing. */
    @Transactional
    public void sendIfWaiting(AppUser actor, UUID packetId, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = packet(packetId);
        if (packet.getInviteStatus() == InviteStatus.PENDING && ready(packet)) {
            send(actor, packet, baseUrl);
        }
    }

    /** "Send invite" / "Send again" on the packet: sends now; the outcome is on the packet. */
    @Transactional
    public void sendNow(AppUser actor, UUID packetId, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = packet(packetId);
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            throw new IllegalArgumentException("This packet is cancelled");
        }
        if (packet.getNewHireEmail() == null) {
            throw new IllegalArgumentException("newHireEmail: add the new hire's personal email first (Edit details)");
        }
        if (newHireSteps(packet).isEmpty()) {
            throw new IllegalArgumentException("There is nothing for the new hire to do in their portal yet");
        }
        send(actor, packet, baseUrl);
    }

    private boolean ready(OnboardingPacket packet) {
        return packet.getStatus() == OnboardingPacketStatus.ACTIVE && packet.getNewHireEmail() != null
                && !newHireSteps(packet).isEmpty();
    }

    private void send(AppUser actor, OnboardingPacket packet, String baseUrl) {
        String to = packet.portalEmail(); // ONB-37: the company email once it exists
        String company = companyRepository.findById(packet.getCompanyId()).map(c -> c.getName()).orElse("us");
        String subject = "Welcome to " + company + "! Your onboarding is ready";
        try {
            mailClient.send(new MailClient.Email(to, subject, body(actor, packet, company, baseUrl)));
            packet.setInviteStatus(InviteStatus.SENT);
            packet.setInviteSentAt(Instant.now());
            packet.setInviteSentTo(to);
            packet.setInviteSentBy(actor.getEmail());
            packet.setInviteProblem(null);
            auditService.record(actor, AuditAction.ONBOARDING_INVITE_SENT, "OnboardingPacket", packet.getId(),
                    Map.of("channel", "EMAIL"));
        } catch (CalendarNotConnectedException e) {
            notSent(actor, packet, "Your Google account isn't connected, so the invite couldn't go from your Gmail. "
                    + "Connect Google, then Send invite.");
        } catch (CalendarException e) {
            notSent(actor, packet, e.getMessage());
        }
        packetRepository.saveAndFlush(packet);
    }

    private void notSent(AppUser actor, OnboardingPacket packet, String problem) {
        log.info("Onboarding invite for packet {} not sent: {}", packet.getId(), problem);
        packet.setInviteStatus(InviteStatus.NOT_SENT);
        packet.setInviteProblem(problem.length() > 300 ? problem.substring(0, 300) : problem);
        auditService.record(actor, AuditAction.ONBOARDING_INVITE_NOT_SENT, "OnboardingPacket", packet.getId(),
                Map.of("channel", "EMAIL"));
    }

    private String body(AppUser actor, OnboardingPacket packet, String company, String baseUrl) {
        List<OnboardingTask> steps = newHireSteps(packet);
        StringBuilder text = new StringBuilder()
                .append("Hi ").append(packet.getNewHireName().strip().split("\\s+")[0]).append(",\n\n")
                .append("Welcome to ").append(company).append("! ");
        if (packet.getJoiningDate() != null) {
            text.append("We're looking forward to ").append(JOINING.format(packet.getJoiningDate())).append(". ");
        }
        text.append("To be ready for Day 1, there ").append(steps.size() == 1 ? "is 1 thing" : "are " + steps.size() + " things")
                .append(" we need from you:\n\n");
        steps.forEach(t -> text.append("  • ").append(t.getTitle()).append('\n'));
        text.append("\nOpen ").append(baseUrl).append("welcome and sign in with Google using ").append(packet.portalEmail())
                .append(".\n\nThere are no forms: for each step, upload a document or photo, or just tell us in your own words. ")
                .append("We read it for you; you check it and save. Most people finish in about 10 minutes, on their phone. ")
                .append("You can also ask any question about joining there.\n\n")
                .append("If anything is unclear, reply to this email.\n\n")
                .append(actor.getName() != null ? actor.getName() : actor.getEmail()).append('\n').append(company);
        return text.toString();
    }

    private List<OnboardingTask> newHireSteps(OnboardingPacket packet) {
        return taskRepository.findByPacketIdOrderByPositionAsc(packet.getId()).stream()
                .filter(t -> t.getDoneBy() == OnboardingDoer.NEW_HIRE && !t.getStatus().finished())
                .toList();
    }

    private OnboardingPacket packet(UUID id) {
        return packetRepository.findById(id).orElseThrow(() -> new NotFoundException("Packet not found"));
    }
}
