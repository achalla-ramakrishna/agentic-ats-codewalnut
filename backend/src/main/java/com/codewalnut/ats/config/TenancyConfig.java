package com.codewalnut.ats.config;

import com.codewalnut.ats.security.CompanyContextConfigurer;
import com.codewalnut.ats.security.CompanyTenantResolver;
import java.util.UUID;
import org.hibernate.cfg.AvailableSettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Company scoping (ADR-0034): every company-owned row is read and written only within the current company.
 * {@code ats.platform.home-company-id} is the company public pages and portals belong to (CodeWalnut);
 * {@code ats.platform.strict-background} makes background work that forgets its company fail (tests).
 */
@Configuration
public class TenancyConfig {

    @Bean
    HibernatePropertiesCustomizer companyScoping(
            @Value("${ats.platform.home-company-id:c0de0a1e-0000-4000-8000-000000000001}") UUID homeCompanyId,
            @Value("${ats.platform.strict-background:false}") boolean strictBackground) {
        CompanyContextConfigurer.configure(homeCompanyId, strictBackground);
        return properties -> properties.put(AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, new CompanyTenantResolver());
    }
}
