package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.AutopilotMail;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AutopilotMailRepository extends JpaRepository<AutopilotMail, UUID> {

    boolean existsByMessageId(String messageId);

    List<AutopilotMail> findTop50ByKindNotOrderByCreatedAtDesc(String kind);

    @Query("select m.messageId from AutopilotMail m where m.messageId in :ids")
    Set<String> handled(Collection<String> ids);
}
