package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.CompanyStatus;
import com.codewalnut.ats.domain.ProductModule;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Companies on the platform and the company a person is working in (ADR-0034). */
public final class CompanyDtos {

    private CompanyDtos() {}

    /** The company a person is working in, and the modules it has. */
    public record CurrentCompany(UUID id, String name, String slug, Set<ProductModule> modules) {}

    /** A company a person can switch to. */
    public record CompanyOption(UUID id, String name) {}

    public record SwitchCompanyRequest(@NotNull UUID companyId) {}

    /** A row of the platform console. */
    public record CompanyView(
            UUID id, String name, String slug, CompanyStatus status, Set<ProductModule> modules, List<String> domains,
            long activeMembers, Instant createdAt) {}

    public record CreateCompanyRequest(
            @NotBlank @Size(max = 200) String name,
            @NotBlank @Pattern(regexp = "[a-z0-9](?:[a-z0-9-]{0,58}[a-z0-9])?", message = "lower-case letters, digits and hyphens") String slug,
            @NotNull Set<ProductModule> modules,
            List<@NotBlank String> domains,
            @NotBlank @Email String adminEmail,
            @Size(max = 200) String adminName) {}

    public record UpdateCompanyRequest(
            @Size(max = 200) String name,
            CompanyStatus status,
            Set<ProductModule> modules,
            List<@NotBlank String> domains) {}
}
