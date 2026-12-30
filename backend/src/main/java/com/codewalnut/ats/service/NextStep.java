package com.codewalnut.ats.service;

import static com.codewalnut.ats.service.OpeningDashboardService.INDIA;
import static com.codewalnut.ats.service.OpeningDashboardService.OFFER;

import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.Offer;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * PIPE-66: what has to happen next with a candidate and who does it, in plain words: "Candidate: take the AI interview by 2 Jan" or
 * "You decide: HR round or reject". "You" is the hiring team. Never says anything about pay.
 */
final class NextStep {

    /** The code that was handed in can't be opened. emailed: when somebody last emailed the candidate after that; null: not since. */
    record Closed(Instant emailed) {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH);
    private static final String AGAIN = "You: reject, or go on anyway";

    private NextStep() {}

    /**
     * The next thing first, then what the candidate still has to do besides it. Empty once they are out or have joined.
     * asked: the step the hiring team is asked to say how it went; null: none.
     */
    static List<String> of(Application a, Data d, HiringStep asked, Closed closed, Instant now) {
        String at = OpeningDashboardService.place(a, d);
        if (at == null) {
            return List.of();
        }
        if (asked == null && OFFER.equals(at)) {
            return List.of(offer(a, d));
        }
        HiringStep step = asked != null ? asked : HiringStep.valueOf(at);
        boolean toStart = asked == null && at.equals(OpeningDashboardService.nextStep(a, d));
        // An assignment that went out by email isn't sent again.
        String next = toStart ? (step == HiringStep.CODING && open(a, d) != null ? null : start(step)) : underWay(a, d, step, asked != null, closed, now);
        return AGAIN.equals(next) ? List.of(next) : Stream.concat(Stream.ofNullable(next), alsoOpen(a, d, step, toStart, now).stream()).distinct().toList();
    }

    private static String start(HiringStep step) {
        return switch (step) {
            case CALL -> "You: arrange the 15 min call";
            case AI_INTERVIEW -> "You: send the AI interview";
            case CODING -> "You: send the coding assignment";
            case IN_PERSON -> "You: book the in person interview";
            case HR -> "HR: book the HR round";
        };
    }

    private static String offer(Application a, Data d) {
        Offer o = d.offers().get(a.getId());
        if (o == null) {
            return a.getStage().current() == Stage.OFFER_SENT ? "Candidate: answer the offer" : "HR: make the offer";
        }
        return switch (o.getStatus()) {
            case DRAFT, SENT_BACK -> "HR: finish the offer for Finance";
            case WITH_FINANCE -> "Finance: approve the offer";
            case APPROVED -> "HR: send the offer";
            case SENT -> "Candidate: answer the offer";
            case ACCEPTED -> "HR: start the onboarding";
            case DECLINED -> "You: decide what to do, the offer was declined";
            case WITHDRAWN -> "HR: make the offer";
        };
    }

    private static String underWay(Application a, Data d, HiringStep step, boolean asked, Closed closed, Instant now) {
        StepStatus mark = OpeningDashboardService.decided(d, a, step);
        if (mark == StepStatus.NOT_PASSED) {
            return AGAIN;
        }
        return switch (step) {
            case CALL -> OpeningDashboardService.started(d, a, InterviewRound.SCREENING) ? round(a, d, step, InterviewRound.SCREENING, asked, now)
                    : aiInterview(a, d, step, OpeningDashboardService.chat(d, a), "the AI Coffee Chat", asked, now);
            case AI_INTERVIEW -> aiInterview(a, d, step, OpeningDashboardService.ai(d, a), "the AI interview", asked, now);
            case CODING -> coding(a, d, OpeningDashboardService.coding(d, a), asked, closed, now);
            case IN_PERSON -> round(a, d, step, InterviewRound.IN_PERSON, asked, now);
            case HR -> round(a, d, step, InterviewRound.HR, asked, now);
        };
    }

