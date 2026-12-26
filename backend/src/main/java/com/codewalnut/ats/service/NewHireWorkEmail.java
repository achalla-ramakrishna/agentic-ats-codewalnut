package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.security.CompanyContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ONB-37: which email a new hire signs in to the portal with. Before the company email is set it is their personal
 * email; once it is set, only the company email. Looks across companies, as a person can join more than one.
 */
@Component
public class NewHireWorkEmail {

    private final OnboardingPacketRepository packetRepository;
    private final TransactionTemplate tx;

    public NewHireWorkEmail(OnboardingPacketRepository packetRepository, PlatformTransactionManager transactionManager) {
        this.packetRepository = packetRepository;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setReadOnly(true);
    }

    /** The packets this email opens in the portal: by company email, or by personal email while none is set. */
    public List<OnboardingPacket> portalPackets(String email) {
        List<OnboardingPacket> result = new ArrayList<>(packetRepository
                .findByWorkEmailIgnoreCaseAndStatusNotOrderByCreatedAtDesc(email, OnboardingPacketStatus.CANCELLED));
        packetRepository.findByNewHireEmailIgnoreCaseAndStatusNotOrderByCreatedAtDesc(email,
                        OnboardingPacketStatus.CANCELLED).stream()
                .filter(p -> p.getWorkEmail() == null || p.getWorkEmail().equalsIgnoreCase(email))
                .filter(p -> result.stream().noneMatch(r -> r.getId().equals(p.getId())))
                .forEach(result::add);
        return result;
    }

    /** Company emails that replaced this personal email for signing in (ONB-37), to point the person to them. */
    public List<String> movedTo(String personalEmail) {
        return CompanyContext.runAs(CompanyContext.ROOT, () -> tx.execute(s -> packetRepository
                .findByNewHireEmailIgnoreCaseAndStatusNotOrderByCreatedAtDesc(personalEmail,
                        OnboardingPacketStatus.CANCELLED).stream()
                .map(OnboardingPacket::getWorkEmail)
                .filter(w -> w != null && !w.equalsIgnoreCase(personalEmail))
                .map(w -> w.toLowerCase(Locale.ROOT)).distinct().toList()));
    }

    /** ONB-48: where this person's onboarding is now, when it moved to Onboarding Grove; null when it didn't. */
    public String newAddress(String email) {
        return CompanyContext.runAs(CompanyContext.ROOT, () -> tx.execute(s -> packetRepository
                .findByMovedAtIsNotNullAndNewHireEmailIgnoreCaseOrMovedAtIsNotNullAndWorkEmailIgnoreCase(email, email)
                .stream().map(p -> p.getMovedTo() + "/welcome").findFirst().orElse(null)));
    }

    /** True when an active joining uses this as the new hire's company email (they sign in to the portal with it). */
    public boolean isNewHire(String email) {
        return Boolean.TRUE.equals(CompanyContext.runAs(CompanyContext.ROOT, () -> tx.execute(s -> !packetRepository
                .findByWorkEmailIgnoreCaseAndStatusNotOrderByCreatedAtDesc(email, OnboardingPacketStatus.CANCELLED)
                .isEmpty())));
    }
}
