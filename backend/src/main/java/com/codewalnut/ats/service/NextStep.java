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
import com.codewalnut.ats.dto.HomeDtos.DayAction;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * PIPE-66: what has to happen next with a candidate and who does it, in plain words: "Candidate: take the AI interview by 2 Jan" or
 * "You decide: HR round or reject". "You" is the hiring team. Never says anything about pay. PIPE-72: and the button that does it.
 */
final class NextStep {

    /** The code that was handed in can't be opened. emailed: when somebody last emailed the candidate after that; null: not since. */
    record Closed(Instant emailed) {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH);

    /**
     * text: what has to happen and who does it. action: the words on the button that does it, null: nothing to press; start: the hiring step
     * its form starts, else link: the page it opens; neither: it says that the step was passed. decide: rejecting them is the other way on.
     */
    record Next(String text, Turn turn, String action, String start, String link, boolean decide) {

        private static Next said(String text, Turn turn) {
            return new Next(text, turn, null, null, null, false);
        }

        private static Next start(String text, HiringStep step, String action) {
            return new Next(text, Turn.US, action, step.name(), null, false);
        }

        static Next page(String text, String action, String link) {
            return new Next(text, text.startsWith("Candidate:") ? Turn.CANDIDATE : Turn.US, action, null, link, false);
        }

        private static Next booked(String text, Interview i) {
            return new Next(text, Turn.BOOKED, "Open interview", null, "/interviews/" + i.getId() + "/feedback", false);
        }

        private Next orReject() {
            return new Next(text, turn, action, start, link, true);
        }
    }

    /** Who has to act. US: CodeWalnut, whoever it is there; BOOKED: a meeting is coming; NOBODY: a score is on its way; OUT: on hold, rejected or joined. */
    enum Turn { US, CANDIDATE, BOOKED, NOBODY, OUT }

    static Turn turn(List<Next> moves) {
        return moves.stream().map(Next::turn).min(Comparator.naturalOrder()).orElse(Turn.OUT);
    }

    /** What to press, each once; two things they still have to do are one reminder. */
    static List<DayAction> actions(Application a, List<Next> moves) {
        List<Next> all = moves.stream().filter(m -> m.action() != null).toList();
        boolean both = all.stream().filter(m -> m.turn() == Turn.CANDIDATE).map(Next::link).distinct().count() > 1;
        return all.stream().map(m -> new DayAction(m.action(), m.start(), both && m.turn() == Turn.CANDIDATE ? write(a, "remind_both") : m.link())).distinct().toList();
    }

    /**
     * How far someone is from an offer: 0 is at it, and each hiring step back is further. At the same step, who finished it comes before who is
     * in the middle of it, and both before who still has to start it.
     */
    static int distance(Application a, Data d, Instant now) {
        if (a.getStage().isExit()) {
            return Integer.MAX_VALUE;
        }
        String at = OpeningDashboardService.place(a, d);
        if (at == null || OpeningDashboardService.OFFER.equals(at)) {
            return 0;
        }
        int back = 3 * (OpeningDashboardService.PLACES.size() - 1 - OpeningDashboardService.PLACES.indexOf(at));
        if (HiringProcess.RESUME.equals(at)) {
            return back + 2;
        }
        HiringStep step = HiringStep.valueOf(at);
        return at.equals(OpeningDashboardService.nextStep(a, d)) || OpeningDashboardService.decided(d, a, step) == StepStatus.NOT_PASSED ? back + 2
                : done(a, d, step, now) ? back : back + 1;
    }

    private static boolean done(Application a, Data d, HiringStep step, Instant now) {
        TakeHome h = OpeningDashboardService.coding(d, a);
        return switch (step) {
            case CALL -> OpeningDashboardService.taken(OpeningDashboardService.chat(d, a)) || held(a, d, InterviewRound.SCREENING, now);
            case AI_INTERVIEW -> OpeningDashboardService.taken(OpeningDashboardService.ai(d, a));
            case CODING -> h != null && h.getSubmittedAt() != null;
            case IN_PERSON -> held(a, d, InterviewRound.IN_PERSON, now);
            case HR -> held(a, d, InterviewRound.HR, now);
        };
    }

    private static boolean held(Application a, Data d, InterviewRound round, Instant now) {
        Interview i = OpeningDashboardService.interview(d, a, round);
        return i != null && i.getEndAt().isBefore(now) && !OpeningDashboardService.missed(d, i);
    }

    /** They asked something by email and nobody answered (PIPE-71). */
    static Next answer(Application a, String asked) {
        return Next.page("You: answer their email. " + asked, "Answer", "/candidates/" + a.getId() + "?tab=candidate");
    }

