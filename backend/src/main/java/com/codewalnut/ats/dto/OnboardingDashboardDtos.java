package com.codewalnut.ats.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The onboarding dashboard (ONB-15): how much onboarding is complete, and what is stuck. */
public final class OnboardingDashboardDtos {

    private OnboardingDashboardDtos() {}

    public record Dashboard(
            Overall overall, List<HireProgress> joiningSoon, List<HireProgress> atRisk, TimeToOnboard timeToOnboard,
            List<Bottleneck> byCategory, List<OwnerLoad> byOwner, List<ClientProgress> byClient, Induction induction) {}

    /** The Induction Program across active packets (ONB-33). */
    public record Induction(int hires, int sessions, int held, int done, int percentComplete, int quizzesPassed,
            int quizzes, Integer averageQuizScore, int exercisesAccepted, int exercises, int reviewsWaiting,
            int notScheduled, List<HireInduction> people, List<ModuleStat> modules) {}

    /** One hire's induction; next: the next session, or what needs doing. behind: sessions left exceed days left. */
    public record HireInduction(UUID packetId, String newHireName, String clientName, LocalDate joiningDate,
            int sessions, int held, int done, int quizzesPassed, int quizzes, int exercisesAccepted, int exercises,
            int percent, String next, boolean behind) {}

    /** One session name across hires: where people struggle (low quiz scores, exercises sent back). */
    public record ModuleStat(String title, int hires, int done, Integer averageQuizScore, int retries, int sentBack,
            int reviewsWaiting) {}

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
