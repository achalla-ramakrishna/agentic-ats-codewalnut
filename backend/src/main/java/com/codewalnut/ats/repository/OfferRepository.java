package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.Offer;
import com.codewalnut.ats.domain.OfferStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface OfferRepository extends JpaRepository<Offer, UUID> {

    List<Offer> findAllByOrderByUpdatedAtDesc();

    List<Offer> findByApplicationIdIn(Collection<UUID> applicationIds);

    boolean existsByApplicationIdAndStatusIn(UUID applicationId, Collection<OfferStatus> statuses);

    boolean existsByApplicationIdAndStatusNotIn(UUID applicationId, Collection<OfferStatus> statuses);

    /** Held until the change commits, so an offer can't be edited while Finance is approving it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Offer o where o.id = :id")
    Optional<Offer> findForChange(UUID id);
}
