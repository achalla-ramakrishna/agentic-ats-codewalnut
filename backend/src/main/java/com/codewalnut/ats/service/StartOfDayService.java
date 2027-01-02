package com.codewalnut.ats.service;

import com.codewalnut.ats.client.InterviewAgent;
import com.codewalnut.ats.client.ResumeInsight;
import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AutopilotAction;
import com.codewalnut.ats.domain.AutopilotSetting;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.JobStatus;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepMark;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.dto.HomeDtos.People;
import com.codewalnut.ats.dto.HomeDtos.Person;
import com.codewalnut.ats.dto.HomeDtos.StartOfDay;
import com.codewalnut.ats.dto.TrackerDtos.PortalProfile;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AutopilotActionRepository;
import com.codewalnut.ats.repository.AutopilotSettingRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * PIPE-59: who the hiring team contacts first today, across the open openings: the people closest to an offer whom
 * CodeWalnut keeps waiting, then the best matching résumés nobody has called. Each says why, and what to do next.
 * It only points at people: nothing is sent or changed here.
 */
@Service
@RequiredArgsConstructor
public class StartOfDayService {

    private static final int SHOWN = 20;
    /** INT-64: only a Strong match (75% or more) goes on to the tests; the rest wait on hold for a person. */
    static final int GOOD_MATCH = 75;
    /** Someone spoken to isn't listed again for this long. */
    static final Duration QUIET = Duration.ofDays(2);
    /** What a candidate asked by email stays on top for this long, or until somebody was in touch with them. */
    private static final Duration ASKED = Duration.ofDays(7);
    private static final List<ApplicationEventType> CONTACT = List.of(ApplicationEventType.CONTACT_LOGGED, ApplicationEventType.EMAIL_SENT,
            ApplicationEventType.WHATSAPP_SENT);

    private final AccessPolicy accessPolicy;
    private final OpeningDashboardService dashboards;
    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final AutopilotActionRepository actions;
    private final AutopilotSettingRepository autopilot;
    private final MessageRepository messages;
    private final TakeHomeRepository takeHomes;
    private final InterviewReviews reviews;
    private final CodeReviewService codeReviews;
    private final AtAGlance atAGlance;
    private final JoiningService joining;

    /** Why someone is on the list, nearest to an offer first. contact: the next move is to speak to them. */
    enum Reason {
        ASKED(false), GAVE_TIMES(false), HR(true), IN_PERSON(true), CALL(true), GOOD_CODE(false), CODE_REVIEW(false), CODING(true), AI_INTERVIEW(true), NEW(true);

        private final boolean contact;

        Reason(boolean contact) {
            this.contact = contact;
        }
    }

    record Found(Application who, Reason reason, int score, Person row) {

        /** Who has waited longest comes first; of equally good new résumés the latest, who are most likely still looking. */
        private long turn() {
            long at = row.since() == null ? 0 : row.since().toEpochMilli();
            return reason == Reason.NEW ? -at : at;
        }

        /** Of equally good new people those nobody wrote to yet come before those who had an email and didn't get further (PIPE-71). */
        private boolean written() {
            return reason == Reason.NEW && row.emailedAt() != null;
        }
    }

    @Transactional(readOnly = true)
    public StartOfDay people(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        List<Application> all = applications.inOpenings(JobStatus.OPEN, jobId, null);
        Data d = dashboards.load(all.stream().map(Application::getId).collect(Collectors.toSet()));
        return ranked(withLastEmail(bestFirst(found(actor, all, d, unanswered()), d)), events.happenedTo(CONTACT, Instant.now().minus(QUIET)));
    }

    /**
     * PIPE-72: for the table on Home: everyone of these whom CodeWalnut keeps waiting, once each, also who was spoken to lately. Not the new
     * people, who have a list of their own.
     */
    List<Found> closest(AppUser actor, List<Application> all, Data d, Map<UUID, AutopilotAction> asked) {
        Set<UUID> listed = new HashSet<>();
        return found(actor, all, d, asked).stream().filter(f -> f.reason() != Reason.NEW).sorted(Comparator.comparing(Found::reason))
                .filter(f -> listed.add(f.who().getCandidate().getId())).toList();
    }

