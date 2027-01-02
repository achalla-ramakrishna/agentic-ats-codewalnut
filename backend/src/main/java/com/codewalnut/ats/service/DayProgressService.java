package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEvent;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AutopilotAction;
import com.codewalnut.ats.domain.CodeReview;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.JobStatus;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepMark;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.dto.FeedbackDtos.RecentInterview;
import com.codewalnut.ats.dto.HomeDtos.DayAction;
import com.codewalnut.ats.dto.HomeDtos.DayNote;
import com.codewalnut.ats.dto.HomeDtos.DayPeople;
import com.codewalnut.ats.dto.HomeDtos.DayPerson;
import com.codewalnut.ats.dto.HomeDtos.Glance;
import com.codewalnut.ats.dto.HomeDtos.Progress;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * PIPE-65: the progress of the day, in India time: the calls and interviews that took place, the AI interviews taken, the
 * assignments sent and handed in, and who was decided about; first the people who wait for the hiring team's decision, who stay for a
 * week until somebody gives them a status (PIPE-67).
 * It reads what the app recorded: nothing is sent or changed here. No pay.
 */
@Service
@RequiredArgsConstructor
public class DayProgressService {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    /** More than anybody goes through in a day; the table on Home searches and filters all of them. */
    private static final int SHOWN = 200;
    private static final int LATELY = 100;
    /** How many days, today included, someone without an answer stays in the list. */
    static final int KEPT_DAYS = 7;
    private static final int NOTE = 300;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    private final AccessPolicy accessPolicy;
    private final InterviewFeedbackService feedback;
    private final OpeningDashboardService dashboards;
    private final CodeReviewService codeReviews;
    private final JoiningService joining;
    private final StartOfDayService startOfDay;
    private final AtAGlance atAGlance;
    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final AssessmentInviteRepository invites;
    private final InterviewRepository interviews;
    private final TakeHomeRepository takeHomes;
    private final MessageRepository messages;

    /**
     * One thing that happened to someone. outcome: its result in one or two words, null while there is none. open: the hiring
     * team has to say how it went. form: the feedback form for it, when this person held it.
     */
    private record Did(HiringStep step, Instant at, String text, String outcome, boolean open, String form) {}

    @Transactional(readOnly = true)
    public Progress today(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        Instant now = Instant.now();
        LocalDate day = LocalDate.ofInstant(now, INDIA);
        Instant from = day.atStartOfDay(INDIA).toInstant();
        Instant kept = keptFrom(day);

        List<RecentInterview> held = feedback.recent(actor).stream().filter(r -> tracked(r.interview().endAt(), now)).toList();
        List<AssessmentInvite> taken = invites.findByStatusAndSubmittedAtGreaterThanEqual(AssessmentInvite.Status.SUBMITTED, kept).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW).toList();
        List<TakeHome> handedIn = takeHomes.findBySubmittedAtGreaterThanEqual(kept).stream().filter(h -> !TakeHome.CANCELLED.equals(h.getStatus())).toList();
        Set<UUID> out = applications.findAllById(events.happenedTo(Set.of(ApplicationEventType.STAGE_CHANGED), from)).stream()
                .filter(a -> a.getStage().isExit()).map(Application::getId).collect(Collectors.toSet());

        Set<UUID> ids = new HashSet<>(out);
        ids.addAll(events.happenedTo(Set.of(ApplicationEventType.STEP_MARKED), from));
        held.forEach(r -> ids.add(r.interview().applicationId()));
        taken.forEach(i -> ids.add(i.getApplication().getId()));
        handedIn.forEach(h -> ids.add(h.getApplicationId()));
        List<UUID> besides = besides(kept, now);
        ids.addAll(besides);
        List<Application> inPlay = applications.inOpenings(JobStatus.OPEN, null, null);
        Data d = dashboards.load(Stream.concat(ids.stream(), inPlay.stream().map(Application::getId)).collect(Collectors.toSet()));
        Map<UUID, AutopilotAction> asked = startOfDay.unanswered();
        Map<UUID, Near> near = near(actor, inPlay, d, asked);
        ids.addAll(near.keySet());
        List<Application> people = ids.isEmpty() ? List.of() : applications.findAllById(ids);

