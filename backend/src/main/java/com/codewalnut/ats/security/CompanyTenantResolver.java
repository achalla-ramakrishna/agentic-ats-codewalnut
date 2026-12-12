package com.codewalnut.ats.security;

import java.util.UUID;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;

/** Tells Hibernate which company to scope each session to (ADR-0034); see {@link CompanyContext}. */
public class CompanyTenantResolver implements CurrentTenantIdentifierResolver<UUID> {

    @Override
    public UUID resolveCurrentTenantIdentifier() {
        return CompanyContext.resolve();
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return false;
    }

    @Override
    public boolean isRoot(UUID tenantId) {
        return CompanyContext.ROOT.equals(tenantId);
    }
}
