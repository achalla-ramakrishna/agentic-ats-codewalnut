package com.codewalnut.ats.service;

import static com.codewalnut.ats.service.OpeningDashboardService.INDIA;
import static com.codewalnut.ats.service.OpeningDashboardService.OFFER;
import static com.codewalnut.ats.service.OpeningDashboardService.PLACES;

import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.Offer;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * PIPE-62: what is happening with a candidate, in one plain line: the step they are at (INT-56) and how it stands, such as
 * "Step 3 - Coding assignment: handed in, waiting for review". Never says anything about pay.
 */
final class Happening {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private Happening() {}

    /** score: the AI's score of the code that was handed in, such as "94/100"; null when there is none or the reader may not see it. */
    static String line(Application a, Data d, String score, Instant now) {
        if (a.getStage().current() == Stage.JOINED) {
            return "Joined";
        }
        if (a.getStage().isExit()) {
            String reached = reached(a, d);
            return a.getStage().getLabel() + (reached == null ? " before the first step" : " at " + name(reached));
        }
        String at = OpeningDashboardService.place(a, d);
        String how = HiringProcess.RESUME.equals(at) ? (d.fit().containsKey(a.getId()) ? "résumé match " + d.fit().get(a.getId()) + "%, AI interview not sent yet" : "no résumé read yet")
                : at.equals(OpeningDashboardService.nextStep(a, d)) ? toStart(at) + before(a, d, at) : OFFER.equals(at) ? offer(a, d) : underWay(a, d, at, score, now);
        return name(at) + ": " + how + alsoOpen(a, d, at, now);
    }

    /** "Step 3 - Coding assignment", as on every page. */
    static String name(String step) {
        return "Step " + (PLACES.indexOf(step) + 1) + " - " + (OFFER.equals(step) ? "Offer" : HiringProcess.RESUME.equals(step) ? "Résumé check" : HiringStep.valueOf(step).getLabel());
    }

    /** The furthest step that began for someone who is out. */
    private static String reached(Application a, Data d) {
        if (d.offers().containsKey(a.getId())) {
            return OFFER;
        }
        HiringStep[] all = HiringStep.values();
        for (int i = all.length - 1; i >= 0; i--) {
            if (OpeningDashboardService.decided(d, a, all[i]) != null || OpeningDashboardService.recorded(d, a, all[i])) {
                return all[i].name();
            }
        }
        return null;
    }

    private static String toStart(String step) {
        return "AI_INTERVIEW".equals(step) || "CODING".equals(step) ? "not sent yet" : "not booked yet";
    }

    /** What brought them here: " (AI interview passed, score 78)". */
    private static String before(Application a, Data d, String at) {
        for (HiringStep step : List.of(HiringStep.values()).reversed()) {
            if (step.name().equals(at)) {
                continue;
            }
            StepStatus mark = OpeningDashboardService.decided(d, a, step);
            if (mark == StepStatus.SKIPPED || mark == null && !done(a, d, step)) {
                continue;
            }
            return " (" + lower(step.getLabel()) + " " + (mark != null ? lower(mark.getLabel()) : outcome(a, d, step)) + ")";
        }
        return "";
    }

    /** It took place and has a result; a link nobody used or a meeting without feedback brought nobody further. */
    private static boolean done(Application a, Data d, HiringStep step) {
        return switch (step) {
            case CALL -> OpeningDashboardService.started(d, a, InterviewRound.SCREENING)
                    ? AutopilotService.hire(OpeningDashboardService.feedback(d, a, InterviewRound.SCREENING)) : OpeningDashboardService.taken(OpeningDashboardService.chat(d, a));
            case AI_INTERVIEW -> OpeningDashboardService.taken(OpeningDashboardService.ai(d, a));
            case CODING -> {
                TakeHome h = OpeningDashboardService.coding(d, a);
                yield h != null && (TakeHome.REVIEWED.equals(h.getStatus()) || HiringProcess.stands(a, d, step) == HiringProcess.Stands.PASSED);
            }
            case IN_PERSON -> AutopilotService.hire(OpeningDashboardService.feedback(d, a, InterviewRound.IN_PERSON));
            case HR -> AutopilotService.hire(OpeningDashboardService.feedback(d, a, InterviewRound.HR));
        };
    }