    private List<Found> found(AppUser actor, List<Application> all, Data d, Map<UUID, AutopilotAction> asked) {
        // Someone decides on these first (PIPE-43): calling them now would cross that.
        Map<UUID, Instant> maybeOut = actions.findByKindAndStatus("REJECT", AutopilotAction.PROPOSED).stream()
                .collect(Collectors.toMap(AutopilotAction::getApplicationId, AutopilotAction::getCreatedAt, (x, y) -> x.isAfter(y) ? x : y));
        String codingPage = codingPage(actor);

        // Somebody on hold isn't told (INT-60), so they ask: that still needs an answer.
        List<Application> inPlay = all.stream().filter(a -> (!a.getStage().isExit() || a.getStage() == Stage.ON_HOLD && asked.containsKey(a.getId()))
                && !(maybeOut.containsKey(a.getId()) && nothingSince(maybeOut.get(a.getId()), a, d))).toList();
        Map<UUID, Summary> scores = codeReviews.summaries(inPlay.stream().map(a -> OpeningDashboardService.coding(d, a))
                .filter(h -> h != null && TakeHome.SUBMITTED.equals(h.getStatus())).toList());
        Set<UUID> byScout = byScout();
        return inPlay.stream().map(a -> asked.containsKey(a.getId()) ? asked(a, d, asked.get(a.getId()))
                        : byScout.contains(a.getJob().getId()) && ScoutPlan.alone(a, d) ? null : find(a, d, scores, codingPage))
                .filter(Objects::nonNull).toList();
    }

    /**
     * A rejection the Autopilot suggested is out of date once they handed in their work, took the AI interview, came to a call or an
     * interview, or passed a step after it: then they count like everybody else. The suggestion itself stays for somebody to answer.
     */
    private static boolean nothingSince(Instant suggested, Application a, Data d) {
        TakeHome h = OpeningDashboardService.coding(d, a);
        Stream<Instant> work = Stream.of(OpeningDashboardService.chat(d, a), OpeningDashboardService.ai(d, a)).filter(OpeningDashboardService::taken)
                .map(AssessmentInvite::getSubmittedAt);
        Stream<Instant> meetings = Stream.of(InterviewRound.values()).map(r -> OpeningDashboardService.interview(d, a, r))
                .filter(i -> i != null && i.getEndAt().isBefore(Instant.now()) && !OpeningDashboardService.missed(d, i)).map(Interview::getEndAt);
        Stream<Instant> passed = d.marks().getOrDefault(a.getId(), Map.of()).values().stream().filter(m -> m.getStatus() == StepStatus.PASSED).map(StepMark::getMarkedAt);
        return Stream.of(Stream.ofNullable(h == null ? null : h.getSubmittedAt()), work, meetings, passed).flatMap(x -> x)
                .noneMatch(at -> at != null && at.isAfter(suggested));
    }

    /** INT-61: the openings where Scout runs the process: whom it goes on with by itself isn't asked of anybody. */
    Set<UUID> byScout() {
        return autopilot.findByEnabledTrue().stream().filter(AutopilotSetting::isFixedProcess)
                .map(AutopilotSetting::getJobId).collect(Collectors.toSet());
    }

    String codingPage(AppUser actor) {
        return accessPolicy.has(actor, Capability.REVIEW_AI_INTERVIEWS) ? NextStep.REVIEWS : "/coding-assignments";
    }

    /** PIPE-71: who asked something by email and heard nothing from us since: the last thing they asked. */
    Map<UUID, AutopilotAction> unanswered() {
        Map<UUID, AutopilotAction> asked = actions.findByKindAndCreatedAtAfterOrderByCreatedAtAsc("ASKED", Instant.now().minus(ASKED)).stream()
                .collect(Collectors.toMap(AutopilotAction::getApplicationId, x -> x, (first, last) -> last));
        if (!asked.isEmpty()) {
            Stream.concat(events.lastContacted(asked.keySet(), CONTACT).stream(), messages.lastEmailed(asked.keySet()).stream()).forEach(r ->
                    asked.computeIfPresent((UUID) r[0], (id, x) -> ((Instant) r[1]).isBefore(x.getCreatedAt()) ? x : null));
        }
        return asked;
    }

