package com.codewalnut.ats.service;

import com.codewalnut.ats.client.InterviewAgent;
import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AutopilotAction;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.JobStatus;
import com.codewalnut.ats.domain.StepMark;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.HomeDtos.People;
import com.codewalnut.ats.dto.HomeDtos.Person;
import com.codewalnut.ats.dto.HomeDtos.StartOfDay;
import com.codewalnut.ats.dto.TrackerDtos.PortalProfile;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AutopilotActionRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import java.time.Duration;
import java.time.Instant;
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
    /**
     * From this score on someone is worth a person's time. Not the Autopilot's bars (PIPE-43): it goes on by itself above those, so
     * the people just below them are the ones who need a person to look.
     */
    static final int GOOD_AI = 60;
    static final int GOOD_MATCH = 50;
    /** Someone spoken to isn't listed again for this long. */
    static final Duration QUIET = Duration.ofDays(2);
    private static final List<ApplicationEventType> CONTACT = List.of(ApplicationEventType.CONTACT_LOGGED, ApplicationEventType.EMAIL_SENT,
            ApplicationEventType.WHATSAPP_SENT);

    private final AccessPolicy accessPolicy;
    private final OpeningDashboardService dashboards;
    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final AutopilotActionRepository actions;
    private final MessageRepository messages;
    private final TakeHomeRepository takeHomes;
    private final InterviewReviews reviews;

    /** Why someone is on the list, nearest to an offer first. contact: the next move is to speak to them. */
    enum Reason {
        GAVE_TIMES(false), HR(true), IN_PERSON(true), CODE_REVIEW(false), CODING(true), AI_REVIEW(false), AI_INTERVIEW(true), CALL(true);

        private final boolean contact;

        Reason(boolean contact) {
            this.contact = contact;
        }
    }

    record Found(Application who, Reason reason, int score, Person row) {

        /** Who has waited longest comes first; of equally good new résumés the latest, who are most likely still looking. */
        private long turn() {
            long at = row.since() == null ? 0 : row.since().toEpochMilli();
            return reason == Reason.CALL ? -at : at;
        }
    }

    @Transactional(readOnly = true)
    public StartOfDay people(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        List<Application> all = applications.inOpenings(JobStatus.OPEN, jobId, null);
        Data d = dashboards.load(all.stream().map(Application::getId).collect(Collectors.toSet()));
        // Someone decides on these first (PIPE-43): calling them now would cross that.
        Set<UUID> maybeOut = actions.findByKindAndStatus("REJECT", AutopilotAction.PROPOSED).stream().map(AutopilotAction::getApplicationId)
                .collect(Collectors.toSet());
        Set<UUID> spokenTo = events.happenedTo(CONTACT, Instant.now().minus(QUIET));
        String codingPage = accessPolicy.has(actor, Capability.REVIEW_AI_INTERVIEWS) ? "/reviews?show=coding" : "/coding-assignments";

        StartOfDay day = ranked(all.stream().filter(a -> !a.getStage().isExit() && !maybeOut.contains(a.getId()))
                .map(a -> find(a, d, codingPage)).filter(Objects::nonNull).toList(), spokenTo);
        return new StartOfDay(day.closest(), withLastEmail(day.fresh()), day.contacted());
    }

    /** Most new people got a first email already: whoever calls them should know. */
    private People withLastEmail(People people) {
        if (people.people().isEmpty()) {
            return people;
        }
        List<UUID> ids = people.people().stream().map(Person::applicationId).toList();
        Map<UUID, Instant> at = Stream.of(messages.lastEmailed(ids), takeHomes.lastEmailed(ids), events.lastEmailed(ids)).flatMap(List::stream)
                .collect(Collectors.toMap(r -> (UUID) r[0], r -> (Instant) r[1], (a, b) -> a.isAfter(b) ? a : b));
        return new People(people.total(), people.people().stream().map(p -> p.emailed(at.get(p.applicationId()))).toList());
    }

    static StartOfDay ranked(List<Found> found, Set<UUID> spokenTo) {
        List<Person> closest = new ArrayList<>();
        List<Person> fresh = new ArrayList<>();
        Set<UUID> listed = new HashSet<>(); // someone in two openings is one person to call
        int contacted = 0;
        for (Found f : found.stream().sorted(Comparator.comparing(Found::reason).thenComparing(Comparator.comparingInt(Found::score).reversed())
                .thenComparingLong(Found::turn)).toList()) {
            if (!listed.add(f.who().getCandidate().getId())) {
                continue;
            }
            if (f.reason().contact && spokenTo.contains(f.who().getId())) {
                contacted++;
            } else {
                (f.reason() == Reason.CALL ? fresh : closest).add(f.row());
            }
        }
        return new StartOfDay(first(closest), first(fresh), contacted);
    }

    private static People first(List<Person> people) {
        return new People(people.size(), List.copyOf(people.subList(0, Math.min(SHOWN, people.size()))));
    }

    /** Null: nothing for the hiring team to do now, or not strong enough to start the day with. */
    private Found find(Application a, Data d, String codingPage) {
        for (InterviewRound round : List.of(InterviewRound.HR, InterviewRound.IN_PERSON, InterviewRound.SCREENING)) {
            InterviewRequest r = OpeningDashboardService.request(d, a, round);
            if (r != null && r.getInterviewId() == null && InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus())
                    && OpeningDashboardService.decided(d, a, step(round)) == null) {
                return page(a, d, Reason.GAVE_TIMES, 0, r.getWindowsAt(), "Gave free times for the " + OpeningDashboardService.roundName(round),
                        "Pick a time", "/interviews");
            }
        }
        String next = OpeningDashboardService.nextStep(a, d);
        if (next != null) {
            return ready(a, d, HiringStep.valueOf(next));
        }
        TakeHome h = OpeningDashboardService.coding(d, a);
        if (h != null && OpeningDashboardService.decided(d, a, HiringStep.CODING) == null) {
            // The last days' work waits in the progress of the day, right above (PIPE-67).
            boolean waits = TakeHome.SUBMITTED.equals(h.getStatus()) && !later(a, d, HiringStep.CODING)
                    && !DayProgressService.tracked(h.getSubmittedAt(), Instant.now());
            return !waits ? null : page(a, d, Reason.CODE_REVIEW, 0, h.getSubmittedAt(), "Handed in the coding assignment, "
                    + reviewedBy(h.getReviewerEmail()), "Open the review", codingPage);
        }
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        if (OpeningDashboardService.taken(ai) && ai.getAiScore() != null && ai.getAiScore() >= GOOD_AI && verdicts(d, ai).isEmpty()
                && !later(a, d, HiringStep.AI_INTERVIEW) && !DayProgressService.tracked(ai.getSubmittedAt(), Instant.now())) {
            return page(a, d, Reason.AI_REVIEW, ai.getAiScore(), ai.getSubmittedAt(), "Did well in the AI interview, "
                    + reviewedBy(ai.getAssignedReviewerEmail()), "See the answers", "/ai-reviews/" + ai.getId());
        }
        return null;
    }

    /** The hiring team can start this step now. */
    private Found ready(Application a, Data d, HiringStep next) {
        AssessmentInvite chat = OpeningDashboardService.chat(d, a);
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        return switch (next) {
            case HR -> start(a, d, Reason.HR, 0, passed(d, a, HiringStep.IN_PERSON, "the in person interview",
                    given(d, a, InterviewRound.IN_PERSON)), next, "Book HR round");
            case IN_PERSON -> {
                TakeHome h = OpeningDashboardService.coding(d, a);
                Said said = passed(d, a, HiringStep.CODING, "the coding assignment", h == null ? null
                        : new Said("Coding review: " + h.verdictLabel(), h.getReviewedAt()));
                yield start(a, d, Reason.IN_PERSON, 0, said != null ? said : new Said("Selected for interview", a.getUpdatedAt()), next, "Book interview");
            }
            case CODING -> start(a, d, Reason.CODING, 0, passed(d, a, HiringStep.AI_INTERVIEW, "the AI interview", ai == null ? null : chosen(d, ai)),
                    next, "Send assignment");
            case AI_INTERVIEW -> {
                Said said = passed(d, a, HiringStep.CALL, "the 15 min call", chat == null ? given(d, a, InterviewRound.SCREENING)
                        : new Said("Took the AI Coffee Chat" + (chat.getAiScore() == null ? "" : " (" + chat.getAiScore() + ")"), chat.getSubmittedAt()));
                boolean weak = OpeningDashboardService.decided(d, a, HiringStep.CALL) == null && chat != null && chat.getAiScore() != null
                        && chat.getAiScore() < GOOD_AI;
                yield weak ? null : start(a, d, Reason.AI_INTERVIEW, 0, said, next, "Send AI interview");
            }
            case CALL -> {
                Match match = match(a, d, PortalProfile.read(a.getPortalProfile()));
                yield match == null || match.percent() < GOOD_MATCH ? null
                        : start(a, d, Reason.CALL, match.percent(), new Said(match.text(), a.getCreatedAt()), next, "Arrange the call");
            }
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
        return a.getStage().current() != com.codewalnut.ats.domain.Stage.SOURCED && than == HiringStep.AI_INTERVIEW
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
    private record Match(int percent, String text) {}

    private static Match match(Application a, Data d, PortalProfile portal) {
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
