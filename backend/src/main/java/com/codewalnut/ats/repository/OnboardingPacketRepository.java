package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OnboardingPacketRepository extends JpaRepository<OnboardingPacket, UUID> {

    List<OnboardingPacket> findAllByOrderByCreatedAtDesc();

    /** A new hire's packets, matched on the email they sign in with (ONB-11). */
    List<OnboardingPacket> findByNewHireEmailIgnoreCaseAndStatusNotOrderByCreatedAtDesc(String email,
            OnboardingPacketStatus status);

    /** ONB-37: packets whose company email is this one. */
    List<OnboardingPacket> findByWorkEmailIgnoreCaseAndStatusNotOrderByCreatedAtDesc(String email,
            OnboardingPacketStatus status);

    List<OnboardingPacket> findByMentorIdAndStatusNot(UUID mentorId, OnboardingPacketStatus status);

    List<OnboardingPacket> findByApplicationId(UUID applicationId);

    /** ONB-48: packets that moved to Onboarding Grove. */
    List<OnboardingPacket> findByMovedAtIsNotNull();

    List<OnboardingPacket> findByMovedAtIsNotNullAndNewHireEmailIgnoreCaseOrMovedAtIsNotNullAndWorkEmailIgnoreCase(
            String newHireEmail, String workEmail);

    /** Packets these hires are onboarded with: here, or in Onboarding Grove since they moved (ONB-48). */
    @Query("select p from OnboardingPacket p where p.applicationId in :applicationIds"
            + " and (p.status <> com.codewalnut.ats.domain.OnboardingPacketStatus.CANCELLED or p.movedAt is not null)")
    List<OnboardingPacket> findStarted(Collection<UUID> applicationIds);
}