        Map<UUID, List<Did>> did = new HashMap<>();
        Map<UUID, Application> byId = people.stream().collect(Collectors.toMap(Application::getId, a -> a));
        int calls = 0;
        for (RecentInterview r : held) {
            Interview i = d.interviews().get(r.interview().id());
            calls += !i.getEndAt().isBefore(from) && !OpeningDashboardService.missed(d, i) ? 1 : 0;
            add(did, r.interview().applicationId(), interview(r, i, d, from));
        }
        taken.forEach(i -> add(did, i.getApplication().getId(), aiInterview(i, byId.get(i.getApplication().getId()), d, from)));
        Map<UUID, Summary> scores = codeReviews.summaries(Stream.concat(handedIn.stream(), people.stream().map(a -> OpeningDashboardService.coding(d, a))
                .filter(h -> h != null && h.getSubmittedAt() != null)).collect(Collectors.toMap(TakeHome::getId, h -> h, (x, y) -> x)).values());
        handedIn.forEach(h -> add(did, h.getApplicationId(), assignment(h, scores.get(h.getId()), byId.get(h.getApplicationId()), d, from)));
        // Of the days before only what still waits for an answer.
        did.forEach((id, all) -> all.removeIf(x -> x.at().isBefore(from) && (!x.open() || over(byId.get(id)))));
        people.forEach(a -> saidToday(a, d, from, did));
        did.values().removeIf(List::isEmpty);

