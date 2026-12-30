package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.UpdateRecipient;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UpdateRecipientRepository extends JpaRepository<UpdateRecipient, UUID> {

    List<UpdateRecipient> findByActiveTrueOrderByCreatedAtAsc();

    /** Held until the change commits, so the same update can't go out twice when two people press send. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from UpdateRecipient r where r.id = :id")
    Optional<UpdateRecipient> findForChange(UUID id);
}
