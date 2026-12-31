package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.AskConversation;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AskConversationRepository extends JpaRepository<AskConversation, UUID> {

    List<AskConversation> findByOwnerEmailOrderByUpdatedAtDesc(String ownerEmail, Pageable page);

    Optional<AskConversation> findByIdAndOwnerEmail(UUID id, String ownerEmail);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from AskConversation c where c.id = :id and c.ownerEmail = :owner")
    Optional<AskConversation> findForUpdate(@Param("id") UUID id, @Param("owner") String owner);

    List<AskConversation> findByOwnerEmailAndIdIn(String ownerEmail, Collection<UUID> ids);
}
