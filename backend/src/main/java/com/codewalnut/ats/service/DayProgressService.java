package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.CodeReview;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepMark;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.dto.FeedbackDtos.RecentInterview;
import com.codewalnut.ats.dto.HomeDtos.DayPeople;
import com.codewalnut.ats.dto.HomeDtos.DayPerson;
import com.codewalnut.ats.dto.HomeDtos.Progress;
import com.codewalnut.ats.dto.InterviewDtos.InterviewResponse;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * PIPE-65: the progress of the day, in India time: the calls and interviews that took place, the AI interviews taken, the
 * assignments sent and handed in, and who was decided about; first the people who wait for the hiring team's decision.
 * It reads what the app recorded: nothing is sent or changed here. No pay.
 */
@Service
@RequiredArgsConstructor
public class DayProgressService {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int SHOWN = 50;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private final AccessPolicy accessPolicy;
    private final InterviewFeedbackService feedback;
    private final OpeningDashboardService dashboards;
    private final CodeReviewService codeReviews;
    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final AssessmentInviteRepository invites;
    private final TakeHomeRepository takeHomes;

    /**
     * One thing that happened to someone today. outcome: its result in one or two words, null while there is none. open: the hiring
     * team has to say how it went. link: a page to open for that instead of saying it on Home.
     */
    private record Did(HiringStep step, Instant at, String text, String outcome, boolean open, String action, String link) {}

    @Transactional(readOnly = true)
    public Progress today(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        Instant now = Instant.now();
        LocalDate day = LocalDate.ofInstant(now, INDIA);
        Instant from = day.atStartOfDay(INDIA).toInstant();

        List<RecentInterview> held = feedback.recent(actor).stream().filter(r -> endedToday(r.interview(), now)).toList();
        List<AssessmentInvite> taken = invites.findByStatusAndSubmittedAtGreaterThanEqual(AssessmentInvite.Status.SUBMITTED, from).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW).toList();
        List<TakeHome> handedIn = takeHomes.findBySubmittedAtGreaterThanEqual(from).stream().filter(h -> !TakeHome.CANCELLED.equals(h.getStatus())).toList();
        Set<UUID> out = applications.findAllById(events.happenedTo(Set.of(ApplicationEventType.STAGE_CHANGED), from)).stream()
                .filter(a -> a.getStage().isExit()).map(Application::getId).collect(Collectors.toSet());

        Set<UUID> ids = new HashSet<>(out);
        ids.addAll(events.happenedTo(Set.of(ApplicationEventType.STEP_MARKED), from));
        held.forEach(r -> ids.add(r.interview().applicationId()));
        taken.forEach(i -> ids.add(i.getApplication().getId()));
        handedIn.forEach(h -> ids.add(h.getApplicationId()));
        List<Application> people = ids.isEmpty() ? List.of() : applications.findAllById(ids);
        Data d = dashboards.load(ids);

        Map<UUID, List<Did>> did = new HashMap<>();
        Map<UUID, Application> byId = people.stream().collect(Collectors.toMap(Application::getId, a -> a));
        int missed = 0;
        for (RecentInterview r : held) {
            Interview i = d.interviews().get(r.interview().id());
            missed += OpeningDashboardService.missed(d, i) ? 1 : 0;
            add(did, r.interview().applicationId(), interview(r, i, d));
        }
        taken.forEach(i -> add(did, i.getApplication().getId(), aiInterview(i, byId.get(i.getApplication().getId()), d)));
        Map<UUID, Summary> scores = codeReviews.summaries(handedIn);
        handedIn.forEach(h -> add(did, h.getApplicationId(), assignment(h, scores.get(h.getId()), byId.get(h.getApplicationId()), d)));
        people.forEach(a -> saidToday(a, d, from, did));