    private static String outcome(Application a, Data d, HiringStep step) {
        return switch (step) {
            case CALL -> OpeningDashboardService.started(d, a, InterviewRound.SCREENING) ? "accepted" : "taken with the AI"
                    + points(OpeningDashboardService.chat(d, a));
            case AI_INTERVIEW -> (HiringProcess.stands(a, d, step) == HiringProcess.Stands.PASSED ? "passed" : "taken") + points(OpeningDashboardService.ai(d, a));
            case CODING -> {
                TakeHome h = OpeningDashboardService.coding(d, a);
                yield h.getVerdict() != null ? lower(h.verdictLabel()) : d.codeScores().containsKey(h.getId()) ? "handed in, coding score " + d.codeScores().get(h.getId()) : "handed in";
            }
            case IN_PERSON, HR -> "accepted";
        };
    }

    private static String points(AssessmentInvite i) {
        return i == null || i.getAiScore() == null ? "" : ", score " + i.getAiScore();
    }

    private static String offer(Application a, Data d) {
        Offer o = d.offers().get(a.getId());
        return o != null ? lower(o.getStatus().getLabel()) : a.getStage().current() == Stage.OFFER_SENT ? "sent" : "not made yet" + before(a, d, OFFER);
    }

    private static String underWay(Application a, Data d, String at, String score, Instant now) {
        StepStatus mark = OpeningDashboardService.decided(d, a, HiringStep.valueOf(at));
        if (mark != null) {
            return lower(mark.getLabel()) + (mark.opensNext() ? "" : ", someone has to decide");
        }
        return switch (HiringStep.valueOf(at)) {
            case CALL -> OpeningDashboardService.started(d, a, InterviewRound.SCREENING) ? round(a, d, InterviewRound.SCREENING, now)
                    : "AI Coffee Chat " + invite(d, OpeningDashboardService.chat(d, a), now);
            case AI_INTERVIEW -> invite(d, OpeningDashboardService.ai(d, a), now);
            case CODING -> coding(OpeningDashboardService.coding(d, a), score, now);
            case IN_PERSON -> OpeningDashboardService.started(d, a, InterviewRound.IN_PERSON) ? round(a, d, InterviewRound.IN_PERSON, now)
                    : lower(a.getStage().current().getLabel()) + ", someone has to decide what is next";
            case HR -> round(a, d, InterviewRound.HR, now);
        };
    }

