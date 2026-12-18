package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.AutopilotMail;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AutopilotMailRepository extends JpaRepository<AutopilotMail, UUID> {

    boolean existsByMessageId(String messageId);

    List<AutopilotMail> findTop50ByOrderByCreatedAtDesc();
}
