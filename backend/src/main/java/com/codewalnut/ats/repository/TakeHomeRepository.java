package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.TakeHome;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TakeHomeRepository extends JpaRepository<TakeHome, UUID> {

    Optional<TakeHome> findByToken(String token);

    List<TakeHome> findAllByOrderBySentAtDesc();

    List<TakeHome> findByApplicationIdIn(Collection<UUID> applicationIds);
}