    /** Opens the chat with the candidate with a message ready to send (MSG-10). */
    static String write(Application a, String template) {
        return "/candidates/" + a.getId() + "?tab=candidate&template=" + template;
    }

    private NextStep() {}

    /**
     * The next thing first, then what the candidate still has to do besides it. Empty once they are out or have joined.
     * asked: the step the hiring team is asked to say how it went; null: none.
     */
    static List<String> of(Application a, Data d, HiringStep asked, Closed closed, Instant now) {
        return moves(a, d, asked, closed, now).stream().map(Next::text).toList();
    }

    /** The same, with what to press. */
    static List<Next> moves(Application a, Data d, HiringStep asked, Closed closed, Instant now) {
        String at = OpeningDashboardService.place(a, d);
        if (at == null) {
            return List.of();
        }
        if (asked == null && OFFER.equals(at)) {
            return List.of(offer(a, d));
        }
        boolean fresh = HiringProcess.RESUME.equals(at);
        HiringStep step = asked != null ? asked : fresh ? HiringStep.AI_INTERVIEW : HiringStep.valueOf(at);
        boolean toStart = asked == null && (fresh || at.equals(OpeningDashboardService.nextStep(a, d)));
        // An assignment that went out by email isn't sent again.
        Next next = toStart ? (step == HiringStep.CODING && open(a, d) != null ? null : fresh && !d.fit().containsKey(a.getId()) ? askForResume(a) : start(step)) : underWay(a, d, step, asked != null, closed, now);
        return next != null && next.text().equals(AGAIN) ? List.of(next)
                : Stream.concat(Stream.ofNullable(next), alsoOpen(a, d, step, toStart, now).stream()).distinct().toList();
    }

    /** INT-61: what Scout does by itself is nobody's to do. */
    static Next byScout(Next m) {
        return m.turn() != Turn.US ? m : Next.said(m.decide() || !m.text().startsWith("You: ") ? "Scout: goes on by the scores and the deadlines" : "Scout: " + m.text().substring(5), Turn.NOBODY);
    }

    /** INT-60: the résumé check comes before anything is sent. */
    static Next askForResume(Application a) {
        return Next.page("You: ask for the résumé", ASK_RESUME, write(a, "resume_request"));
    }

    static final String ASK_RESUME = "Ask for the résumé";

    private static Next start(HiringStep step) {
        return Next.start(switch (step) {
            case CALL -> "You: arrange the 15 min call";
            case AI_INTERVIEW -> "You: send the AI interview";
            case CODING -> "You: send the coding assignment";
            case IN_PERSON -> "You: book the in person interview";
            case HR -> "You: book the HR round";
        }, step, action(step));
    }

    /** The words on the button that starts a step. */
    private static String action(HiringStep step) {
        return switch (step) {
            case CALL -> "Arrange the call";
            case AI_INTERVIEW -> "Send AI interview";
            case CODING -> "Send assignment";
            case IN_PERSON -> "Book interview";
            case HR -> "Book HR round";
        };
    }

    private static Next offer(Application a, Data d) {
        return Next.page(offered(a, d), "Open offers", "/offers");
    }

    private static String offered(Application a, Data d) {
        Offer o = d.offers().get(a.getId());
        if (o == null) {
            return a.getStage().current() == Stage.OFFER_SENT ? "Candidate: answer the offer" : "You: make the offer";
        }
        return switch (o.getStatus()) {
            case DRAFT, SENT_BACK -> "You: finish the offer for Finance";
            case WITH_FINANCE -> "Finance: approve the offer";
            case APPROVED -> "You: send the offer";
            case SENT -> "Candidate: answer the offer";
            case ACCEPTED -> "You: start the onboarding";
            case DECLINED -> "You: decide what to do, the offer was declined";
            case WITHDRAWN -> "You: make the offer";
        };
    }

    private static final String AGAIN = "You: reject, or go on anyway";

    private static Next again(Application a, Data d, HiringStep step) {
        HiringStep then = after(a, d, step);
        return then == null || has(a, d, then) ? Next.said(AGAIN, Turn.US).orReject() : Next.start(AGAIN, then, action(then)).orReject();
    }

