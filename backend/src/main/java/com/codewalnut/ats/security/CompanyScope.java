package com.codewalnut.ats.security;

import com.codewalnut.ats.domain.CompanyOwned;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Background work on one record runs as the company that owns it (ADR-0034), so what it reads is scoped and what
 * it saves belongs to the right company. In a request the request's company is used as is.
 */
@Component
@RequiredArgsConstructor
public class CompanyScope {

    private final EntityManagerFactory entityManagerFactory;

    /** The company that owns a record, or null if it no longer exists. */
    public UUID ownerOf(Class<? extends CompanyOwned> type, Object id) {
        return CompanyContext.runAs(CompanyContext.ROOT, () -> {
            EntityManager em = entityManagerFactory.createEntityManager();
            try {
                CompanyOwned row = em.find(type, id);
                return row == null ? null : row.getCompanyId();
            } finally {
                em.close();
            }
        });
    }

    /** Runs {@code work} as the owner of the record (or the request's company); runs it unscoped if the record is gone. */
    public void runAsOwnerOf(Class<? extends CompanyOwned> type, Object id, Runnable work) {
        UUID company = CompanyContext.current().orElseGet(() -> ownerOf(type, id));
        if (company == null) {
            work.run();
            return;
        }
        CompanyContext.runAs(company, work);
    }
}
