package com.codewalnut.ats.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** ONB-41: the Onboarding Autopilot's rules, log and run result. */
public final class OnboardingAutopilotDtos {

    private OnboardingAutopilotDtos() {}

    public record Rules(boolean enabled, int remindBeforeDays, int escalateAfterDays, List<String> escalateTo, boolean nudgeNewHire,
            int approvalAfterHours, boolean inductionFollowup, int day1Days, List<String> notifyEmails, Integer followUpDays) {

        public static Rules defaults(String me) {
            return new Rules(false, 2, 2, List.of(), true, 24, true, 2, me == null ? List.of() : List.of(me), 1);
        }
    }

    public record ActionView(UUID id, UUID packetId, String newHireName, String kind, String label, String status, String detail,
            Instant createdAt) {}

    /** account: the connected Autopilot Google account (shared with the hiring Autopilot), or null. */
    public record Panel(Rules rules, String ownerEmail, String account, List<ActionView> recent) {}

    public record RunResult(int sent, int failed, String message) {}
}
