package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.Company;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CompanyRepository extends JpaRepository<Company, UUID> {

    List<Company> findAllByOrderByNameAsc();

    boolean existsBySlug(String slug);

    @Query("select c from Company c join c.domains d where d = :domain")
    Optional<Company> findByDomain(String domain);
}
