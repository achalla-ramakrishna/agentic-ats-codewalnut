package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.dto.NavItem;
import com.codewalnut.ats.security.RolePermissions;
import java.util.List;
import org.junit.jupiter.api.Test;

class NavigationServiceTest {

    private final NavigationService navigationService = new NavigationService();

    private List<NavItem> itemsFor(Role... roles) {
        return navigationService.navigationFor(RolePermissions.capabilitiesFor(List.of(roles)));
    }

    private List<String> keysFor(Role... roles) {
        return itemsFor(roles).stream().map(NavItem::key).toList();
    }

    /** ADR-0050: what is in the menu; the other screens are opened from one of these. */
    private List<String> menuFor(Role... roles) {
        return itemsFor(roles).stream().filter(i -> i.parent() == null && !i.module().equals("ONBOARDING")).map(NavItem::label).toList();
    }

    /** ADM-18: a short menu for each role. */
    @Test
    void eachRoleHasAShortMenu() {
        assertThat(menuFor(Role.ADMIN)).containsExactly("Home", "Openings", "Candidates", "Hiring steps", "Clients", "Reports", "Settings");
        assertThat(menuFor(Role.RECRUITER)).containsExactly("Home", "Openings", "Candidates", "Hiring steps", "Clients", "Reports");
        assertThat(menuFor(Role.HIRING_MANAGER)).containsExactly("Home", "Openings", "Candidates", "Hiring steps", "Reports");
        assertThat(menuFor(Role.ACCOUNT_MANAGER)).startsWith("Home", "Openings", "Candidates").contains("Clients").doesNotContain("Settings");
        assertThat(menuFor(Role.INTERVIEWER)).containsExactly("Home", "My interviews");
        assertThat(menuFor(Role.AI_INTERVIEW_REVIEWER)).containsExactly("My reviews");
        assertThat(menuFor(Role.HR)).containsExactly("Home", "HR interviews", "Offers");
        assertThat(menuFor(Role.APPROVER)).containsExactly("Home", "Offer approvals");
    }

    /** ASMT-54: an interviewer meets the candidate, a reviewer doesn't; one person can be both and sees both. */
    @Test
    void interviewerAndReviewerAreSeparateRolesOnePersonCanHold() {
        assertThat(keysFor(Role.INTERVIEWER)).doesNotContain("my-reviews");
        assertThat(keysFor(Role.AI_INTERVIEW_REVIEWER)).containsExactly("my-reviews");
        assertThat(menuFor(Role.INTERVIEWER, Role.AI_INTERVIEW_REVIEWER)).containsExactly("Home", "My interviews", "My reviews");
    }

    /** INT-51: HR holds HR rounds and runs onboarding, without the candidate list. */
    @Test
    void hrDoesNotSeeTheCandidateList() {
        assertThat(keysFor(Role.HR)).contains("interviews", "onboarding", "my-onboarding-tasks").doesNotContain("candidates", "jobs", "messages", "workflow");
    }

    /** Every screen that isn't in the menu can be reached from one that is. */
    @Test
    void screensOutsideTheMenuHaveAParentInIt() {
        for (Role role : Role.values()) {
            List<NavItem> items = itemsFor(role);
            List<String> menu = items.stream().filter(i -> i.parent() == null).map(NavItem::key).toList();
            assertThat(items).filteredOn(i -> i.parent() != null).extracting(NavItem::parent).as(role.name()).isSubsetOf(menu);
        }
    }

    @Test
    void approverNavigation() {
        assertThat(keysFor(Role.APPROVER)).containsExactly("dashboard", "ask", "offers", "my-onboarding-tasks");
    }

    /** ASK-10: the hiring team asks on Candidates; everyone else keeps the entry under Home. */
    @Test
    void askingIsPartOfCandidatesForTheHiringTeam() {
        for (Role role : List.of(Role.ADMIN, Role.RECRUITER, Role.HIRING_MANAGER, Role.ACCOUNT_MANAGER)) {
            assertThat(keysFor(role)).as(role.name()).contains("candidates").doesNotContain("ask");
        }
        assertThat(keysFor(Role.INTERVIEWER)).contains("ask").doesNotContain("candidates");
    }

    @Test
    void onboardingRolesSeeOnlyOnboarding() {
        assertThat(keysFor(Role.ONBOARDING_COORDINATOR)).containsExactly("onboarding-dashboard", "onboarding", "my-onboarding-tasks", "onboarding-templates", "onboarding-handbook");
        assertThat(keysFor(Role.ONBOARDING_TASK_OWNER)).containsExactly("my-onboarding-tasks");
        assertThat(keysFor(Role.RECRUITER)).contains("my-onboarding-tasks").doesNotContain("onboarding", "onboarding-templates");
    }

    @Test
    void onePersonCanWorkInBothModules() {
        List<NavItem> items = itemsFor(Role.RECRUITER, Role.ONBOARDING_COORDINATOR);
        assertThat(items).extracting(NavItem::key).contains("candidates", "jobs", "onboarding", "my-onboarding-tasks", "onboarding-templates");
        assertThat(items).extracting(NavItem::module).containsSubsequence("HIRING", "ONBOARDING").doesNotContain("ADMIN");
        assertThat(items).filteredOn(i -> i.key().startsWith("onboarding") || i.key().equals("my-onboarding-tasks"))
                .extracting(NavItem::module).containsOnly("ONBOARDING");
    }

    /** Old links in emails and bookmarks keep working: the screens are still there, just not in the menu. */
    @Test
    void adminStillReachesEveryScreen() {
        assertThat(keysFor(Role.ADMIN)).contains("dashboard", "jobs", "candidates", "workflow", "messages", "clients", "interviews",
                "interview-questions", "ai-interviews", "my-reviews", "tests", "reports",
                "onboarding-dashboard", "onboarding", "my-onboarding-tasks", "my-new-hires", "onboarding-approvals", "onboarding-templates",
                "onboarding-types", "onboarding-handbook", "settings", "admin-updates", "users", "view-as", "audit-log");
    }

    @Test
    void mentorsSeeTheirNewHiresAndTasksOnly() {
        assertThat(keysFor(Role.ONBOARDING_MENTOR)).containsExactly("my-onboarding-tasks", "my-new-hires");
    }

    @Test
    void hiringManagersGetMessagesButNotInterviewersOrApprovers() {
        assertThat(keysFor(Role.HIRING_MANAGER)).contains("messages");
        assertThat(keysFor(Role.INTERVIEWER)).doesNotContain("messages");
        assertThat(keysFor(Role.APPROVER)).doesNotContain("messages");
    }
}