    private Found asked(Application a, Data d, AutopilotAction what) {
        return page(a, d, Reason.ASKED, 0, what.getCreatedAt(), what.getDetail(), "Answer", "/candidates/" + a.getId());
    }

    /** PIPE-75: new people by résumé match, good projects and how soon they can join; the row says what is known of each. */
    private List<Found> bestFirst(List<Found> found, Data d) {
        List<Application> fresh = found.stream().filter(f -> f.reason() == Reason.NEW).map(Found::who).toList();
        Map<UUID, ResumeInsight> resumes = atAGlance.resumes(fresh.stream().map(Application::getId).toList());
        Map<UUID, String> starts = joining.starts(fresh, d);
        LocalDate today = LocalDate.now(DayProgressService.INDIA);
        return found.stream().map(f -> {
            if (f.reason() != Reason.NEW) {
                return f;
            }
            UUID id = f.who().getId();
            BestFirst.Projects projects = BestFirst.projects(f.who().getJob(), resumes.get(id));
            List<String> why = new ArrayList<>(f.row().why());
            why.add(1, projects == null ? "No résumé yet" : projects.text());
            return new Found(f.who(), f.reason(), BestFirst.points(f.score(), projects == null ? null : projects.percent(),
                    AtAGlance.days(AtAGlance.joins(starts.get(id), today), today)), f.row().because(why));
        }).toList();
    }

    /** Most new people got a first email already: whoever calls them should know. */
    private List<Found> withLastEmail(List<Found> found) {
        List<UUID> ids = found.stream().filter(f -> f.reason() == Reason.NEW).map(f -> f.who().getId()).toList();
        if (ids.isEmpty()) {
            return found;
        }
        Map<UUID, Instant> at = Stream.of(messages.lastEmailed(ids), takeHomes.lastEmailed(ids), events.lastEmailed(ids)).flatMap(List::stream)
                .collect(Collectors.toMap(r -> (UUID) r[0], r -> (Instant) r[1], (a, b) -> a.isAfter(b) ? a : b));
        return found.stream().map(f -> f.reason() == Reason.NEW ? new Found(f.who(), f.reason(), f.score(), f.row().emailed(at.get(f.who().getId()))) : f).toList();
    }

    static StartOfDay ranked(List<Found> found, Set<UUID> spokenTo) {
        List<Person> closest = new ArrayList<>();
        List<Person> fresh = new ArrayList<>();
        Set<UUID> listed = new HashSet<>(); // someone in two openings is one person to call
        int contacted = 0;
        for (Found f : found.stream().sorted(Comparator.comparing(Found::reason)
                .thenComparing(Comparator.comparingInt(Found::score).reversed())
                .thenComparing(Found::written).thenComparingLong(Found::turn)).toList()) {
            if (!listed.add(f.who().getCandidate().getId())) {
                continue;
            }
            if (f.reason().contact && spokenTo.contains(f.who().getId())) {
                contacted++;
            } else {
                (f.reason() == Reason.NEW ? fresh : closest).add(f.row());
            }
        }
        return new StartOfDay(first(closest), first(fresh), contacted);
    }

    private static People first(List<Person> people) {
        return new People(people.size(), List.copyOf(people.subList(0, Math.min(SHOWN, people.size()))));
    }

