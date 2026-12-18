package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.AutopilotAccount;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AutopilotAccountRepository extends JpaRepository<AutopilotAccount, UUID> {

    /** The current company's account (queries are limited to it). */
    Optional<AutopilotAccount> findFirstByOrderByConnectedAtDesc();
}
