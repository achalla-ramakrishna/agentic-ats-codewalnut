package com.codewalnut.ats.service;

import com.codewalnut.ats.config.AuthProperties;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Company;
import com.codewalnut.ats.domain.CompanyMember;
import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.CompanyMemberRepository;
import com.codewalnut.ats.repository.CompanyRepository;
import com.codewalnut.ats.security.CompanyContext;
import com.codewalnut.ats.security.LoginRejectedException;
import com.codewalnut.ats.security.Members;
import com.codewalnut.ats.security.SessionType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Staff sign-in: decides whether a person with a staff email may start a staff session. Only provisioned, active
 * users who are active members of an active company (or platform admins) get in; configured bootstrap admins are
 * provisioned on first sign-in as platform admins and admins of the home company. The session starts in the
 * company they last used (ADR-0034). Other emails go to {@link CandidateAuthService}.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final AppUserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final CompanyMemberRepository memberRepository;
    private final Members members;
    private final AuditService auditService;
    private final AuthProperties authProperties;
    private final TransactionTemplate transactions;

    public AppUser completeLogin(String rawEmail, String name, String googleSubject) {
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        AppUser existing = userRepository.findByEmail(email).orElse(null);
        if (existing == null && !isStaffDomain(email)) {
            throw reject(email, "Email domain is not allowed");
        }
        if (existing == null && authProperties.isBootstrapAdmin(email)) {
            existing = provisionBootstrapAdmin(email, name);
        }
        if (existing == null && authProperties.isAutoJoin(email)) {
            existing = provisionAutoJoin(email, name);
        }
        if (existing == null) {
            throw reject(email, "User is not provisioned");
        }
        if (!existing.isActive()) {
            throw reject(email, "User is deactivated");
        }
        Company company = members.defaultCompany(existing).orElse(null);
        if (company == null && !existing.isPlatformAdmin()) {
            throw reject(email, "User is not provisioned");
        }
        if (googleSubject != null && existing.getGoogleSubject() != null
                && !existing.getGoogleSubject().equals(googleSubject)) {
            throw reject(email, "Google account does not match the one on record");
        }
        CompanyContext.select(company != null ? company.getId() : CompanyContext.NONE);
        UUID userId = existing.getId();
        UUID auditCompany = company != null ? company.getId() : CompanyContext.home();
        return CompanyContext.runAs(auditCompany, () -> transactions.execute(status -> {
            AppUser user = userRepository.findById(userId).orElseThrow();
            if (user.getName() == null && name != null) {
                user.setName(name);
            }
            if (googleSubject != null) {
                user.setGoogleSubject(googleSubject);
            }
            user.setLastLoginAt(Instant.now());
            if (company != null) {
                user.setLastCompanyId(company.getId());
            }
            auditService.record(user, AuditAction.LOGIN, "AppUser", user.getId(),
                    Map.of("method", googleSubject != null ? "google" : "dev"));
            user.setRoles(company == null ? EnumSet.noneOf(Role.class)
                    : members.activeMembership(company.getId(), user.getId())
                            .map(CompanyMember::rolesView).orElse(EnumSet.noneOf(Role.class)));
            return user;
        }));
    }

    /**
     * Staff sign in with an address in a company's Google domains (or the configured staff domains), or with any
     * address an admin added as a user — only AI interview reviewers can be added that way (AINT-22). Everyone
     * else at gmail.com etc. is a candidate.
     */
    public boolean isStaff(String email) {
        return isStaffDomain(email) || userRepository.existsByEmail(email);
    }

    /** The configured staff domains (the home company's) or any company's Google domains. */
    public boolean isStaffDomain(String email) {
        if (authProperties.isAllowedEmail(email)) {
            return true;
        }
        int at = email.lastIndexOf('@');
        return at > 0 && companyRepository.findByDomain(email.substring(at + 1).toLowerCase(Locale.ROOT)).isPresent();
    }

    public static List<GrantedAuthority> authoritiesFor(AppUser user) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority(SessionType.STAFF.authority()));
        return authorities;
    }

    /**
     * A person at an auto-join domain (ATS_AUTO_JOIN_DOMAINS, e.g. leadwalnut.com) signing in for the first time: a staff
     * account in the home company with the auto-join role (ATS_AUTO_JOIN_ROLE, Recruiter unless set). Audited.
     */
    private AppUser provisionAutoJoin(String email, String name) {
        Role role;
        try {
            role = Role.valueOf(authProperties.autoJoinRole());
        } catch (IllegalArgumentException e) {
            org.slf4j.LoggerFactory.getLogger(AuthService.class).warn("ATS_AUTO_JOIN_ROLE {} is not a role; using RECRUITER", authProperties.autoJoinRole());
            role = Role.RECRUITER;
        }
        Role given = role;
        return CompanyContext.runAs(CompanyContext.home(), () -> transactions.execute(status -> {
            AppUser user = userRepository.save(AppUser.builder()
                    .email(email)
                    .name(name)
                    .lastCompanyId(CompanyContext.home())
                    .build());
            memberRepository.save(CompanyMember.builder().user(user).roles(EnumSet.of(given)).build());
            auditService.record(user, AuditAction.USER_CREATED, "AppUser", user.getId(),
                    Map.of("reason", "auto-join domain", "roles", List.of(given)));
            return user;
        }));
    }

    private AppUser provisionBootstrapAdmin(String email, String name) {
        return CompanyContext.runAs(CompanyContext.home(), () -> transactions.execute(status -> {
            AppUser user = userRepository.save(AppUser.builder()
                    .email(email)
                    .name(name)
                    .platformAdmin(true)
                    .lastCompanyId(CompanyContext.home())
                    .build());
            memberRepository.save(CompanyMember.builder().user(user).roles(EnumSet.of(Role.ADMIN)).build());
            auditService.record(user, AuditAction.USER_CREATED, "AppUser", user.getId(),
                    Map.of("reason", "bootstrap admin", "roles", List.of(Role.ADMIN)));
            return user;
        }));
    }

    private LoginRejectedException reject(String email, String reason) {
        auditService.recordAnonymous(email, AuditAction.LOGIN_REJECTED, Map.of("reason", reason));
        return new LoginRejectedException(reason);
    }
}