    private static Next underWay(Application a, Data d, HiringStep step, boolean asked, Closed closed, Instant now) {
        StepStatus mark = OpeningDashboardService.decided(d, a, step);
        if (mark == StepStatus.NOT_PASSED) {
            return again(a, d, step);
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

    private static Next round(Application a, Data d, HiringStep step, InterviewRound round, boolean asked, Instant now) {
        String name = OpeningDashboardService.roundName(round);
        InterviewRequest r = OpeningDashboardService.request(d, a, round);
        Interview i = OpeningDashboardService.interview(d, a, round);
        if (i == null) {
            return r == null ? decide(a, d, step, now) : InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus())
                    ? Next.page("You: book the " + name + ", the candidate gave free times", "Pick a time", "/interviews")
                    : Next.page("Candidate: send free times for the " + name, "Remind", write(a, "remind_times"));
        }
        if (i.getStartAt().isAfter(now)) {
            return "declined".equals(i.getCandidateReply()) ? Next.start("You: find a new time for the " + name + ", the candidate declined", step, "Book a new time")
                    : Next.booked(Character.toUpperCase(name.charAt(0)) + name.substring(1) + " on " + TIME.format(i.getStartAt().atZone(INDIA)), i);
        }
        if (OpeningDashboardService.missed(d, i)) {
            return Next.start("You: book a new time for the " + name, step, "Book a new time").orReject();
        }
        boolean said = !OpeningDashboardService.feedback(d, a, round).isEmpty();
        return said ? again(a, d, step) : asked || round == InterviewRound.SCREENING ? decide(a, d, step, now)
                : Next.page("Interviewer: say how the " + name + " went", "Open interview", "/interviews/" + i.getId() + "/feedback");
    }

    private static Next aiInterview(Application a, Data d, HiringStep step, AssessmentInvite i, String name, boolean asked, Instant now) {
        if (!OpeningDashboardService.taken(i)) {
            boolean started = i.getStatus() == AssessmentInvite.Status.STARTED;
            return !started && over(i, now)
                    ? Next.start("You: send " + name + " again, or reject. The link ended" + (i.getDueAt() == null ? "" : " on " + day(i.getDueAt())), step, "Send it again").orReject()
                    : Next.page("Candidate: " + (started ? "finish " : "take ") + name + (i.getDueAt() == null ? "" : " by " + day(i.getDueAt())), "Remind",
                            write(a, step == HiringStep.CALL ? "remind_chat" : "remind_ai"));
        }
        if (i.getEvaluation() != AssessmentInvite.Evaluation.DONE) {
            return Next.said("Wait for the score of " + name, Turn.NOBODY);
        }
        boolean reviewed = !d.verdicts().getOrDefault(i.getId(), List.of()).isEmpty();
        return asked || reviewed || i.getAssignedReviewerEmail() == null ? decide(a, d, step, now)
                : Next.page(who(i.getAssignedReviewerEmail()) + ": review " + name, "See the answers", "/ai-reviews/" + i.getId());
    }

    static boolean over(AssessmentInvite i, Instant now) {
        return i.getStatus() == AssessmentInvite.Status.EXPIRED || i.getDueAt() != null && i.getDueAt().isBefore(now);
    }

    private static Next coding(Application a, Data d, TakeHome h, boolean asked, Closed closed, Instant now) {
        if (TakeHome.REVIEWED.equals(h.getStatus())) {
            return again(a, d, HiringStep.CODING);
        }
        if (h.getSubmittedAt() == null) {
            return h.getDueAt().isBefore(now)
                    ? Next.page("You: remind the candidate or reject. The coding assignment was due on " + day(h.getDueAt()), "Remind", write(a, "remind_coding")).orReject()
                    : Next.page("Candidate: hand in the coding assignment by " + day(h.getDueAt()), "Remind", write(a, "remind_coding"));
        }
        // The call that comes before an in person interview is on its way already, also after the AI Coffee Chat or an earlier call.
        if (!OpeningDashboardService.started(d, a, InterviewRound.IN_PERSON) && arranged(a, d, HiringStep.CALL, now)) {
            return round(a, d, HiringStep.CALL, InterviewRound.SCREENING, asked, now);
        }
        if (closed != null) {
            return closed.emailed() == null ? Next.page("You: ask the candidate to make the code public", "Ask them", write(a, "code_public")).orReject()
                    : Next.page("Candidate: make the code public. Last emailed on " + day(closed.emailed()), "Remind", write(a, "code_public"));
        }
        return asked || h.getReviewerEmail() == null ? decide(a, d, HiringStep.CODING, now)
                : Next.page(who(h.getReviewerEmail()) + ": review the code", "Open the review", REVIEWS);
    }

    static final String REVIEWS = "/reviews?show=coding";

    /** Somebody, or the AI Coffee Chat, has spoken to them, or the team said how the call went. */
    static boolean spoken(Application a, Data d) {
        return OpeningDashboardService.marked(d, a, HiringStep.CALL) != null || OpeningDashboardService.taken(OpeningDashboardService.chat(d, a))
                || held(a, d, InterviewRound.SCREENING, Instant.now()) || OpeningDashboardService.started(d, a, InterviewRound.IN_PERSON);
    }

    /** They were asked for free times for this step's meeting, or it is booked: nobody starts it a second time. */
    private static boolean arranged(Application a, Data d, HiringStep step, Instant now) {
        InterviewRound round = round(step);
        if (round == null || OpeningDashboardService.marked(d, a, step) != null) {
            return false;
        }
        Interview i = OpeningDashboardService.interview(d, a, round);
        return i == null ? OpeningDashboardService.request(d, a, round) != null : i.getStartAt().isAfter(now);
    }

    private static InterviewRound round(HiringStep step) {
        return switch (step) {
            case CALL -> InterviewRound.SCREENING;
            case IN_PERSON -> InterviewRound.IN_PERSON;
            case HR -> InterviewRound.HR;
            default -> null;
        };
    }

    /** The first step after this one that isn't behind them yet, or no. */
    private static Next decide(Application a, Data d, HiringStep step, Instant now) {
        HiringStep then = after(a, d, step);
        if (then != null && arranged(a, d, then, now)) {
            return round(a, d, then, round(then), false, now);
        }
        if (then != null && has(a, d, then)) {
            return new Next("You decide: go on or reject", Turn.US, "Go on", null, null, true); // what comes next is with them already
        }
        String text = "You decide: " + (then == null ? "offer" : switch (then) {
            case CALL -> "15 min call";
            case AI_INTERVIEW -> "AI interview";
            case CODING -> "coding assignment";
            case IN_PERSON -> "in person interview";
            case HR -> "HR round";
        }) + " or reject";
        return (then == null ? Next.page(text, "Open offers", "/offers") : Next.start(text, then, action(then))).orReject();
    }

    /** They were sent this step's AI interview or assignment and have to do it: it isn't sent twice. */
    private static boolean has(Application a, Data d, HiringStep step) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        return step == HiringStep.CODING ? open(a, d) != null
                : step == HiringStep.AI_INTERVIEW && ai != null && !OpeningDashboardService.taken(ai) && !over(ai, Instant.now());
    }

