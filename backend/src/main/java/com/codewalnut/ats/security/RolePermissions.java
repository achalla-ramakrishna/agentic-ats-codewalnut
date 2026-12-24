package com.codewalnut.ats.security;

import static com.codewalnut.ats.security.Capability.MANAGE_CLIENTS;
import static com.codewalnut.ats.security.Capability.APPROVE_OFFERS;
import static com.codewalnut.ats.security.Capability.MANAGE_JOBS;
import static com.codewalnut.ats.security.Capability.MANAGE_OFFERS;
import static com.codewalnut.ats.security.Capability.MANAGE_ONBOARDING;
import static com.codewalnut.ats.security.Capability.WORK_ONBOARDING_TASKS;
import static com.codewalnut.ats.security.Capability.MESSAGE_CANDIDATES;
import static com.codewalnut.ats.security.Capability.SHARE_WITH_CLIENTS;
import static com.codewalnut.ats.security.Capability.VIEW_ID_DOCUMENTS;
import static com.codewalnut.ats.security.Capability.VIEW_CANDIDATES;
import static com.codewalnut.ats.security.Capability.VIEW_CLIENTS;
import static com.codewalnut.ats.security.Capability.VIEW_DASHBOARD;
import static com.codewalnut.ats.security.Capability.VIEW_INTERVIEWS;
import static com.codewalnut.ats.security.Capability.VIEW_JOBS;
import static com.codewalnut.ats.security.Capability.VIEW_REPORTS;
import static com.codewalnut.ats.security.Capability.REVIEW_AI_INTERVIEWS;
import static com.codewalnut.ats.security.Capability.RUN_HR_ROUNDS;

import com.codewalnut.ats.domain.Role;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The role → capability matrix from docs/SPEC.md ("Users & roles"). One person can hold roles from both modules;
 * every CodeWalnut staff role can also be given onboarding tasks (ADR-0033).
 */
public final class RolePermissions {

    private static final Map<Role, Set<Capability>> MATRIX = new EnumMap<>(Role.class);

    static {
        // Company admin: everything in the company. Running the platform is not a company role (ADR-0034).
        MATRIX.put(Role.ADMIN, EnumSet.complementOf(EnumSet.of(Capability.MANAGE_PLATFORM)));
        MATRIX.put(Role.RECRUITER, EnumSet.of(
                VIEW_DASHBOARD, VIEW_JOBS, MANAGE_JOBS, VIEW_CANDIDATES, MESSAGE_CANDIDATES, VIEW_ID_DOCUMENTS,
                SHARE_WITH_CLIENTS, VIEW_CLIENTS, VIEW_INTERVIEWS, VIEW_REPORTS, WORK_ONBOARDING_TASKS));
        MATRIX.put(Role.HIRING_MANAGER, EnumSet.of(
                VIEW_DASHBOARD, VIEW_JOBS, VIEW_CANDIDATES, MESSAGE_CANDIDATES, VIEW_INTERVIEWS, VIEW_REPORTS, REVIEW_AI_INTERVIEWS,
                WORK_ONBOARDING_TASKS));
        MATRIX.put(Role.ACCOUNT_MANAGER, EnumSet.of(
                VIEW_DASHBOARD, VIEW_JOBS, VIEW_CANDIDATES, MESSAGE_CANDIDATES, VIEW_ID_DOCUMENTS, SHARE_WITH_CLIENTS,
                VIEW_CLIENTS, MANAGE_CLIENTS, VIEW_INTERVIEWS, VIEW_REPORTS, WORK_ONBOARDING_TASKS));
        MATRIX.put(Role.INTERVIEWER, EnumSet.of(VIEW_DASHBOARD, VIEW_INTERVIEWS, WORK_ONBOARDING_TASKS));
        // Finance: offers to approve, not the candidate list (OFR-11).
        MATRIX.put(Role.APPROVER, EnumSet.of(VIEW_DASHBOARD, APPROVE_OFFERS, WORK_ONBOARDING_TASKS));
        // HR rounds, offers and onboarding, not the candidate list (INT-51, OFR-10).
        MATRIX.put(Role.HR, EnumSet.of(VIEW_DASHBOARD, VIEW_INTERVIEWS, RUN_HR_ROUNDS, MANAGE_OFFERS, MANAGE_ONBOARDING, WORK_ONBOARDING_TASKS,
                VIEW_ID_DOCUMENTS));
        // Deliberately nothing else: reviewers may be outside CodeWalnut and see only what they review (AINT-22).
        MATRIX.put(Role.AI_INTERVIEW_REVIEWER, EnumSet.of(REVIEW_AI_INTERVIEWS));
        MATRIX.put(Role.ONBOARDING_COORDINATOR, EnumSet.of(MANAGE_ONBOARDING, WORK_ONBOARDING_TASKS, VIEW_ID_DOCUMENTS));
        MATRIX.put(Role.ONBOARDING_TASK_OWNER, EnumSet.of(WORK_ONBOARDING_TASKS));
        MATRIX.put(Role.ONBOARDING_MENTOR, EnumSet.of(WORK_ONBOARDING_TASKS, Capability.MENTOR_NEW_HIRES));
    }

    private RolePermissions() {}

    public static Set<Capability> capabilitiesFor(Collection<Role> roles) {
        Set<Capability> result = EnumSet.noneOf(Capability.class);
        for (Role role : roles) {
            result.addAll(MATRIX.get(role));
        }
        return result;
    }

    /**
     * The module a capability belongs to: a company without that module switched on has none of its capabilities,
     * whatever the roles (ADR-0035). Empty for company-wide capabilities (users, audit log) and the platform's own.
     */
    public static java.util.Optional<com.codewalnut.ats.domain.ProductModule> moduleOf(Capability capability) {
        return switch (capability) {
            // ID documents are needed by both modules (hiring checks, onboarding paperwork), so either grants them.
            case MANAGE_USERS, VIEW_AUDIT_LOG, MANAGE_PLATFORM, VIEW_ID_DOCUMENTS -> java.util.Optional.empty();
            case MANAGE_ONBOARDING, WORK_ONBOARDING_TASKS, SIGN_OFF_ONBOARDING, MENTOR_NEW_HIRES ->
                    java.util.Optional.of(com.codewalnut.ats.domain.ProductModule.ONBOARD);
            default -> java.util.Optional.of(com.codewalnut.ats.domain.ProductModule.HIRE);
        };
    }
}