    /** Null: nothing for the hiring team to do now, or not strong enough to start the day with. */
    private Found find(Application a, Data d, Map<UUID, Summary> scores, String codingPage) {
        for (InterviewRound round : List.of(InterviewRound.HR, InterviewRound.IN_PERSON, InterviewRound.SCREENING)) {
            InterviewRequest r = OpeningDashboardService.request(d, a, round);
            if (r != null && r.getInterviewId() == null && InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus())
                    && OpeningDashboardService.decided(d, a, step(round)) == null) {
                return page(a, d, Reason.GAVE_TIMES, 0, r.getWindowsAt(), "Gave free times for the " + OpeningDashboardService.roundName(round),
                        "Pick a time", "/interviews");
            }
        }
        String next = OpeningDashboardService.nextStep(a, d);
        TakeHome h = OpeningDashboardService.coding(d, a);
        boolean unscored = h != null && TakeHome.SUBMITTED.equals(h.getStatus()) && !d.codeScores().containsKey(h.getId()) && !later(a, d, HiringStep.CODING);
        if (next != null && !unscored) {
            return HiringProcess.RESUME.equals(OpeningDashboardService.place(a, d)) ? fresh(a, d) : ready(a, d, HiringStep.valueOf(next));
        }
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        Integer code = h == null ? null : d.codeScores().get(h.getId());
        // INT-60: the two scores disagree, so somebody has to look.
        if (code != null && code >= HiringProcess.CODE_PASS && OpeningDashboardService.taken(ai) && ai.getAiScore() != null && verdicts(d, ai).isEmpty()
                && HiringStep.AI_INTERVIEW.name().equals(OpeningDashboardService.place(a, d))) {
            return page(a, d, Reason.GOOD_CODE, code, h.getSubmittedAt(), "Coding score " + code + ", but below " + HiringProcess.AI_PASS + " in the AI interview",
                    "See the answers", "/ai-reviews/" + ai.getId());
        }
        Interview call = OpeningDashboardService.interview(d, a, InterviewRound.SCREENING);
        if (HiringStep.CALL.name().equals(OpeningDashboardService.place(a, d)) && call != null && call.getEndAt().isBefore(Instant.now())
                && !OpeningDashboardService.missed(d, call) && OpeningDashboardService.decided(d, a, HiringStep.CALL) == null) {
            return start(a, d, Reason.CALL, code == null ? 0 : code, new Said("The 15 min call took place, no result yet", call.getEndAt()),
                    HiringStep.IN_PERSON, "Book interview");
        }
        if (h != null && OpeningDashboardService.decided(d, a, HiringStep.CODING) == null) {
            // The last days' work waits in the progress of the day, right above (PIPE-67).
            boolean waits = TakeHome.SUBMITTED.equals(h.getStatus()) && !later(a, d, HiringStep.CODING)
                    && !DayProgressService.tracked(h.getSubmittedAt(), Instant.now());
            return waits ? coded(a, d, h, scores.get(h.getId()), codingPage) : null;
        }
        return null;
    }

    /** INT-60: nothing was sent to them yet. A résumé that fits gets the AI interview; a good profile without one is asked for it. */
    private Found fresh(Application a, Data d) {
        Match match = match(a, d, PortalProfile.read(a.getPortalProfile()));
        if (match == null || match.percent() < GOOD_MATCH) {
            return null;
        }
        return d.fit().containsKey(a.getId())
                ? start(a, d, Reason.NEW, match.percent(), new Said(match.text(), a.getCreatedAt()), HiringStep.AI_INTERVIEW, "Send AI interview")
                : page(a, d, Reason.NEW, match.percent(), a.getCreatedAt(), match.text(), NextStep.ASK_RESUME, NextStep.write(a, "resume_request"));
    }

    /** PIPE-71: work without a score, or with one that is too low to go on by itself. */
    private Found coded(Application a, Data d, TakeHome h, Summary s, String codingPage) {
        if (s == null || s.score() == null) {
            return page(a, d, Reason.CODE_REVIEW, 0, h.getSubmittedAt(), "Handed in the coding assignment, "
                    + (s != null && s.problem() != null ? "but the AI couldn't review it" : reviewedBy(h.getReviewerEmail())), "Open the review", codingPage);
        }
        int score = s.most() == null || s.most() == 0 ? s.score() : Math.round(100f * s.score() / s.most());
        return score >= HiringProcess.CODE_PASS ? null : page(a, d, Reason.CODE_REVIEW, score, h.getSubmittedAt(),
                "Coding assignment " + s.total() + " from the AI", "Open the review", codingPage);
    }

    /** The hiring team can start this step now. */
    private Found ready(Application a, Data d, HiringStep next) {
        AssessmentInvite chat = OpeningDashboardService.chat(d, a);
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        TakeHome h = OpeningDashboardService.coding(d, a);
        Integer code = h == null ? null : d.codeScores().get(h.getId());
        return switch (next) {
            case HR -> start(a, d, Reason.HR, 0, passed(d, a, HiringStep.IN_PERSON, "the in person interview",
                    given(d, a, InterviewRound.IN_PERSON)), next, "Book HR round");
            case IN_PERSON -> {
                Said call = passed(d, a, HiringStep.CALL, "the 15 min call", given(d, a, InterviewRound.SCREENING));
                Said said = call != null ? call : passed(d, a, HiringStep.CODING, "the coding assignment", h == null || h.getVerdict() == null ? null
                        : new Said("Coding review: " + h.verdictLabel(), h.getReviewedAt()));
                yield start(a, d, Reason.IN_PERSON, 0, said != null ? said : new Said("Selected for interview", a.getUpdatedAt()), next, "Book interview");
            }
            case CODING -> start(a, d, Reason.CODING, ai == null || ai.getAiScore() == null ? 0 : ai.getAiScore(), passed(d, a, HiringStep.AI_INTERVIEW, "the AI interview", ai == null ? null : chosen(d, ai) != null ? chosen(d, ai) : ai.getAiScore() == null ? null
                    : new Said("AI interview " + ai.getAiScore() + " of 100", ai.getSubmittedAt())),
                    next, "Send assignment");
            case AI_INTERVIEW -> {
                Said said = passed(d, a, HiringStep.CALL, "the 15 min call", chat == null ? given(d, a, InterviewRound.SCREENING)
                        : new Said("Took the AI Coffee Chat" + (chat.getAiScore() == null ? "" : " (" + chat.getAiScore() + ")"), chat.getSubmittedAt()));
                boolean weak = OpeningDashboardService.decided(d, a, HiringStep.CALL) == null && chat != null && chat.getAiScore() != null
                        && chat.getAiScore() < HiringProcess.AI_PASS;
                yield weak ? null : start(a, d, Reason.AI_INTERVIEW, code == null ? 0 : code,
                        code != null ? new Said("Coding score " + code, h.getSubmittedAt()) : said, next, "Send AI interview");
            }
            case CALL -> start(a, d, Reason.CALL, code == null ? 0 : code, code == null ? new Said("Passed both tests", a.getUpdatedAt())
                    : new Said("Coding score " + code + ", and nobody has spoken to them", h.getSubmittedAt()), next, "Arrange the call");
        };
    }

    /** What moved someone to where they are, and when. */
    private record Said(String what, Instant at) {}

    /** The hiring team's own word (PIPE-58) counts before what the app recorded. */
    private static Said passed(Data d, Application a, HiringStep step, String name, Said recorded) {
        StepMark m = d.marks().getOrDefault(a.getId(), Map.of()).get(step);
        return m == null || OpeningDashboardService.decided(d, a, step) == null ? recorded
                : new Said(switch (m.getStatus()) {
                    case PASSED -> "Passed " + name;
                    case SKIPPED -> "Went on without " + name;
                    case NOT_PASSED -> "Didn't pass " + name;
                }, m.getMarkedAt());
    }

    private static Said given(Data d, Application a, InterviewRound round) {
        List<InterviewFeedback> said = OpeningDashboardService.feedback(d, a, round);
        return said.isEmpty() ? null : new Said("Accepted in the " + OpeningDashboardService.roundName(round) + " by " + said.stream()
                .map(f -> name(f.getAuthorName(), f.getAuthorEmail())).distinct().collect(Collectors.joining(", ")),
                said.stream().map(InterviewFeedback::getSubmittedAt).filter(Objects::nonNull).max(Instant::compareTo).orElse(null));
    }

    private static Said chosen(Data d, AssessmentInvite ai) {
        List<AiInterviewVerdict> yes = verdicts(d, ai).stream().filter(v -> v.getDecision() == AiInterviewVerdict.Decision.SELECT).toList();
        return yes.isEmpty() ? null : new Said("Selected after the AI interview by " + yes.stream().map(v -> name(v.getReviewerName(), v.getReviewerEmail()))
                .distinct().collect(Collectors.joining(", ")), yes.getFirst().getCreatedAt());
    }

    private static List<AiInterviewVerdict> verdicts(Data d, AssessmentInvite ai) {
        return d.verdicts().getOrDefault(ai.getId(), List.of());
    }

    private static String name(String name, String email) {
        return name == null || name.isBlank() ? email.split("@")[0] : name;
    }

    private static String reviewedBy(String email) {
        return email == null || email.isBlank() ? "and nobody is reviewing it" : "waiting for " + email.split("@")[0] + "'s review";
    }

    private static HiringStep step(InterviewRound round) {
        return switch (round) {
            case SCREENING -> HiringStep.CALL;
            case IN_PERSON -> HiringStep.IN_PERSON;
            case HR -> HiringStep.HR;
        };
    }

    /** They are past this step already: a later one was started or decided, or they were moved on. */
    private static boolean later(Application a, Data d, HiringStep than) {
        return a.getStage().current() != Stage.SOURCED && than == HiringStep.AI_INTERVIEW
                || d.offers().containsKey(a.getId())
                || Stream.of(HiringStep.values()).filter(s -> s.compareTo(than) >= 0).anyMatch(s -> OpeningDashboardService.decided(d, a, s) != null)
                || Stream.of(InterviewRound.IN_PERSON, InterviewRound.HR).anyMatch(r -> OpeningDashboardService.started(d, a, r))
                || than == HiringStep.AI_INTERVIEW && OpeningDashboardService.coding(d, a) != null;
    }

    private Found start(Application a, Data d, Reason reason, int score, Said said, HiringStep next, String action) {
        return new Found(a, reason, score, row(a, d, said == null ? "Ready" : said.what(), said == null ? a.getUpdatedAt() : said.at(),
                next.name(), action, null));
    }

    private Found page(Application a, Data d, Reason reason, int score, Instant since, String why, String action, String link) {
        return new Found(a, reason, score, row(a, d, why, since, null, action, link));
    }

    private Person row(Application a, Data d, String why, Instant since, String next, String action, String link) {
        List<String> facts = new ArrayList<>(List.of(why));
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        if (OpeningDashboardService.taken(ai) && ai.getAiScore() != null) {
            facts.add("AI interview " + ai.getAiScore());
        }
        PortalProfile portal = PortalProfile.read(a.getPortalProfile());
        Match match = match(a, d, portal);
        if (match != null && !why.equals(match.text())) {
            facts.add(match.text());
        }
        if (portal != null && portal.experience() != null && !portal.experience().isBlank()) {
            facts.add(portal.experience().strip());
        }
        // What they told us counts before what their profile said when it was imported.
        Stream.concat(Stream.of(ai, OpeningDashboardService.chat(d, a)).filter(OpeningDashboardService::taken).map(this::notice),
                        Stream.ofNullable(portal).map(p -> few(p.noticePeriod()))).filter(Objects::nonNull)
                .findFirst().ifPresent(n -> facts.add("Notice: " + n));
        return new Person(a.getId(), a.getCandidate().getName(), a.getCandidate().getPhone(), a.getJob().getId(), a.getJob().getTitle(), facts, since,
                next, action, link, null);
    }

    /** How well they fit the opening: from their résumé, else from the job portal's profile they were imported with (PIPE-16). */
    record Match(int percent, String text) {}

    static Match match(Application a, Data d, PortalProfile portal) {
        Integer fit = d.fit().get(a.getId());
        if (fit != null) {
            return new Match(fit, "Résumé match " + fit + "%");
        }
        return portal == null || portal.matchPercent() == null ? null
                : new Match(portal.matchPercent(), (portal.source() == null ? "Profile" : portal.source()) + " match " + portal.matchPercent() + "%");
    }

    /** Null when there is nothing, or more than a few words. */
    private static String few(String text) {
        return text == null || text.isBlank() || text.strip().length() > 60 ? null : text.strip();
    }

    /** As they said it themselves. */
    private String notice(AssessmentInvite i) {
        InterviewReviews.Stored stored = reviews.read(i);
        InterviewAgent.Review r = stored == null ? null : stored.review();
        return r == null ? null : few(r.noticePeriod());
    }
}
