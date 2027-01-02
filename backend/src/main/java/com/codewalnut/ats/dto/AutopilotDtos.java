package com.codewalnut.ats.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** PIPE-43: the hiring Autopilot. */
public final class AutopilotDtos {

    private AutopilotDtos() {}

    /** fixedProcess (INT-61): Scout runs the hiring process up to the 15 min call, and none of the other rules count. */
    public record Rules(boolean enabled, boolean fixedProcess, @Min(0) @Max(100) int resumeMin, @Min(0) @Max(100) int chatMin,
            @Min(0) @Max(100) int interviewMin, @Min(0) @Max(100) int rejectBelow, boolean coffeeChat, boolean aiInterview,
            boolean needReviewer, @Size(max = 10) List<String> reviewers, @Size(max = 30) String codingTemplate, @Size(max = 100) String codingRevision,
            @Size(max = 254) String codingReviewer, @Size(max = 10) List<String> interviewers, @Size(max = 30) List<SkillRoute> skillMap,
            @Size(max = 254) String fallbackInterviewer, @Size(max = 254) String schedulerEmail,
            @Min(15) @Max(120) int interviewMinutes, @Min(1) @Max(3) int interviewersPerInterview, boolean pickBySkill, @Min(0) @Max(14) int remindAfterDays, boolean rejectEnabled, boolean rejectAsk, @Size(max = 10) List<String> notifyEmails,
            @Size(max = 10) List<String> evaluationTo, @Size(max = 10) List<String> hireTo) {}

    /** PIPE-47: one row of the personal-interview table: this skill → this interviewer. */
    public record SkillRoute(@Size(max = 60) String skill, @Size(max = 254) String email) {}

    public record Action(UUID id, UUID applicationId, String candidateName, String kind, String label, String status, String detail,
            Instant createdAt) {}

    /** accountEmail: the Google account it sends from (null = none connected yet). */
    public record View(UUID jobId, Rules rules, String ownerEmail, String accountEmail, boolean canConnect, List<Action> proposals,
            List<Action> activity, String lastRun) {}

    /** INT-61: what Scout would do now, or did today. names: a few of them. */
    public record Doing(String kind, String label, int count, List<String> names) {}

    /** INT-60: what passes a step and how long it may take. step: its key. */
    public record StepRule(String step, String text) {}

    /** INT-61: one candidate Scout would do something for; why: what decides it, null where the step says it all. */
    public record Who(UUID applicationId, String name, String why) {}

    public record Planned(String kind, String label, List<Who> who) {}

    /** doing: everyone it would do something for. emails: how many of it send something, at most perDay of them a day. rules: of every step, in order. */
    public record Preview(List<Planned> doing, int emails, int perDay, List<StepRule> rules) {}

    public record RunResult(int done, int proposed, int failed, String message) {}
}
