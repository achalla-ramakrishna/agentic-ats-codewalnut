package com.codewalnut.ats.security;

import static com.codewalnut.ats.security.Capability.MANAGE_CLIENTS;
import static com.codewalnut.ats.security.Capability.MANAGE_JOBS;
import static com.codewalnut.ats.security.Capability.MANAGE_ONBOARDING;
import static com.codewalnut.ats.security.Capability.WORK_ONBOARDING_TASKS;
import static com.codewalnut.ats.security.Capability.MESSAGE_CANDIDATES;
import static com.codewalnut.ats.security.Capability.SHARE_WITH_CLIENTS;
import static com.codewalnut.ats.security.Capability.VIEW_ID_DOCUMENTS;
import static com.codewalnut.ats.security.Capability.VIEW_APPROVALS;
import static com.codewalnut.ats.security.Capability.VIEW_CANDIDATES;
import static com.codewalnut.ats.security.Capability.VIEW_CLIENTS;
import static com.codewalnut.ats.security.Capability.VIEW_DASHBOARD;
import static com.codewalnut.ats.security.Capability.VIEW_INTERVIEWS;
import static com.codewalnut.ats.security.Capability.VIEW_JOBS;
import static com.codewalnut.ats.security.Capability.VIEW_REPORTS;
import static com.codewalnut.ats.security.Capability.REVIEW_AI_INTERVIEWS;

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
        MATRIX.put(Role.ADMIN, EnumSet.allOf(Capability.class));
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
        MATRIX.put(Role.APPROVER, EnumSet.of(VIEW_DASHBOARD, VIEW_APPROVALS, WORK_ONBOARDING_TASKS));
        // Deliberately nothing else: reviewers may be outside CodeWalnut and see only AI interviews (AINT-22).
        MATRIX.put(Role.AI_INTERVIEW_REVIEWER, EnumSet.of(REVIEW_AI_INTERVIEWS));
        MATRIX.put(Role.ONBOARDING_COORDINATOR, EnumSet.of(MANAGE_ONBOARDING, WORK_ONBOARDING_TASKS));
        MATRIX.put(Role.ONBOARDING_TASK_OWNER, EnumSet.of(WORK_ONBOARDING_TASKS));
    }

    private RolePermissions() {}

    public static Set<Capability> capabilitiesFor(Collection<Role> roles) {
        Set<Capability> result = EnumSet.noneOf(Capability.class);
        for (Role role : roles) {
            result.addAll(MATRIX.get(role));
        }
        return result;
    }
}
