package com.codewalnut.ats.service;

import com.codewalnut.ats.dto.NavItem;
import com.codewalnut.ats.security.Capability;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * The app's navigation, filtered by what the user may see, in one section per module: hiring, onboarding, admin.
 * One person sees every module their roles allow (ADR-0033). The server decides; the SPA only
 * renders what it is given.
 */
@Service
public class NavigationService {

    private static final String HIRING = "HIRING";
    private static final String ONBOARDING = "ONBOARDING";
    private static final String ADMIN = "ADMIN";
    private static final String PLATFORM = "PLATFORM";

    private record Entry(String key, String label, String path, Capability capability, String module) {}

    private static final List<Entry> ENTRIES = List.of(
            new Entry("dashboard", "Dashboard", "/", Capability.VIEW_DASHBOARD, HIRING),
            new Entry("ask", "Ask ATS", "/ask", Capability.VIEW_DASHBOARD, HIRING),
            new Entry("jobs", "Openings", "/jobs", Capability.VIEW_JOBS, HIRING),
            new Entry("candidates", "Candidates", "/candidates", Capability.VIEW_CANDIDATES, HIRING),
            new Entry("workflow", "Workflow", "/workflow", Capability.VIEW_CANDIDATES, HIRING),
            new Entry("messages", "Messages", "/messages", Capability.MESSAGE_CANDIDATES, HIRING),
            new Entry("clients", "Clients", "/clients", Capability.VIEW_CLIENTS, HIRING),
            new Entry("interviews", "Interviews", "/interviews", Capability.VIEW_INTERVIEWS, HIRING),
            new Entry("interview-requests", "Interview requests", "/interview-requests", Capability.VIEW_INTERVIEWS, HIRING),
            new Entry("coding-assignments", "Coding assignments", "/coding-assignments", Capability.VIEW_INTERVIEWS, HIRING),
            new Entry("interview-questions", "Interview questions", "/interview-questions", Capability.VIEW_INTERVIEWS, HIRING),
            new Entry("ai-interviews", "AI interviews", "/ai-interviews", Capability.VIEW_CANDIDATES, HIRING),
            new Entry("ai-reviews", "AI interview reviews", "/ai-reviews", Capability.REVIEW_AI_INTERVIEWS, HIRING),
            new Entry("tests", "Tests", "/tests", Capability.MANAGE_JOBS, HIRING),
            new Entry("approvals", "Approvals", "/approvals", Capability.VIEW_APPROVALS, HIRING),
            new Entry("reports", "Hiring brief", "/reports", Capability.VIEW_REPORTS, HIRING),
            new Entry("onboarding-dashboard", "Onboarding dashboard", "/onboarding/dashboard", Capability.MANAGE_ONBOARDING, ONBOARDING),
            new Entry("onboarding", "Onboarding", "/onboarding", Capability.MANAGE_ONBOARDING, ONBOARDING),
            new Entry("my-onboarding-tasks", "My onboarding tasks", "/onboarding/my-tasks", Capability.WORK_ONBOARDING_TASKS, ONBOARDING),
            new Entry("my-new-hires", "My new hires", "/onboarding/mentoring", Capability.MENTOR_NEW_HIRES, ONBOARDING),
            new Entry("onboarding-approvals", "Onboarding approvals", "/onboarding/approvals", Capability.SIGN_OFF_ONBOARDING, ONBOARDING),
            new Entry("onboarding-templates", "Onboarding templates", "/onboarding/templates", Capability.MANAGE_ONBOARDING, ONBOARDING),
            new Entry("onboarding-types", "Onboarding task types", "/onboarding/types", Capability.SIGN_OFF_ONBOARDING, ONBOARDING),
            new Entry("onboarding-handbook", "Onboarding handbook", "/onboarding/handbook", Capability.MANAGE_ONBOARDING, ONBOARDING),
            new Entry("admin-updates", "Admin updates", "/admin/updates", Capability.VIEW_ADMIN_UPDATES, ADMIN),
            new Entry("users", "Users", "/admin/users", Capability.MANAGE_USERS, ADMIN),
            new Entry("view-as", "View as", "/admin/view-as", Capability.MANAGE_USERS, ADMIN),
            new Entry("audit-log", "Audit log", "/admin/audit-log", Capability.VIEW_AUDIT_LOG, ADMIN),
            new Entry("platform-companies", "Companies", "/platform/companies", Capability.MANAGE_PLATFORM, PLATFORM));

    public List<NavItem> navigationFor(Set<Capability> capabilities) {
        return ENTRIES.stream()
                .filter(entry -> capabilities.contains(entry.capability()))
                .map(entry -> new NavItem(entry.key(), entry.label(), entry.path(), entry.module()))
                .toList();
    }
}
