package com.codewalnut.ats.security;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Company;
import com.codewalnut.ats.domain.CompanyMember;
import com.codewalnut.ats.domain.ProductModule;
import com.codewalnut.ats.repository.CompanyMemberRepository;
import com.codewalnut.ats.repository.CompanyRepository;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Who belongs to which company, with which roles, and what that lets them do there (ADR-0035). A person's
 * capabilities in a company are their roles' capabilities, limited to the modules the company has, plus
 * {@link Capability#MANAGE_PLATFORM} for platform admins.
 */
@Component
@RequiredArgsConstructor
public class Members {

    private final CompanyMemberRepository memberRepository;
    private final CompanyRepository companyRepository;

    /** The companies a person can work in: active memberships of active companies, by name. */
    public List<Company> companiesOf(UUID userId) {
        Set<UUID> ids = CompanyContext.runAs(CompanyContext.ROOT, () -> memberRepository.findByUserIdAndActiveTrue(userId))
                .stream().map(CompanyMember::getCompanyId).collect(Collectors.toSet());
        return companyRepository.findAllById(ids).stream()
                .filter(Company::isActive)
                .sorted(Comparator.comparing(Company::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Where a person starts: the company they last used if they still can, otherwise the first by name. */
    public Optional<Company> defaultCompany(AppUser user) {
        List<Company> companies = companiesOf(user.getId());
        return companies.stream().filter(c -> c.getId().equals(user.getLastCompanyId())).findFirst()
                .or(() -> companies.stream().findFirst());
    }

    /** The person's active membership in a company, if that company is active. */
    public Optional<CompanyMember> activeMembership(UUID companyId, UUID userId) {
        boolean companyActive = companyRepository.findById(companyId).map(Company::isActive).orElse(false);
        if (!companyActive) {
            return Optional.empty();
        }
        return CompanyContext.runAs(companyId, () -> memberRepository.findByUserId(userId))
                .filter(CompanyMember::isActive);
    }

    /** Fills in {@code user}'s roles in the current company (empty if they have none there). */
    public AppUser withRoles(AppUser user) {
        user.setRoles(CompanyContext.current()
                .flatMap(companyId -> activeMembership(companyId, user.getId()))
                .map(CompanyMember::rolesView)
                .orElse(EnumSet.noneOf(com.codewalnut.ats.domain.Role.class)));
        return user;
    }

    /** Active members of the current company, each user's roles filled in. */
    public List<AppUser> activeUsers() {
        return users(memberRepository.findByActiveTrue());
    }

    /** INT-58: the active members an admin chose to be copied on the emails to interviewers. */
    public List<AppUser> copiedOnInterviews() {
        return users(memberRepository.findByActiveTrueAndInterviewCopiesTrue());
    }

    private static List<AppUser> users(List<CompanyMember> members) {
        return members.stream()
                .map(member -> {
                    AppUser user = member.getUser();
                    user.setRoles(member.rolesView());
                    return user;
                })
                .toList();
    }

    /** Modules of the current company; every module for background work. */
    public Set<ProductModule> currentModules() {
        return CompanyContext.current()
                .flatMap(companyRepository::findById)
                .map(Company::modulesView)
                .orElseGet(() -> CompanyContext.current().isPresent()
                        ? EnumSet.noneOf(ProductModule.class) : EnumSet.allOf(ProductModule.class));
    }

    /** What {@code user} may do in the current company. */
    public Set<Capability> capabilitiesOf(AppUser user) {
        if (!user.isActive()) {
            return EnumSet.noneOf(Capability.class);
        }
        Set<ProductModule> modules = currentModules();
        Set<Capability> capabilities = RolePermissions.capabilitiesFor(user.getRoles()).stream()
                .filter(c -> RolePermissions.moduleOf(c).map(modules::contains).orElse(true))
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Capability.class)));
        if (user.isPlatformAdmin()) {
            capabilities.add(Capability.MANAGE_PLATFORM);
        } else {
            capabilities.remove(Capability.MANAGE_PLATFORM);
        }
        return capabilities;
    }
}
