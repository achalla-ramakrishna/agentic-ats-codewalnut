package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.CompanyMember;
import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.dto.CreateUserRequest;
import com.codewalnut.ats.dto.UpdateUserRequest;
import com.codewalnut.ats.dto.UserResponse;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.CandidateRepository;
import com.codewalnut.ats.repository.ClientContactRepository;
import com.codewalnut.ats.repository.CompanyMemberRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.RolePermissions;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Users page: a company admin manages their own company's members and the roles they hold there (ADR-0035).
 * A person is one global sign-in; adding someone who already uses another company only adds a membership here.
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private final AppUserRepository userRepository;
    private final CompanyMemberRepository memberRepository;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final AuthService authService;
    private final CandidateRepository candidateRepository;
    private final ClientContactRepository contactRepository;

    /**
     * The role a person outside the staff domains (e.g. a Gmail address) may have: AI interview reviewer (AINT-22). Never
     * hiring or admin roles.
     */
    static final Set<Role> EXTERNAL_ROLES = EnumSet.of(Role.AI_INTERVIEW_REVIEWER);

    @Transactional(readOnly = true)
    public List<UserResponse> list(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_USERS);
        return memberRepository.findAllByOrderByUserEmailAsc().stream().map(UserService::response).toList();
    }

    @Transactional
    public UserResponse create(AppUser actor, CreateUserRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_USERS);
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        AppUser user = userRepository.findByEmail(email).orElse(null);
        if (user != null && memberRepository.findByUserId(user.getId()).isPresent()) {
            throw new ConflictException("A user with this email already exists");
        }
        refuseRetired(request.roles(), Set.of());
        if (!authService.isStaffDomain(email)) {
            if (!EXTERNAL_ROLES.containsAll(request.roles())) {
                throw new IllegalArgumentException(
                        "email: an address outside your company's domains can only have the AI interview reviewer role");
            }
            if (candidateRepository.findByEmail(email).isPresent()) {
                throw new ConflictException("This email is a candidate's own sign-in (it opens their applications); add them with another address, e.g. their company email");
            }
            if (contactRepository.findByEmail(email).isPresent()) {
                throw new ConflictException("This email belongs to a client contact; use another address");
            }
        }
        if (user == null) {
            user = userRepository.save(AppUser.builder().email(email).name(request.name()).build());
        }
        CompanyMember member = memberRepository.save(CompanyMember.builder()
                .user(user)
                .roles(EnumSet.copyOf(request.roles()))
                .build());
        auditService.record(actor, AuditAction.USER_CREATED, "AppUser", user.getId(),
                Map.of("email", email, "roles", member.rolesView()));
        return response(member);
    }

    @Transactional
    public UserResponse update(AppUser actor, UUID id, UpdateUserRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_USERS);
        CompanyMember member = memberRepository.findByUserId(id)
                .orElseThrow(() -> new NotFoundException("User not found"));
        AppUser user = member.getUser();
        boolean self = user.getId().equals(actor.getId());
        Map<String, Object> changes = new LinkedHashMap<>();

        if (request.roles() != null) {
            Set<Role> roles = EnumSet.copyOf(request.roles());
            if (self && !roles.contains(Role.ADMIN)) {
                throw new IllegalArgumentException("roles: you cannot remove your own Admin role");
            }
            refuseRetired(roles, member.getRoles());
            if (!authService.isStaffDomain(user.getEmail())
                    && roles.stream().anyMatch(r -> !EXTERNAL_ROLES.contains(r) && !member.getRoles().contains(r))) {
                throw new IllegalArgumentException("roles: an address outside your company's domains can only have the AI interview reviewer role");
            }
            changes.put("roles", Map.of("from", member.rolesView(), "to", roles));
            member.getRoles().clear();
            member.getRoles().addAll(roles);
        }
        boolean seesCandidates = RolePermissions.capabilitiesFor(member.getRoles()).contains(Capability.VIEW_CANDIDATES);
        if (Boolean.TRUE.equals(request.interviewCopies()) && !seesCandidates) {
            throw new IllegalArgumentException("interviewCopies: only someone whose roles let them see candidates can be copied");
        }
        boolean copies = seesCandidates && (request.interviewCopies() == null ? member.isInterviewCopies() : request.interviewCopies());
        if (copies != member.isInterviewCopies()) {
            changes.put("interviewCopies", Map.of("from", member.isInterviewCopies(), "to", copies));
            member.setInterviewCopies(copies);
        }
        if (request.active() != null && request.active() != member.isActive()) {
            if (self && !request.active()) {
                throw new IllegalArgumentException("active: you cannot deactivate yourself");
            }
            changes.put("active", Map.of("from", member.isActive(), "to", request.active()));
            member.setActive(request.active());
        }
        if (request.name() != null && !request.name().equals(user.getName())) {
            changes.put("name", "changed");
            user.setName(request.name());
        }
        if (!changes.isEmpty()) {
            auditService.record(actor, AuditAction.USER_UPDATED, "AppUser", user.getId(), changes);
        }
        return response(member);
    }

    /** ADR-0059: onboarding roles are given in Onboarding Grove; whoever has one here may keep it. */
    private static void refuseRetired(Set<Role> wanted, Set<Role> had) {
        if (wanted.stream().anyMatch(r -> Role.RETIRED.contains(r) && !had.contains(r))) {
            throw new IllegalArgumentException("roles: onboarding roles are given in Onboarding Grove now");
        }
    }

    private static UserResponse response(CompanyMember member) {
        AppUser user = member.getUser();
        return new UserResponse(user.getId(), user.getEmail(), user.getName(), member.rolesView(),
                member.isActive() && user.isActive(), user.getLastLoginAt(), member.getCreatedAt(), member.isInterviewCopies());
    }
}