        Map<UUID, NextStep.Closed> closed = closed(people, d, scores);
        List<Application> today = people.stream().filter(a -> did.containsKey(a.getId()) || out.contains(a.getId())).toList();
        List<Application> more = besides.stream().map(byId::get).filter(a -> a != null && !a.getStage().isExit() && !did.containsKey(a.getId())).toList();
        // Whoever is in the table for what happened isn't in it twice; whoever only was in it stays while something is left to do.
        Stream.of(today, more).flatMap(List::stream).map(Application::getId).forEach(near::remove);
        List<Application> listed = Stream.of(today.stream(), more.stream(), near.keySet().stream().map(byId::get)).flatMap(x -> x).filter(Objects::nonNull).distinct().toList();
        Map<UUID, DayNote> notes = notes(listed.stream().map(Application::getId).collect(Collectors.toSet()));
        Map<UUID, String> starts = joining.starts(listed, d);
        Map<UUID, Glance> glances = atAGlance.of(listed, d, scores, starts, now);
        String codingPage = startOfDay.codingPage(actor);
        Set<UUID> byScout = startOfDay.byScout();
        Function<Application, Row> row = a -> row(a, d, new Known(did.getOrDefault(a.getId(), List.of()), near.get(a.getId()), closed.get(a.getId()), notes.get(a.getId()),
                starts.get(a.getId()), asked.get(a.getId()), percent(OpeningDashboardService.coding(d, a), scores), codingPage, glances.get(a.getId()),
                byScout.contains(a.getJob().getId()) && ScoutPlan.alone(a, d)), from, now);
        List<Row> rows = Stream.concat(today.stream().map(row).sorted(Comparator.comparing(Row::at).reversed()), more.stream().map(row)).toList();
        return new Progress(day, calls, (int) taken.stream().filter(i -> !i.getSubmittedAt().isBefore(from)).count(),
                people(handedIn.stream().filter(h -> !h.getSubmittedAt().isBefore(from)).toList()), (int) takeHomes.peopleSentSince(from),
                (int) people.stream().filter(a -> out.contains(a.getId()) && a.getStage() == Stage.REJECTED).count(),
                first(rows.stream().filter(Row::waiting).toList()), first(rows.stream().filter(r -> !r.waiting()).toList()),
                first(near.keySet().stream().map(byId::get).filter(Objects::nonNull).map(row).toList()));
    }

    /** Someone the day itself says nothing about: what is known about them, since when they wait, and the step whose result is still missing. */
    private record Near(List<String> facts, Instant since, HiringStep missing) {
        Near(List<String> facts, Instant since) {
            this(facts, since, null);
        }
    }

    /**
     * PIPE-72: who is on the way to an offer: those CodeWalnut keeps waiting, then those who were asked for free times, and (PIPE-73) whoever
     * is at the HR round or the offer, or had the in person interview, however long ago, until somebody says how it went.
     */
    private Map<UUID, Near> near(AppUser actor, List<Application> inPlay, Data d, Map<UUID, AutopilotAction> asked) {
        Map<UUID, Near> near = new LinkedHashMap<>();
        startOfDay.closest(actor, inPlay, d, asked)
                .forEach(f -> near.put(f.who().getId(), new Near(f.row().why().stream().limit(2).toList(), f.row().since())));
        for (Application a : inPlay) {
            if (!a.getStage().isExit()) {
                d.requests().getOrDefault(a.getId(), List.of()).stream().filter(r -> r.getInterviewId() == null && !InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus())
                        && OpeningDashboardService.decided(d, a, StepMarks.step(r.getRound())) == null).findFirst()
                        .ifPresent(r -> near.merge(a.getId(), new Near(List.of("Asked for free times for the "
                                + OpeningDashboardService.roundName(r.getRound() == null ? InterviewRound.IN_PERSON : r.getRound()) + " on "
                                + DAY.format(r.getCreatedAt().atZone(INDIA))), r.getCreatedAt()),
                                (before, asking) -> new Near(Stream.concat(asking.facts().stream(), before.facts().stream().limit(1)).toList(), asking.since())));
                String at = OpeningDashboardService.place(a, d);
                if (HiringStep.HR.name().equals(at) || OpeningDashboardService.OFFER.equals(at)) {
                    near.putIfAbsent(a.getId(), new Near(List.of(), a.getUpdatedAt()));
                }
                Interview met = OpeningDashboardService.interview(d, a, InterviewRound.IN_PERSON);
                if (HiringStep.IN_PERSON.name().equals(at) && met != null && met.getEndAt().isBefore(Instant.now())
                        && OpeningDashboardService.decided(d, a, HiringStep.IN_PERSON) == null) {
                    near.putIfAbsent(a.getId(), new Near(List.of(InterviewRound.IN_PERSON.getLabel() + " on " + DAY.format(met.getStartAt().atZone(INDIA))
                            + (OpeningDashboardService.missed(d, met) ? ", it didn't take place"
                            : OpeningDashboardService.feedback(d, a, InterviewRound.IN_PERSON).isEmpty() ? ", no result yet" : ", not accepted")), met.getEndAt(), HiringStep.IN_PERSON));
                }
            }
        }
        return near;
    }

    /** The AI's score for their code, of 100; null: none. */
    private static Integer percent(TakeHome h, Map<UUID, Summary> scores) {
        Summary s = h == null ? null : scores.get(h.getId());
        return s == null || s.score() == null ? null : s.most() == null || s.most() == 0 ? s.score() : Integer.valueOf(Math.round(100f * s.score() / s.most()));
    }

    /** PIPE-69: who has a meeting in the next days, then who was sent an AI interview or an assignment in the last ones, latest first. */
    private List<UUID> besides(Instant kept, Instant now) {
        Set<UUID> ids = new LinkedHashSet<>();
        interviews.findByStatusAndEndAtAfterOrderByStartAtAsc(InterviewStatus.SCHEDULED, now).stream()
                .filter(i -> i.getStartAt().isBefore(now.plus(Duration.ofDays(KEPT_DAYS)))).forEach(i -> ids.add(i.getApplication().getId()));
        invites.findBySentAtGreaterThanEqualOrderBySentAtDesc(kept).stream().filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW
                && i.getStatus() != AssessmentInvite.Status.CANCELLED).forEach(i -> ids.add(i.getApplication().getId()));
        ids.addAll(takeHomes.sentSince(kept));
        return ids.stream().filter(Objects::nonNull).limit(LATELY).toList();
    }

    private static Instant keptFrom(LocalDate day) {
        return day.minusDays(KEPT_DAYS - 1).atStartOfDay(INDIA).toInstant();
    }

    /** What happened at this moment is listed here until somebody says how it went, so Home's other lists leave it out. */
    static boolean tracked(Instant at, Instant now) {
        return !at.isAfter(now) && !at.isBefore(keptFrom(LocalDate.ofInstant(now, INDIA)));
    }

    /** The last note somebody of the team wrote about each of them. */
    private Map<UUID, DayNote> notes(Set<UUID> ids) {
        Map<UUID, DayNote> last = new HashMap<>();
        for (ApplicationEvent e : ids.isEmpty() ? List.<ApplicationEvent>of() : events.findByApplicationIdIn(ids)) {
            String text = StepNotes.written(e);
            if (text != null) {
                last.merge(e.getApplication().getId(), new DayNote(text.length() > NOTE ? text.substring(0, NOTE) + "…" : text, e.getActorEmail(), e.getCreatedAt()),
                        (x, y) -> x.at().isAfter(y.at()) ? x : y);
            }
        }
        return last;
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

    /** PIPE-66: whose code can't be opened, and whether anybody emailed them since they handed it in. */
    Map<UUID, NextStep.Closed> closed(List<Application> people, Data d, Map<UUID, Summary> scores) {
        Map<UUID, Instant> handedIn = people.stream().map(a -> OpeningDashboardService.coding(d, a))
                .filter(h -> h != null && h.getSubmittedAt() != null && scores.containsKey(h.getId()) && CodeReview.BLOCKED.equals(scores.get(h.getId()).status()))
                .collect(Collectors.toMap(TakeHome::getApplicationId, TakeHome::getSubmittedAt));
        if (handedIn.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Instant> emailed = Stream.concat(messages.lastEmailed(handedIn.keySet()).stream(), events.lastEmailed(handedIn.keySet()).stream())
                .collect(Collectors.toMap(r -> (UUID) r[0], r -> (Instant) r[1], (x, y) -> x.isAfter(y) ? x : y));
        return handedIn.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> {
            Instant last = emailed.get(e.getKey());
            return new NextStep.Closed(last != null && last.isAfter(e.getValue()) ? last : null);
        }));
    }

    /** What the row of one person is made from. */
    private record Known(List<Did> did, Near near, NextStep.Closed closed, DayNote note, String starts, AutopilotAction asked, Integer score, String codingPage,
            Glance glance, boolean scout) {}

    private static Row row(Application a, Data d, Known k, Instant from, Instant now) {
        List<Did> all = k.did();
        boolean over = over(a);
        Comparator<Did> furthest = Comparator.comparing(Did::step).thenComparing(Did::at);
        Did open = over || k.scout() ? null : all.stream().filter(Did::open).max(furthest).orElse(null);
        Did last = open != null ? open : all.stream().max(furthest).orElse(null);
        String outcome = over ? a.getStage().getLabel() : last == null ? null : last.outcome();
        Instant at = all.stream().map(Did::at).max(Instant::compareTo).orElse(a.getUpdatedAt() == null ? from : a.getUpdatedAt());
        String status = UpdateWords.status(a, d, false, now);
        // Somebody nothing happened to yet: the step they are at, so a result that came another way can be said in the row.
        String at0 = OpeningDashboardService.place(a, d);
        String place = last != null ? last.step().name() : HiringProcess.RESUME.equals(at0) ? HiringStep.AI_INTERVIEW.name() : at0;
        HiringProcess.Clock clock = HiringProcess.clock(a, d, null, now);
        List<NextStep.Next> moves = NextStep.moves(a, d, open != null ? open.step() : k.near() == null ? null : k.near().missing(), k.closed(), now);
        if (k.scout()) {
            moves = moves.stream().map(NextStep::byScout).distinct().toList();
        }
        boolean asked = k.asked() != null && (!moves.isEmpty() || a.getStage() == Stage.ON_HOLD);
        if (asked) {
            moves = Stream.concat(Stream.of(NextStep.answer(a, k.asked().getDetail())), moves.stream()).toList();
        }
        List<DayAction> actions = NextStep.actions(a, moves).stream()
                .map(x -> NextStep.REVIEWS.equals(x.link()) ? new DayAction(x.label(), null, k.codingPage()) : x).toList();
        List<String> what = k.near() != null && all.isEmpty() ? k.near().facts() : all.stream().sorted(Comparator.comparing(Did::at)).map(Did::text).toList();
        Instant since = open != null ? open.at() : k.near() != null && k.near().since() != null ? k.near().since() : at;
        return new Row(new DayPerson(a.getId(), a.getCandidate().getName(), a.getCandidate().getPhone(), a.getJob().getId(), a.getJob().getTitle(), status,
                UpdateWords.tone(status), what, outcome, moves.stream().map(NextStep.Next::text).toList(),
                over || OpeningDashboardService.OFFER.equals(place) || d.offers().containsKey(a.getId()) ? null : place, open == null ? null : open.form(), k.starts(),
                k.note(), actions, moves.stream().anyMatch(NextStep.Next::decide), NextStep.turn(moves).name(), NextStep.distance(a, d, now), asked, k.score(), since,
                Stream.of(HiringStep.values()).filter(s -> OpeningDashboardService.marked(d, a, s) == StepStatus.PASSED).map(HiringStep::name).toList(), k.glance(), clock != null && clock.late()),
                open != null, at);
    }

    private static boolean over(Application a) {
        Stage stage = a.getStage().current();
        return a.getStage().isExit() || stage == Stage.OFFER_SENT || stage == Stage.JOINED;
    }

    /** " at 3:10 PM" today, " on 29 Dec at 3:10 PM" another day. */
    private static String when(Instant at, Instant from) {
        return (at.isBefore(from) ? on(at, from) : "") + " at " + TIME.format(at.atZone(INDIA));
    }

    private static String on(Instant at, Instant from) {
        return at.isBefore(from) ? " on " + DAY.format(at.atZone(INDIA)) : "";
    }

    private static Did interview(RecentInterview r, Interview i, Data d, Instant from) {
        InterviewRound round = i.getRound();
        Application a = i.getApplication();
        HiringStep step = StepMarks.step(round);
        List<InterviewFeedback> said = d.feedback().getOrDefault(i.getId(), List.of()).stream().filter(f -> f.getRecommendation() != null).toList();
        boolean missed = OpeningDashboardService.missed(d, i);
        String outcome = marked(d, a, step, missed ? (i.nobodyJoined() ? "Nobody joined" : "Didn't take place")
                : said.isEmpty() ? null : AutopilotService.hire(said) ? "Accepted" : "Not accepted");
        String who = i.getJoined() != null ? (missed ? "" : ", joined by " + i.getJoined()) : i.interviewers().isEmpty() ? ""
                : ", with " + i.interviewers().stream().map(e -> e.split("@")[0]).collect(Collectors.joining(", "));
        // Whoever held a longer interview may fill in its form; a short call only needs its result.
        boolean form = !missed && said.isEmpty() && round != InterviewRound.SCREENING && r.onPanel() && !r.mineSubmitted();
        return new Did(step, i.getEndAt(), (round == null ? "Interview" : round.getLabel()) + when(i.getStartAt(), from) + who, outcome,
                !r.settled() && !AutopilotService.hire(said) && !again(d, i), form ? "/interviews/" + i.getId() + "/feedback" : null);
    }

    /** The same round has a later meeting, so nobody asks about this one any more. */
    private static boolean again(Data d, Interview i) {
        return d.interviews().values().stream().anyMatch(o -> o.getApplication().getId().equals(i.getApplication().getId()) && o.getRound() == i.getRound()
                && o.getStatus() != InterviewStatus.CANCELLED && o.getStartAt().isAfter(i.getStartAt()));
    }

    private static Did aiInterview(AssessmentInvite i, Application a, Data d, Instant from) {
        boolean call = i.getAssessment().getFormat() == Assessment.Format.CALL;
        HiringStep step = call ? HiringStep.CALL : HiringStep.AI_INTERVIEW;
        List<AiInterviewVerdict> said = d.verdicts().getOrDefault(i.getId(), List.of());
        boolean scored = i.getEvaluation() == AssessmentInvite.Evaluation.DONE;
        boolean further = call && (OpeningDashboardService.recorded(d, a, HiringStep.AI_INTERVIEW) || OpeningDashboardService.recorded(d, a, HiringStep.CODING));
        return new Did(step, i.getSubmittedAt(), (call ? "AI Coffee Chat" : "AI interview") + on(i.getSubmittedAt(), from) + (!scored ? " taken, not scored yet"
                : i.getAiScore() == null ? " taken" : ": " + i.getAiScore() + " out of 100"),
                marked(d, a, step, said.isEmpty() ? null : said.stream().map(v -> v.getDecision().label()).distinct().collect(Collectors.joining(", "))),
                scored && said.isEmpty() && !further && nobodyDecided(d, a, step, i.getSubmittedAt())
                        && (call || i.getAiScore() == null || i.getAiScore() < HiringProcess.AI_PASS), null); // INT-60: a passing score needs nobody
    }

    private static Did assignment(TakeHome h, Summary s, Application a, Data d, Instant from) {
        String score = s == null ? "" : s.score() != null ? ": coding score " + s.total() : CodeReview.BLOCKED.equals(s.status()) ? ", but the code can't be opened" : "";
        return new Did(HiringStep.CODING, h.getSubmittedAt(), "Coding assignment handed in" + on(h.getSubmittedAt(), from) + score, marked(d, a, HiringStep.CODING, h.verdictLabel()),
                !TakeHome.REVIEWED.equals(h.getStatus()) && nobodyDecided(d, a, HiringStep.CODING, h.getSubmittedAt()) && d.codeScores().getOrDefault(h.getId(), 0) < HiringProcess.CODE_PASS, null);
    }

    /** The team said today how a step of another day went. */
    private static void saidToday(Application a, Data d, Instant from, Map<UUID, List<Did>> did) {
        d.marks().getOrDefault(a.getId(), Map.of()).forEach((step, mark) -> {
            if (!mark.getMarkedAt().isBefore(from) && did.getOrDefault(a.getId(), List.of()).stream().noneMatch(x -> x.step() == step)) {
                add(did, a.getId(), new Did(step, mark.getMarkedAt(), step.getLabel(), mark.getStatus().getLabel(), false, null));
            }
        });
    }

    /** What the hiring team said about the step counts before what the app recorded (PIPE-58). */
    private static String marked(Data d, Application a, HiringStep step, String recorded) {
        StepMark m = d.marks().getOrDefault(a.getId(), Map.of()).get(step);
        return m == null ? recorded : m.getStatus().getLabel();
    }

    /** This step has no result, no later one got one since, and no interview with a person was arranged after it. A call before the tests decides nothing about them. */
    private static boolean nobodyDecided(Data d, Application a, HiringStep step, Instant since) {
        return d.marks().getOrDefault(a.getId(), Map.of()).entrySet().stream()
                .noneMatch(m -> m.getKey() == step || m.getKey().compareTo(step) > 0 && m.getValue().getMarkedAt().isAfter(since))
                && !OpeningDashboardService.started(d, a, InterviewRound.IN_PERSON) && !OpeningDashboardService.started(d, a, InterviewRound.HR);
    }
}
