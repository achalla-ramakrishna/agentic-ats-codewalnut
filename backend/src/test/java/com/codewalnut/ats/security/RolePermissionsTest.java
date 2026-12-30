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
        assertThat(RolePermissions.moduleOf(Capability.VIEW_CANDIDATES)).contains(com.codewalnut.ats.domain.ProductModule.HIRE);
        assertThat(RolePermissions.moduleOf(Capability.MANAGE_USERS)).isEmpty();
    }

    /** AUTH-25 (ADR-0059): onboarding is another app's work; its roles open nothing here, alone or next to a hiring role. */
    @Test
    void onboardingRolesGiveNothingHere() {
        assertThat(RolePermissions.capabilitiesFor(Role.RETIRED)).isEmpty();
        assertThat(RolePermissions.capabilitiesFor(List.of(Role.INTERVIEWER, Role.ONBOARDING_COORDINATOR)))
                .isEqualTo(RolePermissions.capabilitiesFor(List.of(Role.INTERVIEWER)));
    }

    @Test
    void interviewerSeesOnlyDashboardAndInterviews() {
        assertThat(RolePermissions.capabilitiesFor(List.of(Role.INTERVIEWER)))
                .containsExactlyInAnyOrder(Capability.VIEW_DASHBOARD, Capability.VIEW_INTERVIEWS);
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
