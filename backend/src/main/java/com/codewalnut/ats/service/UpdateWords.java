package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** PIPE-68: how a candidate stands, in the few words a daily update has room for. Never a score: an agency reads these too. */
final class UpdateWords {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH);
    private static final String UNDER_REVIEW = "Under review";

    private UpdateWords() {}

    /** agency: it reads that somebody is under review, not that a step went badly and nobody decided yet. */
    static String status(Application a, Data d, boolean agency, Instant now) {
        Stage stage = a.getStage().current();
        if (a.getStage().isExit() || stage == Stage.JOINED) {
            return a.getStage().getLabel();
        }
        String at = OpeningDashboardService.place(a, d);
        if (OpeningDashboardService.OFFER.equals(at)) {
            return "Offer stage";
        }
        boolean fresh = HiringProcess.RESUME.equals(at);
        HiringStep step = fresh ? HiringStep.AI_INTERVIEW : HiringStep.valueOf(at);
        TakeHome open = OpeningDashboardService.marked(d, a, HiringStep.CODING) == null ? NextStep.open(a, d) : null;
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        boolean aiSent = ai != null && !OpeningDashboardService.taken(ai) && !NextStep.over(ai, now) && OpeningDashboardService.marked(d, a, HiringStep.AI_INTERVIEW) == null;
        boolean toStart = fresh || at.equals(OpeningDashboardService.nextStep(a, d));
        // Some are sent both at once, and some before anybody called them.
        if (step == HiringStep.AI_INTERVIEW || step == HiringStep.CODING || step == HiringStep.CALL && toStart) {
            if (open != null) {
                String work = "coding assignment " + waits(open, now);
                if (aiSent) {
                    return ("AI interview sent, " + work).replace(" sent, coding assignment sent", " and coding assignment sent");
                }
                if (ai != null && OpeningDashboardService.taken(ai) && OpeningDashboardService.marked(d, a, HiringStep.AI_INTERVIEW) == null) {
                    return "AI interview done, " + work;
                }
                if (toStart) {
                    return capital(work);
                }
            } else if (toStart && aiSent) {
                return "AI interview sent";
            }
        }
        if (toStart && step.compareTo(HiringStep.CALL) < 0) {
            // What they did out of turn says more than what comes next.
            TakeHome work = OpeningDashboardService.coding(d, a);
            if (step == HiringStep.AI_INTERVIEW && work != null && work.getSubmittedAt() != null && OpeningDashboardService.marked(d, a, HiringStep.CODING) == null) {
                return coding(work, now);
            }
            HiringProcess.Stands call = HiringProcess.stands(a, d, HiringStep.CALL);
            if (OpeningDashboardService.started(d, a, InterviewRound.SCREENING) && OpeningDashboardService.marked(d, a, HiringStep.CALL) == null
                    && (call == HiringProcess.Stands.UNDER_WAY || call == HiringProcess.Stands.TO_DECIDE)) {
                return round(a, d, InterviewRound.SCREENING, now);
            }
        }
        if (toStart) {
            return fresh ? "New profile" : "Ready for the " + name(step);
        }
        StepStatus mark = OpeningDashboardService.decided(d, a, step);
        if (mark == StepStatus.NOT_PASSED) {
            return agency ? UNDER_REVIEW : StepStatus.NOT_PASSED.getLabel();
        }
        return switch (step) {
            case CALL -> OpeningDashboardService.started(d, a, InterviewRound.SCREENING) ? round(a, d, InterviewRound.SCREENING, now)
                    : test(OpeningDashboardService.chat(d, a), "AI Coffee Chat", now);
            case AI_INTERVIEW -> test(ai, "AI interview", now);
            case CODING -> coding(OpeningDashboardService.coding(d, a), now);
            case IN_PERSON -> OpeningDashboardService.started(d, a, InterviewRound.IN_PERSON) ? round(a, d, InterviewRound.IN_PERSON, now) : UNDER_REVIEW;
            case HR -> round(a, d, InterviewRound.HR, now);
        };
    }

    private static String round(Application a, Data d, InterviewRound round, Instant now) {
        String name = OpeningDashboardService.roundName(round);
        Interview i = OpeningDashboardService.interview(d, a, round);
        return i == null ? "Asked for free times for the " + name
                : i.getEndAt().isAfter(now) ? capital(name) + " on " + TIME.format(i.getStartAt().atZone(DayProgressService.INDIA))
                : capital(name) + (OpeningDashboardService.missed(d, i) ? " didn't take place" : " done");
    }

    private static String test(AssessmentInvite i, String name, Instant now) {
        return name + (OpeningDashboardService.taken(i) ? " done" : i.getStatus() == AssessmentInvite.Status.STARTED ? " started"
                : NextStep.over(i, now) ? " not taken, the link ended" : " sent");
    }

    private static String coding(TakeHome h, Instant now) {
        return "Coding assignment " + (h.getSubmittedAt() != null ? "received" : waits(h, now));
    }

    /** One that went out from somebody's own mailbox has no date we know of. */
    private static String waits(TakeHome h, Instant now) {
        return !h.isUnanswered() && h.getDueAt().isBefore(now) ? "overdue" : "sent";
    }

    /** For a colleague: the tracker says "You" to whoever opens it, an email must say who that is. */
    static String nextForColleague(List<String> next) {
        return next.isEmpty() ? "None" : next.stream().map(n -> n.startsWith("You decide:") ? "Hiring team decides:" + n.substring(11)
                : n.startsWith("You:") ? "Hiring team:" + n.substring(4) : n).collect(Collectors.joining("\n"));
    }

    /** For an agency: what the candidate has to do and what is arranged, and nothing about a decision that is still open or who takes it. */
    static String nextForAgency(List<String> next) {
        return next.isEmpty() ? "None" : next.stream().map(n -> {
            boolean open = n.contains("reject") || n.contains("decide");
            return n.startsWith("Candidate:") || n.matches(".* on \\d{1,2} \\w{3}, .*") && !n.contains(":" + " ") ? n
                    : n.startsWith("You:") && !open ? "CodeWalnut:" + n.substring(4) : "CodeWalnut: decide on the next step";
        }).distinct().collect(Collectors.joining("\n"));
    }

    /**
     * The colour of a status (PIPE-69): STOP, rejected or out; WAIT, somebody has to act or they are in the talent pool; DATE, a meeting is booked;
     * GOOD, work came in or a step was passed; WORK, under way; PLAIN, nothing said. Read from the words, as they can be changed by hand.
     */
    static String tone(String status) {
        String s = status == null ? "" : status.strip().toLowerCase(Locale.ENGLISH);
        return s.isEmpty() ? "PLAIN" : s.matches(".*(reject|withdrawn|not selected|not passed|no show).*") ? "STOP"
                : s.matches(".*(hold|talent pool|overdue|ended|didn't take place|under review|waiting|pending|decision).*|.* (done|completed)") ? "WAIT"
                : s.matches(".* on \\d{1,2} [a-z]{3}.*") ? "DATE"
                : s.matches(".*(received|handed in|ready|passed|selected|offer|joined).*") ? "GOOD" : "WORK";
    }

    private static String name(HiringStep step) {
        return switch (step) {
            case CALL -> "15 min call";
            case AI_INTERVIEW -> "AI interview";
            case CODING -> "coding assignment";
            case IN_PERSON -> "in person interview";
            case HR -> "HR round";
        };
    }

    private static String capital(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
