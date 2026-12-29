package com.codewalnut.ats.service;

import com.codewalnut.ats.dto.NavItem;
import com.codewalnut.ats.security.Capability;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * The app's screens, filtered by what the user may see. An item without a parent is in the menu; one with a parent is
 * reached from that screen (ADR-0050), so each role's menu stays short. One person sees every module their roles allow
 * (ADR-0033). The server decides; the SPA only renders what it is given.
 */
@Service
public class NavigationService {

    private static final String HIRING = "HIRING";
    private static final String ONBOARDING = "ONBOARDING";
    private static final String ADMIN = "ADMIN";
    private static final String PLATFORM = "PLATFORM";

    public List<NavItem> navigationFor(Set<Capability> can) {
        List<NavItem> items = new ArrayList<>();
        hiring(can, items);
        onboarding(can, items);
        settings(can, items);
        return List.copyOf(items);
    }

    private static void hiring(Set<Capability> can, List<NavItem> items) {
        boolean team = can.contains(Capability.VIEW_CANDIDATES);
        boolean reviewer = can.contains(Capability.REVIEW_AI_INTERVIEWS);
        if (can.contains(Capability.VIEW_DASHBOARD)) {
            items.add(new NavItem("dashboard", "Home", "/", HIRING, null));
            if (!team) { // the hiring team asks on Candidates (ASK-10)
                items.add(new NavItem("ask", "Ask ATS", "/ask", HIRING, "dashboard"));
            }
        }
        if (can.contains(Capability.VIEW_JOBS)) {
            items.add(new NavItem("jobs", "Openings", "/jobs", HIRING, null));
        }
        if (team) {
            items.add(new NavItem("candidates", "Candidates", "/candidates", HIRING, null));
            items.add(new NavItem("workflow", "Emails and follow-ups", "/workflow", HIRING, "candidates"));
        }
        if (can.contains(Capability.MESSAGE_CANDIDATES)) {
            items.add(new NavItem("messages", "Messages", "/messages", HIRING, "candidates"));
        }
        if (can.contains(Capability.VIEW_INTERVIEWS)) {
            // Interviewers see the interviews they are on; HR also every HR round (INT-51).
            String label = team ? "Hiring steps" : can.contains(Capability.RUN_HR_ROUNDS) ? "HR interviews" : "My interviews";
            items.add(new NavItem("interviews", label, "/interviews", HIRING, null));
            items.add(new NavItem("interview-questions", "Interview questions", "/interview-questions", HIRING, "interviews"));
        }
        // A reviewer checks AI interviews and coding pull requests and never meets the candidate (AINT-21, ASMT-54).
        if (reviewer) {
            items.add(new NavItem("my-reviews", team ? "Reviews" : "My reviews", "/reviews", HIRING, team ? "interviews" : null));
        }
        // Reviewers have the coding pull requests under their reviews.
        if (can.contains(Capability.VIEW_INTERVIEWS) && !reviewer) {
            items.add(new NavItem("coding-assignments", "Coding assignments", "/coding-assignments", HIRING, "interviews"));
        }
        if (team) {
            items.add(new NavItem("ai-interviews", "AI interviews", "/ai-interviews", HIRING, "interviews"));
        }
        // HR makes offers, Finance approves them; both see only offers (OFR-10, OFR-11).
        if (can.contains(Capability.MANAGE_OFFERS) || can.contains(Capability.APPROVE_OFFERS)) {
            items.add(new NavItem("offers", can.contains(Capability.MANAGE_OFFERS) ? "Offers" : "Offer approvals", "/offers", HIRING,
                    team ? "candidates" : null));
        }
        if (can.contains(Capability.VIEW_CLIENTS)) {
            items.add(new NavItem("clients", "Clients", "/clients", HIRING, null));
        }
        if (can.contains(Capability.VIEW_REPORTS)) {
            items.add(new NavItem("reports", "Reports", "/reports", HIRING, null));
        }
        if (can.contains(Capability.MANAGE_JOBS)) {
            items.add(new NavItem("tests", "Tests and questions", "/tests", HIRING, hasSettings(can) ? "settings" : "jobs"));
        }
    }

    private static void onboarding(Set<Capability> can, List<NavItem> items) {
        if (can.contains(Capability.MANAGE_ONBOARDING)) {
            items.add(new NavItem("onboarding-dashboard", "Onboarding dashboard", "/onboarding/dashboard", ONBOARDING, null));
            items.add(new NavItem("onboarding", "Onboarding", "/onboarding", ONBOARDING, null));
        }
        if (can.contains(Capability.WORK_ONBOARDING_TASKS)) {
            items.add(new NavItem("my-onboarding-tasks", "My onboarding tasks", "/onboarding/my-tasks", ONBOARDING, null));
        }
        if (can.contains(Capability.MENTOR_NEW_HIRES)) {
            items.add(new NavItem("my-new-hires", "My new hires", "/onboarding/mentoring", ONBOARDING, null));
        }
        if (can.contains(Capability.SIGN_OFF_ONBOARDING)) {
            items.add(new NavItem("onboarding-approvals", "Onboarding approvals", "/onboarding/approvals", ONBOARDING, null));
        }
        if (can.contains(Capability.MANAGE_ONBOARDING)) {
            items.add(new NavItem("onboarding-templates", "Onboarding templates", "/onboarding/templates", ONBOARDING, null));
        }
        if (can.contains(Capability.SIGN_OFF_ONBOARDING)) {
            items.add(new NavItem("onboarding-types", "Onboarding task types", "/onboarding/types", ONBOARDING, null));
        }
        if (can.contains(Capability.MANAGE_ONBOARDING)) {
            items.add(new NavItem("onboarding-handbook", "Onboarding handbook", "/onboarding/handbook", ONBOARDING, null));
        }
    }

    private static boolean hasSettings(Set<Capability> can) {
        return can.contains(Capability.MANAGE_USERS) || can.contains(Capability.VIEW_AUDIT_LOG);
    }

    private static void settings(Set<Capability> can, List<NavItem> items) {
        String parent = hasSettings(can) ? "settings" : null;
        if (parent != null) {
            items.add(new NavItem("settings", "Settings", "/settings", ADMIN, null));
        }
        if (can.contains(Capability.MANAGE_USERS)) {
            items.add(new NavItem("users", "Users", "/admin/users", ADMIN, parent));
            items.add(new NavItem("view-as", "View as", "/admin/view-as", ADMIN, parent));
        }
        if (can.contains(Capability.VIEW_ADMIN_UPDATES)) {
            items.add(new NavItem("admin-updates", "Admin updates", "/admin/updates", ADMIN, parent));
        }
        if (can.contains(Capability.VIEW_AUDIT_LOG)) {
            items.add(new NavItem("audit-log", "Audit log", "/admin/audit-log", ADMIN, parent));
        }
        if (can.contains(Capability.MANAGE_PLATFORM)) {
            items.add(new NavItem("platform-companies", "Companies", "/platform/companies", PLATFORM, parent));
        }
    }
}
