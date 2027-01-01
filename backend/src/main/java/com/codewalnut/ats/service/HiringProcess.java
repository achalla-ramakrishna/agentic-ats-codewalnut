package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.StepMark;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * INT-60: the one hiring process. The order is {@link HiringStep}'s, after the résumé check; this says what passes a step without
 * anybody having to decide, and how long each may take.
 */
final class HiringProcess {

    /** Where everybody starts: nothing was sent, booked or said about them yet. */
    static final String RESUME = "RESUME";

    /** Of 100: from here on the score passes them, and nobody has to review it first. */
    static final int AI_PASS = 60;
    static final int CODE_PASS = 70;

    private static final List<HiringStep> BEFORE_THE_INTERVIEW = List.of(HiringStep.AI_INTERVIEW, HiringStep.CODING, HiringStep.CALL);

    private HiringProcess() {}

    /** How a step before the in person interview stands. */
    enum Stands { NOT_STARTED, UNDER_WAY, TO_DECIDE, PASSED }

    static Stands stands(Application a, Data d, HiringStep step) {
        StepStatus said = OpeningDashboardService.marked(d, a, step);
        if (said != null) {
            return said.opensNext() ? Stands.PASSED : Stands.TO_DECIDE;
        }
        return switch (step) {
            case AI_INTERVIEW -> aiInterview(a, d);
            case CODING -> coding(a, d);
            case CALL -> call(a, d);
            default -> throw new IllegalArgumentException("Only the steps before the in person interview");
        };
    }

    /** The first of them that isn't behind the candidate yet; null once they all are. */
    static HiringStep at(Application a, Data d) {
        return BEFORE_THE_INTERVIEW.stream().filter(s -> stands(a, d, s) != Stands.PASSED).findFirst().orElse(null);
    }

    /** Nothing was sent, booked or said about any step. */
    static boolean untouched(Application a, Data d) {
        return Stream.of(HiringStep.values()).allMatch(s -> OpeningDashboardService.marked(d, a, s) == null && !OpeningDashboardService.recorded(d, a, s));
    }