    private static String round(Application a, Data d, HiringStep step, InterviewRound round, boolean asked, Instant now) {
        String name = OpeningDashboardService.roundName(round);
        InterviewRequest r = OpeningDashboardService.request(d, a, round);
        Interview i = OpeningDashboardService.interview(d, a, round);
        if (i == null) {
            return r == null ? decide(a, d, step) : InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus()) ? "You: book the " + name + ", the candidate gave free times"
                    : "Candidate: send free times for the " + name;
        }
        if (i.getStartAt().isAfter(now)) {
            return "declined".equals(i.getCandidateReply()) ? "You: find a new time for the " + name + ", the candidate declined"
                    : Character.toUpperCase(name.charAt(0)) + name.substring(1) + " on " + TIME.format(i.getStartAt().atZone(INDIA));
        }
        if (OpeningDashboardService.missed(d, i)) {
            return "You: book a new time for the " + name;
        }
        boolean said = !OpeningDashboardService.feedback(d, a, round).isEmpty();
        return said ? AGAIN : asked || round == InterviewRound.SCREENING ? decide(a, d, step) : "Interviewer: say how the " + name + " went";
    }

    private static String aiInterview(Application a, Data d, HiringStep step, AssessmentInvite i, String name, boolean asked, Instant now) {
        if (!OpeningDashboardService.taken(i)) {
            boolean started = i.getStatus() == AssessmentInvite.Status.STARTED;
            return !started && over(i, now) ? "You: send " + name + " again, or reject. The link ended" + (i.getDueAt() == null ? "" : " on " + day(i.getDueAt()))
                    : "Candidate: " + (started ? "finish " : "take ") + name + (i.getDueAt() == null ? "" : " by " + day(i.getDueAt()));
        }
        if (i.getEvaluation() != AssessmentInvite.Evaluation.DONE) {
            return "Wait for the score of " + name;
        }
        boolean reviewed = !d.verdicts().getOrDefault(i.getId(), List.of()).isEmpty();
        return asked || reviewed || i.getAssignedReviewerEmail() == null ? decide(a, d, step) : who(i.getAssignedReviewerEmail()) + ": review " + name;
    }

    private static boolean over(AssessmentInvite i, Instant now) {
        return i.getStatus() == AssessmentInvite.Status.EXPIRED || i.getDueAt() != null && i.getDueAt().isBefore(now);
    }

    private static String coding(Application a, Data d, TakeHome h, boolean asked, Closed closed, Instant now) {
        if (TakeHome.REVIEWED.equals(h.getStatus())) {
            return AGAIN;
        }
        if (h.getSubmittedAt() == null) {
            return h.getDueAt().isBefore(now) ? "You: remind the candidate or reject. The coding assignment was due on " + day(h.getDueAt())
                    : "Candidate: hand in the coding assignment by " + day(h.getDueAt());
        }
        if (closed != null) {
            return closed.emailed() == null ? "You: ask the candidate to make the code public"
                    : "Candidate: make the code public. Last emailed on " + day(closed.emailed());
        }
        return asked || h.getReviewerEmail() == null ? decide(a, d, HiringStep.CODING) : who(h.getReviewerEmail()) + ": review the code";
    }

    /** The first step after this one that isn't behind them yet, or no. */
    private static String decide(Application a, Data d, HiringStep step) {
        String then = Stream.of(HiringStep.values()).filter(s -> s.compareTo(step) > 0 && !behind(a, d, s)).findFirst()
                .map(s -> switch (s) {
                    case CALL -> "15 min call";
                    case AI_INTERVIEW -> "AI interview";
                    case CODING -> "coding assignment";
                    case IN_PERSON -> "in person interview";
                    case HR -> "HR round";
                }).orElse("offer");
        return "You decide: " + then + " or reject";
    }

    private static boolean behind(Application a, Data d, HiringStep step) {
        if (OpeningDashboardService.marked(d, a, step) != null) {
            return true;
        }
        TakeHome h = OpeningDashboardService.coding(d, a);
        return switch (step) {
            case AI_INTERVIEW -> OpeningDashboardService.taken(OpeningDashboardService.ai(d, a));
            case CODING -> h != null && h.getSubmittedAt() != null;
            default -> false;
        };
    }

    /** The AI interview or the assignment, when they have it already and are asked about another step. */
    private static List<String> alsoOpen(Application a, Data d, HiringStep step, boolean toStart, Instant now) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        TakeHome h = open(a, d);
        boolean before = step.compareTo(HiringStep.CODING) < 0 || step == HiringStep.CODING && toStart;
        return Stream.of(
                step.compareTo(HiringStep.CODING) <= 0 && step != HiringStep.AI_INTERVIEW && ai != null && !OpeningDashboardService.taken(ai) && !over(ai, now)
                        && OpeningDashboardService.marked(d, a, HiringStep.AI_INTERVIEW) == null
                        ? "Candidate: take the AI interview" + (ai.getDueAt() == null ? "" : " by " + day(ai.getDueAt())) : "",
                before && h != null && OpeningDashboardService.marked(d, a, HiringStep.CODING) == null
                        ? "Candidate: hand in the coding assignment" + (h.isUnanswered() ? ", emailed on " + day(h.getSentAt()) : " by " + day(h.getDueAt())) : "")
                .filter(s -> !s.isEmpty()).toList();
    }

    /** The assignment they have and didn't hand in yet; null: none, or something was handed in. */
    private static TakeHome open(Application a, Data d) {
        TakeHome h = OpeningDashboardService.coding(d, a);
        return h != null ? (h.getSubmittedAt() == null && !TakeHome.REVIEWED.equals(h.getStatus()) ? h : null)
                : d.coding().getOrDefault(a.getId(), List.of()).stream().filter(TakeHome::isUnanswered).max(Comparator.comparing(TakeHome::getSentAt)).orElse(null);
    }

    private static String who(String email) {
        String name = email.split("@")[0];
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static String day(Instant at) {
        return DAY.format(at.atZone(INDIA));
    }
}