        List<Row> rows = people.stream().filter(a -> did.containsKey(a.getId()) || out.contains(a.getId()))
                .map(a -> row(a, did.getOrDefault(a.getId(), List.of()), from)).sorted(Comparator.comparing(Row::at).reversed()).toList();
        return new Progress(day, held.size() - missed, taken.size(), people(handedIn), (int) takeHomes.peopleSentSince(from),
                (int) people.stream().filter(a -> out.contains(a.getId()) && a.getStage() == Stage.REJECTED).count(),
                first(rows.stream().filter(Row::waiting).toList()), first(rows.stream().filter(r -> !r.waiting()).toList()));
    }

    /** Home lists today's under the progress of the day, so its other lists leave them out. */
    static boolean endedToday(InterviewResponse i, Instant now) {
        return !i.endAt().isAfter(now) && LocalDate.ofInstant(i.endAt(), INDIA).equals(LocalDate.ofInstant(now, INDIA));
    }

    private record Row(DayPerson person, boolean waiting, Instant at) {}

    private static DayPeople first(List<Row> rows) {
        return new DayPeople(rows.size(), rows.stream().limit(SHOWN).map(Row::person).toList());
    }

    private static int people(Collection<TakeHome> all) {
        return (int) all.stream().map(TakeHome::getApplicationId).distinct().count();
    }

    private static void add(Map<UUID, List<Did>> did, UUID application, Did what) {
        did.computeIfAbsent(application, k -> new ArrayList<>()).add(what);
    }

    private static Row row(Application a, List<Did> all, Instant from) {
        Stage stage = a.getStage().current();
        boolean over = a.getStage().isExit() || stage == Stage.OFFER_SENT || stage == Stage.JOINED;
        Comparator<Did> furthest = Comparator.comparing(Did::step).thenComparing(Did::at);
        Did open = over ? null : all.stream().filter(Did::open).max(furthest).orElse(null);
        Did last = open != null ? open : all.stream().max(furthest).orElse(null);
        String outcome = over ? a.getStage().getLabel() : last == null ? null : last.outcome();
        Instant at = all.stream().map(Did::at).max(Instant::compareTo).orElse(a.getUpdatedAt() == null ? from : a.getUpdatedAt());
        return new Row(new DayPerson(a.getId(), a.getCandidate().getName(), a.getJob().getTitle(),
                all.stream().sorted(Comparator.comparing(Did::at)).map(Did::text).toList(), outcome,
                open == null || open.link() != null ? null : open.step().name(), open == null ? null : open.action(), open == null ? null : open.link()),
                open != null, at);
    }

    private static Did interview(RecentInterview r, Interview i, Data d) {
        InterviewRound round = i.getRound();
        Application a = i.getApplication();
        HiringStep step = StepMarks.step(round);
        List<InterviewFeedback> said = d.feedback().getOrDefault(i.getId(), List.of()).stream().filter(f -> f.getRecommendation() != null).toList();
        boolean missed = OpeningDashboardService.missed(d, i);
        String outcome = marked(d, a, step, missed ? (i.nobodyJoined() ? "Nobody joined" : "Didn't take place")
                : said.isEmpty() ? null : AutopilotService.hire(said) ? "Accepted" : "Not accepted");
        String who = i.getJoined() != null ? (missed ? "" : ", joined by " + i.getJoined()) : i.interviewers().isEmpty() ? ""
                : ", with " + i.interviewers().stream().map(e -> e.split("@")[0]).collect(Collectors.joining(", "));
        // Whoever held a longer interview fills in its form; a short call only needs its result.
        boolean form = !missed && said.isEmpty() && round != InterviewRound.SCREENING && r.onPanel() && !r.mineSubmitted();
        boolean page = missed || round == null;
        return new Did(step, i.getStartAt(), (round == null ? "Interview" : round.getLabel()) + " at " + TIME.format(i.getStartAt().atZone(INDIA)) + who, outcome,
                !r.settled() && !AutopilotService.hire(said), form ? "Give feedback" : page ? "Open" : "Say how it went",
                form ? "/interviews/" + i.getId() + "/feedback" : page ? "/candidates/" + a.getId() : null);
    }

    private static Did aiInterview(AssessmentInvite i, Application a, Data d) {
        boolean call = i.getAssessment().getFormat() == Assessment.Format.CALL;
        HiringStep step = call ? HiringStep.CALL : HiringStep.AI_INTERVIEW;
        List<AiInterviewVerdict> said = d.verdicts().getOrDefault(i.getId(), List.of());
        boolean scored = i.getEvaluation() == AssessmentInvite.Evaluation.DONE;
        boolean further = call && (OpeningDashboardService.recorded(d, a, HiringStep.AI_INTERVIEW) || OpeningDashboardService.recorded(d, a, HiringStep.CODING));
        return new Did(step, i.getSubmittedAt(), (call ? "AI Coffee Chat" : "AI interview") + (!scored ? " taken, not scored yet"
                : i.getAiScore() == null ? " taken" : ": " + i.getAiScore() + " out of 100"),
                marked(d, a, step, said.isEmpty() ? null : said.stream().map(v -> v.getDecision().label()).distinct().collect(Collectors.joining(", "))),
                scored && said.isEmpty() && !further && nobodyDecided(d, a, step), "Say how it went", null);
    }

    private static Did assignment(TakeHome h, Summary s, Application a, Data d) {
        String score = s == null ? "" : s.score() != null ? ": AI score " + s.total() : CodeReview.BLOCKED.equals(s.status()) ? ", but the code can't be opened" : "";
        return new Did(HiringStep.CODING, h.getSubmittedAt(), "Coding assignment handed in" + score, marked(d, a, HiringStep.CODING, h.verdictLabel()),
                !TakeHome.REVIEWED.equals(h.getStatus()) && nobodyDecided(d, a, HiringStep.CODING), "Say how it went", null);
    }

    /** The team said today how a step of another day went. */
    private static void saidToday(Application a, Data d, Instant from, Map<UUID, List<Did>> did) {
        d.marks().getOrDefault(a.getId(), Map.of()).forEach((step, mark) -> {
            if (!mark.getMarkedAt().isBefore(from) && did.getOrDefault(a.getId(), List.of()).stream().noneMatch(x -> x.step() == step)) {
                add(did, a.getId(), new Did(step, mark.getMarkedAt(), step.getLabel(), mark.getStatus().getLabel(), false, null, null));
            }
        });
    }

    /** What the hiring team said about the step counts before what the app recorded (PIPE-58). */
    private static String marked(Data d, Application a, HiringStep step, String recorded) {
        StepMark m = d.marks().getOrDefault(a.getId(), Map.of()).get(step);
        return m == null ? recorded : m.getStatus().getLabel();
    }

    /** Neither this step nor a later one has a result, and no interview with a person was arranged after it. */
    private static boolean nobodyDecided(Data d, Application a, HiringStep step) {
        return d.marks().getOrDefault(a.getId(), Map.of()).keySet().stream().noneMatch(s -> s.compareTo(step) >= 0)
                && !OpeningDashboardService.started(d, a, InterviewRound.IN_PERSON) && !OpeningDashboardService.started(d, a, InterviewRound.HR);
    }
}
