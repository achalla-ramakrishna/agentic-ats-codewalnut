package com.codewalnut.ats.security;

import java.util.UUID;

/** Lets configuration set the home company without widening {@link CompanyContext}'s API. */
public final class CompanyContextConfigurer {

    private CompanyContextConfigurer() {}

    public static void configure(UUID homeCompanyId, boolean strictBackground) {
        CompanyContext.configure(homeCompanyId, strictBackground);
    }
}