    private static Stands aiInterview(Application a, Data d) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        if (ai == null) {
            return Stands.NOT_STARTED;
        }
        if (!OpeningDashboardService.taken(ai) || ai.getEvaluation() != AssessmentInvite.Evaluation.DONE) {
            return Stands.UNDER_WAY;
        }
        TakeHome next = OpeningDashboardService.coding(d, a);
        return interviewPassed(a, d) || next != null && after(next.getSentAt(), ai.getSubmittedAt()) || arranged(a, d, ai.getSubmittedAt()) ? Stands.PASSED : Stands.TO_DECIDE;
    }

    /** A reviewer's word counts before the score. */
    static boolean interviewPassed(Application a, Data d) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        if (ai == null) {
            return false;
        }
        List<AiInterviewVerdict> said = d.verdicts().getOrDefault(ai.getId(), List.of());
        return said.isEmpty() ? ai.getAiScore() != null && ai.getAiScore() >= AI_PASS : OpeningDashboardService.selected(d, a);
    }

    /** A person's review counts before the score. */
    static boolean codePassed(Application a, Data d) {
        TakeHome h = OpeningDashboardService.coding(d, a);
        if (h == null) {
            return false;
        }
        if (TakeHome.REVIEWED.equals(h.getStatus())) {
            return "HIRE".equals(h.getVerdict()) || "MAYBE".equals(h.getVerdict());
        }
        Integer score = d.codeScores().get(h.getId());
        return h.getSubmittedAt() != null && score != null && score >= CODE_PASS;
    }

    private static Stands coding(Application a, Data d) {
        TakeHome h = OpeningDashboardService.coding(d, a);
        if (h == null) {
            return Stands.NOT_STARTED;
        }
        if (TakeHome.REVIEWED.equals(h.getStatus())) {
            return codePassed(a, d) ? Stands.PASSED : Stands.TO_DECIDE;
        }
        if (h.getSubmittedAt() == null) {
            return Stands.UNDER_WAY;
        }
        return codePassed(a, d) || arranged(a, d, h.getSubmittedAt()) ? Stands.PASSED
                : d.codeScores().get(h.getId()) == null ? Stands.UNDER_WAY : Stands.TO_DECIDE;
    }

    /** A call with a person counts before the AI Coffee Chat. A Coffee Chat nobody took in time holds nobody up: a person calls them. */
    private static Stands call(Application a, Data d) {
        if (OpeningDashboardService.started(d, a, InterviewRound.SCREENING)) {
            Interview i = OpeningDashboardService.interview(d, a, InterviewRound.SCREENING);
            if (i == null || i.getEndAt().isAfter(Instant.now()) || OpeningDashboardService.missed(d, i)) {
                return Stands.UNDER_WAY;
            }
            List<InterviewFeedback> said = OpeningDashboardService.feedback(d, a, InterviewRound.SCREENING);
            return (said.isEmpty() ? wentOn(a, d, i.getStartAt()) : AutopilotService.hire(said)) ? Stands.PASSED : Stands.TO_DECIDE;
        }
        AssessmentInvite chat = OpeningDashboardService.chat(d, a);
        if (chat == null || !OpeningDashboardService.taken(chat) && NextStep.over(chat, Instant.now())) {
            return Stands.NOT_STARTED;
        }
        return OpeningDashboardService.taken(chat) && chat.getEvaluation() == AssessmentInvite.Evaluation.DONE ? Stands.PASSED : Stands.UNDER_WAY;
    }

    /** Somebody asked for a meeting with them after this: whatever the score, the team went on with them. */
    private static boolean arranged(Application a, Data d, Instant result) {
        return Stream.concat(d.requests().getOrDefault(a.getId(), List.of()).stream().map(InterviewRequest::getCreatedAt),
                        d.interviews().values().stream().filter(i -> i.getRound() != null && i.getApplication().getId().equals(a.getId())
                                && i.getStatus() != com.codewalnut.ats.domain.InterviewStatus.CANCELLED).map(HiringProcess::booked))
                .anyMatch(at -> after(at, result));
    }

    /** One found in the calendar after it took place (INT-55) counts from that day. */
    private static Instant booked(Interview i) {
        return i.isFromCalendar() && i.getStartAt().isBefore(i.getCreatedAt()) ? i.getStartAt() : i.getCreatedAt();
    }

    /** Nobody wrote down how the call went, but they were sent a test after it. */
    private static boolean wentOn(Application a, Data d, Instant call) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        TakeHome h = OpeningDashboardService.coding(d, a);
        return ai != null && after(ai.getSentAt(), call) || h != null && after(h.getSentAt(), call);
    }

    private static boolean after(Instant at, Instant than) {
        return at != null && than != null && at.isAfter(than);
    }

    // ---- the day limits ----

    /**
     * How long a candidate has been where they are. since: the last thing that happened there. late: longer than the step may take, or
     * the candidate's own deadline went by. onCandidate: it is their answer that is missing.
     */
    record Clock(Instant since, boolean late, boolean onCandidate) {}

    /** The days a step may take: working days where CodeWalnut acts, all days where the candidate does. */
    static int limit(String place) {
        return switch (place) {
            case RESUME -> 7;
            case "AI_INTERVIEW", "CODING", "IN_PERSON" -> 3;
            default -> 2;
        };
    }

    /** What passes the step, who does it and how long it may take: one line on the page. */
    static String rule(String place) {
        return switch (place) {
            case RESUME -> "A match of " + StartOfDayService.GOOD_MATCH + "% or more goes on. Who sent no résumé is matched on their Naukri profile.";
            case "AI_INTERVIEW" -> "The candidate takes it by themselves. " + AI_PASS + " or more passes.";
            case "CODING" -> "The candidate writes it by themselves, and the AI scores it. " + CODE_PASS + " or more passes.";
            case "CALL" -> "You call everyone who passed both tests: can they explain their own code, and do pay and joining date fit?";
            case "IN_PERSON" -> "An interviewer meets them and says yes or no.";
            case "HR" -> "You agree pay and the joining date.";
            default -> "You send it once Finance has approved it.";
        } + " At most " + limit(place) + (List.of(RESUME, "AI_INTERVIEW", "CODING").contains(place) ? "" : " working") + " days.";
    }

    /**
     * Null while a meeting is coming up, and once they are out or have joined: nobody waits then.
     * emailed: when we last wrote to them; someone just asked for a résumé has the whole time again.
     */
    static Clock clock(Application a, Data d, Instant emailed, Instant now) {
        String at = OpeningDashboardService.place(a, d);
        if (at == null || d.interviews().values().stream().anyMatch(i -> i.getApplication().getId().equals(a.getId()) && i.getEndAt().isAfter(now)
                && i.getStatus() != com.codewalnut.ats.domain.InterviewStatus.CANCELLED)) {
            return null;
        }
        if (RESUME.equals(at)) {
            Instant since = latest(Stream.of(a.getCreatedAt(), emailed));
            return new Clock(since, since.isBefore(now.minus(java.time.Duration.ofDays(limit(RESUME)))), !d.fit().containsKey(a.getId()));
        }
        // A test they have: their own deadline counts, however long they were given.
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        if (HiringStep.AI_INTERVIEW.name().equals(at) && ai != null && !OpeningDashboardService.taken(ai)) {
            return new Clock(ai.getSentAt(), NextStep.over(ai, now), true);
        }
        TakeHome h = OpeningDashboardService.coding(d, a);
        if (HiringStep.CODING.name().equals(at) && h != null && h.getSubmittedAt() == null) {
            return new Clock(h.getSentAt(), h.getDueAt().isBefore(now), true);
        }
        InterviewRequest asked = d.requests().getOrDefault(a.getId(), List.of()).stream().filter(r -> r.getInterviewId() == null)
                .max(java.util.Comparator.comparing(InterviewRequest::getCreatedAt)).orElse(null);
        boolean onCandidate = asked != null && !InterviewRequest.WINDOWS_GIVEN.equals(asked.getStatus());
        Instant since = lastResult(a, d, now);
        return new Clock(since, workingDaysAfter(since, limit(at)).isBefore(LocalDate.ofInstant(now, OpeningDashboardService.INDIA)), onCandidate);
    }

    /** The last thing that happened with them. */
    static Instant lastResult(Application a, Data d, Instant now) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        TakeHome h = OpeningDashboardService.coding(d, a);
        return latest(Stream.of(
                Stream.of(a.getCreatedAt(), ai == null ? null : ai.getSubmittedAt(), h == null ? null : h.getSubmittedAt(), h == null ? null : h.getReviewedAt()),
                d.marks().getOrDefault(a.getId(), java.util.Map.of()).values().stream().map(StepMark::getMarkedAt),
                d.requests().getOrDefault(a.getId(), List.of()).stream().flatMap(r -> Stream.of(r.getCreatedAt(), r.getWindowsAt())),
                d.interviews().values().stream().filter(i -> i.getApplication().getId().equals(a.getId())).map(Interview::getEndAt),
                Stream.ofNullable(d.offers().get(a.getId())).map(com.codewalnut.ats.domain.Offer::getUpdatedAt)).flatMap(x -> x)
                .filter(at -> at == null || !at.isAfter(now)));
    }

    private static Instant latest(Stream<Instant> all) {
        return all.filter(Objects::nonNull).max(Instant::compareTo).orElse(Instant.EPOCH);
    }

    /** The last day of a limit of so many working days; the weekend doesn't count. */
    static LocalDate workingDaysAfter(Instant since, int days) {
        LocalDate day = LocalDate.ofInstant(since, OpeningDashboardService.INDIA);
        for (int left = days; left > 0;) {
            day = day.plusDays(1);
            if (day.getDayOfWeek() != DayOfWeek.SATURDAY && day.getDayOfWeek() != DayOfWeek.SUNDAY) {
                left--;
            }
        }
        return day;
    }

    /** What the hold says in the history. */
    static String heldBecause(String place) {
        return RESUME.equals(place) ? "No résumé within " + limit(RESUME) + " days" : "No answer before the deadline of the "
                + ("CODING".equals(place) ? "coding assignment" : "AI_INTERVIEW".equals(place) ? "AI interview" : "free times we asked for");
    }

    static Integer percent(Integer score, Integer most) {
        return score == null ? null : most == null || most == 0 ? score : Integer.valueOf(Math.round(100f * score / most));
    }
}
