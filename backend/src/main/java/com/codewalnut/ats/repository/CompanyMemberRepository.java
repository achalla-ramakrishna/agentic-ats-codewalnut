package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.CompanyMember;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Company-owned: in a request these see only the current company's members (ADR-0035). */
public interface CompanyMemberRepository extends JpaRepository<CompanyMember, UUID> {

    Optional<CompanyMember> findByUserId(UUID userId);

    List<CompanyMember> findAllByOrderByUserEmailAsc();

    List<CompanyMember> findByActiveTrue();

    List<CompanyMember> findByActiveTrueAndInterviewCopiesTrue();

    /** Across companies only when run as {@code CompanyContext.ROOT}. */
    List<CompanyMember> findByUserIdAndActiveTrue(UUID userId);

    long countByActiveTrue();
}