    /**
     * Null: the offer. INT-60: nobody meets for a longer interview before both tests and the call are behind them, also when they did one
     * of those before its turn.
     */
    private static HiringStep after(Application a, Data d, HiringStep step) {
        boolean before = step.compareTo(HiringStep.IN_PERSON) < 0;
        return Stream.of(HiringStep.values()).filter(s -> s != step && (before || s.compareTo(step) > 0) && !behind(a, d, s)).findFirst().orElse(null);
    }

    private static boolean behind(Application a, Data d, HiringStep step) {
        if (OpeningDashboardService.marked(d, a, step) != null) {
            return true;
        }
        TakeHome h = OpeningDashboardService.coding(d, a);
        return switch (step) {
            case AI_INTERVIEW -> OpeningDashboardService.taken(OpeningDashboardService.ai(d, a));
            case CODING -> h != null && h.getSubmittedAt() != null;
            case CALL -> spoken(a, d);
            default -> false;
        };
    }

    /** The AI interview, the assignment or the call, when they have it already and are asked about another step. */
    private static List<Next> alsoOpen(Application a, Data d, HiringStep step, boolean toStart, Instant now) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        TakeHome h = open(a, d);
        boolean first = step.compareTo(HiringStep.IN_PERSON) < 0;
        boolean before = first && (step != HiringStep.CODING || toStart);
        Stream<Next> call = first && step != HiringStep.CALL && arranged(a, d, HiringStep.CALL, now)
                ? Stream.of(round(a, d, HiringStep.CALL, InterviewRound.SCREENING, false, now)) : Stream.empty();
        Stream<Next> tests = Stream.of(
                first && step != HiringStep.AI_INTERVIEW && ai != null && !OpeningDashboardService.taken(ai) && !over(ai, now)
                        && OpeningDashboardService.marked(d, a, HiringStep.AI_INTERVIEW) == null
                        ? "Candidate: take the AI interview" + (ai.getDueAt() == null ? "" : " by " + day(ai.getDueAt())) : "",
                before && h != null && OpeningDashboardService.marked(d, a, HiringStep.CODING) == null
                        ? "Candidate: hand in the coding assignment" + (h.isUnanswered() ? ", emailed on " + day(h.getSentAt()) : " by " + day(h.getDueAt())) : "")
                .filter(s -> !s.isEmpty()).map(s -> Next.page(s, "Remind", write(a, s.contains("AI interview") ? "remind_ai" : "remind_coding")));
        return Stream.concat(call, tests).toList();
    }

    /** The assignment they have and didn't hand in yet; null: none, or something was handed in. */
    static TakeHome open(Application a, Data d) {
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
