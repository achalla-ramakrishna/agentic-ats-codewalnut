package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.dto.NavItem;
import com.codewalnut.ats.security.RolePermissions;
import java.util.List;
import org.junit.jupiter.api.Test;

class NavigationServiceTest {

    private final NavigationService navigationService = new NavigationService();

    private List<String> keysFor(Role... roles) {
        return navigationService.navigationFor(RolePermissions.capabilitiesFor(List.of(roles))).stream()
                .map(NavItem::key)
                .toList();
    }

    @Test
    void interviewerNavigation() {
        assertThat(keysFor(Role.INTERVIEWER)).containsExactly("dashboard", "ask", "interviews", "interview-questions");
    }

    @Test
    void approverNavigation() {
        assertThat(keysFor(Role.APPROVER)).containsExactly("dashboard", "ask", "approvals");
        assertThat(keysFor(Role.APPROVER)).doesNotContain("interview-questions");
    }

    @Test
    void aiInterviewReviewerSeesOnlyTheirReviews() {
        assertThat(keysFor(Role.AI_INTERVIEW_REVIEWER)).containsExactly("ai-reviews");
        assertThat(keysFor(Role.HIRING_MANAGER)).contains("ai-reviews");
        assertThat(keysFor(Role.RECRUITER)).doesNotContain("ai-reviews");
    }

    @Test
    void accountManagerSeesClients() {
        assertThat(keysFor(Role.ACCOUNT_MANAGER)).contains("clients").doesNotContain("users", "audit-log");
    }

    @Test
    void onboardingRolesSeeOnlyOnboarding() {
        assertThat(keysFor(Role.ONBOARDING_COORDINATOR)).containsExactly("onboarding", "my-onboarding-tasks", "onboarding-templates");
        assertThat(keysFor(Role.ONBOARDING_TASK_OWNER)).containsExactly("my-onboarding-tasks");
        assertThat(keysFor(Role.RECRUITER)).doesNotContain("onboarding", "my-onboarding-tasks");
    }

    @Test
    void adminSeesEverythingInOrder() {
        assertThat(keysFor(Role.ADMIN)).containsExactly("dashboard", "ask", "jobs", "candidates", "workflow", "messages", "clients",
                "interviews", "interview-questions", "ai-reviews", "tests", "approvals", "reports",
                "onboarding", "my-onboarding-tasks", "onboarding-templates", "admin-updates", "users", "view-as", "audit-log");
    }

    @Test
    void hiringManagersGetMessagesButNotInterviewersOrApprovers() {
        assertThat(keysFor(Role.HIRING_MANAGER)).contains("messages");
        assertThat(keysFor(Role.INTERVIEWER)).doesNotContain("messages");
        assertThat(keysFor(Role.APPROVER)).doesNotContain("messages");
    }
}
