package com.codewalnut.ats.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.domain.Role;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class RolePermissionsTest {

    @Test
    void companyAdminHasEveryCapabilityButRunningThePlatform() {
        assertThat(RolePermissions.capabilitiesFor(List.of(Role.ADMIN)))
                .containsExactlyInAnyOrderElementsOf(EnumSet.complementOf(EnumSet.of(Capability.MANAGE_PLATFORM)));
    }

    @Test
    void noRoleRunsThePlatform() {
        for (Role role : Role.values()) {
            assertThat(RolePermissions.capabilitiesFor(List.of(role))).as(role.name()).doesNotContain(Capability.MANAGE_PLATFORM);
        }
    }

    @Test
    void capabilitiesBelongToModules() {
        assertThat(RolePermissions.moduleOf(Capability.MANAGE_ONBOARDING)).contains(com.codewalnut.ats.domain.ProductModule.ONBOARD);
        assertThat(RolePermissions.moduleOf(Capability.VIEW_CANDIDATES)).contains(com.codewalnut.ats.domain.ProductModule.HIRE);
        assertThat(RolePermissions.moduleOf(Capability.MANAGE_USERS)).isEmpty();
    }

    @Test
    void coordinatorsSeeTheIdDocumentsNewHiresUploadInEitherModule() {
        // ADR-0037: onboarding paperwork needs ID documents too, so they belong to no single module.
        assertThat(RolePermissions.moduleOf(Capability.VIEW_ID_DOCUMENTS)).isEmpty();
        assertThat(RolePermissions.capabilitiesFor(List.of(Role.ONBOARDING_COORDINATOR))).contains(Capability.VIEW_ID_DOCUMENTS);
        assertThat(RolePermissions.capabilitiesFor(List.of(Role.ONBOARDING_TASK_OWNER))).doesNotContain(Capability.VIEW_ID_DOCUMENTS);
    }

    @Test
    void interviewerSeesOnlyDashboardInterviewsAndTheirOnboardingTasks() {
        assertThat(RolePermissions.capabilitiesFor(List.of(Role.INTERVIEWER)))
                .containsExactlyInAnyOrder(Capability.VIEW_DASHBOARD, Capability.VIEW_INTERVIEWS, Capability.WORK_ONBOARDING_TASKS);
    }

    @Test
    void staffRolesCanBeGivenOnboardingTasksButOnlyCoordinatorsRunOnboarding() {
        for (Role role : EnumSet.of(Role.RECRUITER, Role.HIRING_MANAGER, Role.ACCOUNT_MANAGER, Role.INTERVIEWER, Role.APPROVER)) {
            assertThat(RolePermissions.capabilitiesFor(List.of(role)))
                    .as(role.name())
                    .contains(Capability.WORK_ONBOARDING_TASKS)
                    .doesNotContain(Capability.MANAGE_ONBOARDING);
        }
        assertThat(RolePermissions.capabilitiesFor(List.of(Role.AI_INTERVIEW_REVIEWER)))
                .doesNotContain(Capability.WORK_ONBOARDING_TASKS, Capability.MANAGE_ONBOARDING);
    }

    @Test
    void onlyAdminCanManageUsersOrReadTheAuditLog() {
        for (Role role : EnumSet.complementOf(EnumSet.of(Role.ADMIN))) {
            assertThat(RolePermissions.capabilitiesFor(List.of(role)))
                    .as(role.name())
                    .doesNotContain(Capability.MANAGE_USERS, Capability.VIEW_AUDIT_LOG);
        }
    }

    @Test
    void onlyAdminAndAccountManagerCanManageClients() {
        for (Role role : Role.values()) {
            boolean expected = role == Role.ADMIN || role == Role.ACCOUNT_MANAGER;
            assertThat(RolePermissions.capabilitiesFor(List.of(role)).contains(Capability.MANAGE_CLIENTS))
                    .as(role.name())
                    .isEqualTo(expected);
        }
    }

    @Test
    void multipleRolesGetTheUnion() {
        assertThat(RolePermissions.capabilitiesFor(List.of(Role.HIRING_MANAGER, Role.APPROVER)))
                .contains(Capability.VIEW_CANDIDATES, Capability.APPROVE_OFFERS);
    }

    /** OFR-10, OFR-11: HR makes offers, Finance approves them, and neither sees the candidate list. */
    @Test
    void hrMakesOffersAndFinanceApprovesThem() {
        for (Role role : Role.values()) {
            var can = RolePermissions.capabilitiesFor(List.of(role));
            assertThat(can.contains(Capability.MANAGE_OFFERS)).as(role.name()).isEqualTo(role == Role.ADMIN || role == Role.HR);
            assertThat(can.contains(Capability.APPROVE_OFFERS)).as(role.name()).isEqualTo(role == Role.ADMIN || role == Role.APPROVER);
        }
        assertThat(RolePermissions.capabilitiesFor(List.of(Role.HR, Role.APPROVER))).doesNotContain(Capability.VIEW_CANDIDATES);
    }

    @Test
    void noRolesMeansNoCapabilities() {
        assertThat(RolePermissions.capabilitiesFor(List.of())).isEmpty();
    }
}
