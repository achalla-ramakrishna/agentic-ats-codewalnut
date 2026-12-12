package com.codewalnut.ats.domain;

import com.codewalnut.ats.security.CompanyContext;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.TenantId;

/**
 * Every row that belongs to one company (ADR-0034). Hibernate adds the current company to every query and load,
 * so one company never reads another's rows, and stamps it on every insert. Outside a request (background work)
 * the row takes the company the work is acting for ({@link CompanyContext#runAs}).
 */
@MappedSuperclass
@Getter
@Setter
public abstract class CompanyOwned {

    @TenantId
    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    /**
     * Queries are limited to the current company, but a load by id is not: refuse a row of another company here,
     * as "not found".
     */
    @PostLoad
    void checkCompany() {
        CompanyContext.checkVisible(companyId);
    }

    @PrePersist
    void stampCompany() {
        if (companyId == null) {
            companyId = CompanyContext.forNewRow();
        }
    }
}
