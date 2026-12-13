package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OnboardingPacketRepository extends JpaRepository<OnboardingPacket, UUID> {

    List<OnboardingPacket> findAllByOrderByCreatedAtDesc();

    /** A new hire's packets, matched on the email they sign in with (ONB-11). */
    List<OnboardingPacket> findByNewHireEmailIgnoreCaseAndStatusNotOrderByCreatedAtDesc(String email,
            OnboardingPacketStatus status);

    /** ONB-37: packets whose company email is this one. */
    List<OnboardingPacket> findByWorkEmailIgnoreCaseAndStatusNotOrderByCreatedAtDesc(String email,
            OnboardingPacketStatus status);

    List<OnboardingPacket> findByPendingWorkEmailIgnoreCaseAndStatusNot(String email, OnboardingPacketStatus status);

    List<OnboardingPacket> findByMentorIdAndStatusNot(UUID mentorId, OnboardingPacketStatus status);

    boolean existsByApplicationIdAndStatusNot(UUID applicationId, OnboardingPacketStatus status);

    List<OnboardingPacket> findByApplicationIdInAndStatusNot(Collection<UUID> applicationIds, OnboardingPacketStatus status);
}
