package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OnboardingPacketRepository extends JpaRepository<OnboardingPacket, UUID> {

    List<OnboardingPacket> findAllByOrderByCreatedAtDesc();

    boolean existsByApplicationIdAndStatusNot(UUID applicationId, OnboardingPacketStatus status);

    List<OnboardingPacket> findByApplicationIdInAndStatusNot(Collection<UUID> applicationIds, OnboardingPacketStatus status);
}