    private static String round(Application a, Data d, InterviewRound round, Instant now) {
        InterviewRequest r = OpeningDashboardService.request(d, a, round);
        Interview i = OpeningDashboardService.interview(d, a, round);
        if (i == null) {
            return r != null && InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus()) ? "the candidate gave their free times, not booked yet"
                    : "asked the candidate for times, no answer yet";
        }
        if (i.getStartAt().isAfter(now)) {
            return "booked for " + time(i.getStartAt()) + switch (i.getCandidateReply() == null ? "" : i.getCandidateReply()) {
                case "accepted" -> ", the candidate accepted";
                case "declined" -> ", but the candidate declined";
                case "needsAction" -> ", the candidate hasn't answered the invite yet";
                default -> "";
            };
        }
        List<InterviewFeedback> said = OpeningDashboardService.feedback(d, a, round);
        if (!said.isEmpty()) {
            return AutopilotService.hire(said) ? "accepted" : "not accepted, someone has to decide";
        }
        if (OpeningDashboardService.missed(d, i)) {
            boolean candidate = d.feedback().getOrDefault(i.getId(), List.of()).stream()
                    .anyMatch(f -> f.getAttendance() == InterviewFeedback.Attendance.CANDIDATE_NO_SHOW);
            return (candidate ? "the candidate didn't join on " : i.nobodyJoined() ? "nobody joined on " : "it didn't take place on ") + day(i.getStartAt())
                    + ", no new time booked";
        }
        return i.getEndAt().isAfter(now) ? "on now" : (i.getJoined() == null ? "it was booked for " : "took place on ") + day(i.getStartAt()) + ", no feedback yet";
    }

    private static String invite(Data d, AssessmentInvite i, Instant now) {
        boolean over = i.getStatus() == AssessmentInvite.Status.EXPIRED || i.getDueAt() != null && i.getDueAt().isBefore(now);
        return switch (i.getStatus()) {
            case SUBMITTED -> {
                if (i.getEvaluation() != AssessmentInvite.Evaluation.DONE) {
                    yield "taken, being scored";
                }
                List<AiInterviewVerdict> said = d.verdicts().getOrDefault(i.getId(), List.of());
                yield "taken" + points(i) + (i.getAssessment().getFormat() == Assessment.Format.CALL ? "" : said.isEmpty()
                        ? (i.getAiScore() != null && i.getAiScore() < HiringProcess.AI_PASS ? ", below " + HiringProcess.AI_PASS + ", someone has to decide" : ", waiting for review")
                        : ", reviewed as " + said.stream().map(v -> v.getDecision().label()).distinct().collect(Collectors.joining(" and "))
                                + ", someone has to decide");
            }
            case STARTED -> "started, not finished";
            default -> over ? "not taken" + (i.getDueAt() == null ? "" : ", the link ended on " + day(i.getDueAt()))
                    : "sent, not started yet" + (i.getDueAt() == null ? "" : ", due " + day(i.getDueAt()));
        };
    }

    private static String coding(TakeHome h, String score, Instant now) {
        return switch (h.getStatus()) {
            case TakeHome.REVIEWED -> "reviewed" + (h.getVerdict() == null ? "" : " as " + h.verdictLabel()) + ", someone has to decide";
            case TakeHome.SUBMITTED -> "handed in" + (score == null ? ", waiting for review" : ", coding score " + score + ", below " + HiringProcess.CODE_PASS + ", someone has to decide");
            default -> h.getDueAt().isBefore(now) ? "not handed in, it was due " + day(h.getDueAt()) : "sent, not handed in yet, due " + day(h.getDueAt());
        };
    }

    /** Something from an earlier step that is still open, or an assignment somebody emailed that nobody answered. */
    private static String alsoOpen(Application a, Data d, String at, Instant now) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        if ("CODING".equals(at) && ai != null && !OpeningDashboardService.taken(ai) && OpeningDashboardService.marked(d, a, HiringStep.AI_INTERVIEW) == null) {
            return "; AI interview " + invite(d, ai, now);
        }
        TakeHome h = OpeningDashboardService.coding(d, a);
        HiringProcess.Stands call = PLACES.indexOf(at) < PLACES.indexOf("CALL") ? HiringProcess.stands(a, d, HiringStep.CALL) : null;
        if (h == null && OpeningDashboardService.started(d, a, InterviewRound.SCREENING) && OpeningDashboardService.decided(d, a, HiringStep.CALL) == null
                && (call == HiringProcess.Stands.UNDER_WAY || call == HiringProcess.Stands.TO_DECIDE)) {
            return "; 15 min call " + round(a, d, InterviewRound.SCREENING, now);
        }
        if ("AI_INTERVIEW".equals(at) && h != null && OpeningDashboardService.marked(d, a, HiringStep.CODING) == null) {
            Integer code = d.codeScores().get(h.getId());
            return "; coding assignment " + (h.getSubmittedAt() != null ? "handed in" + (code == null ? "" : ", coding score " + code) : coding(h, null, now));
        }
        if (PLACES.indexOf(at) < PLACES.indexOf("CODING") && h == null) {
            return d.coding().getOrDefault(a.getId(), List.of()).stream().map(TakeHome::getSentAt).max(Instant::compareTo)
                    .map(sent -> "; coding assignment emailed on " + day(sent) + ", nothing handed in").orElse("");
        }
        return "";
    }

    private static String day(Instant at) {
        return DAY.format(at.atZone(INDIA));
    }

    private static String time(Instant at) {
        return day(at) + ", " + TIME.format(at.atZone(INDIA)).toLowerCase(Locale.ENGLISH);
    }

    /** "In person interview" goes on in the middle of a sentence; "AI interview" and "HR round" stay as they are. */
    private static String lower(String text) {
        return text.length() > 1 && Character.isUpperCase(text.charAt(1)) ? text : text.substring(0, 1).toLowerCase(Locale.ENGLISH) + text.substring(1);
    }
}
