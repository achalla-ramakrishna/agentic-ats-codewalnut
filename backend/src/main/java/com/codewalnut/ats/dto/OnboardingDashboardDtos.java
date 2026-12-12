package com.codewalnut.ats.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The onboarding dashboard (ONB-15): how much onboarding is complete, and what is stuck. */
public final class OnboardingDashboardDtos {

    private OnboardingDashboardDtos() {}

    public record Dashboard(
            Overall overall, List<HireProgress> joiningSoon, List<HireProgress> atRisk, TimeToOnboard timeToOnboard,
            List<Bottleneck> byCategory, List<OwnerLoad> byOwner, List<ClientProgress> byClient) {}

    /** Across active packets: finished tasks (done or not needed) over all tasks. */
    public record Overall(int activePackets, int tasks, int finishedTasks, int percentComplete, int overdueTasks,
            int unassignedTasks, int completedLast30Days) {}

    /**
     * One hire. {@code behind}: their percent is below where it should be for the days left (straight line from the
     * packet's start to the day before joining). {@code reason}: why they are at risk, in plain words.
     */
    public record HireProgress(UUID packetId, String newHireName, String jobTitle, String clientName,
            LocalDate joiningDate, long daysToJoin, int percentComplete, int openTasks, int overdueTasks,
            boolean behind, String reason) {}

    /** Completed packets in the last 90 days: days from start to the last task done. */
    public record TimeToOnboard(int completedPackets, Double medianDays, Double fastestDays, Double slowestDays) {}

    public record Bottleneck(String category, String label, int openTasks, int overdueTasks, Double averageDaysToFinish) {}

    public record OwnerLoad(UUID userId, String name, String email, int openTasks, int overdueTasks) {}

    public record ClientProgress(String clientName, int activePackets, int percentComplete, int overdueTasks) {}
}
