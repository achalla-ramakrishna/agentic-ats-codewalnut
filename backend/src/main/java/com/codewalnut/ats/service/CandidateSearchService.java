package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.CandidateSearchDtos.CandidateList;
import com.codewalnut.ats.dto.CandidateSearchDtos.Found;
import com.codewalnut.ats.dto.CandidateSearchDtos.Search;
import com.codewalnut.ats.dto.CandidateSearchDtos.Turn;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Row;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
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

/** PIPE-55, PIPE-62: finds candidates across the openings and says what is happening with each one. */
@Service
@RequiredArgsConstructor
public class CandidateSearchService {

    /** How many candidates a page of the list has. */
    static final int PAGE = 50;

    /** What counts as having been in touch, besides messages, emails and meetings. */
    private static final Set<ApplicationEventType> IN_TOUCH = EnumSet.of(ApplicationEventType.CONTACT_LOGGED, ApplicationEventType.EMAIL_SENT,
            ApplicationEventType.WHATSAPP_SENT, ApplicationEventType.TEST_SENT, ApplicationEventType.TEST_SUBMITTED, ApplicationEventType.INTERVIEW_SCHEDULED,
            ApplicationEventType.INTERVIEW_MOVED, ApplicationEventType.DOCS_REQUESTED, ApplicationEventType.SLOT_BOOKED);

    private final AccessPolicy accessPolicy;
    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final MessageRepository messages;
    private final OpeningDashboardService dashboards;
    private final CodeReviewService codeReviews;

    @Transactional(readOnly = true)
    public CandidateList find(AppUser actor, Search s, int page) {
        List<Application> matching = matching(actor, s);
        List<Application> kept = matching.stream().filter(a -> s.status().has(a.getStage())).toList();
        List<Found> found = s.needsSteps() ? narrowed(actor, s, kept) : null;
        int total = found == null ? kept.size() : found.size();
        int pages = Math.max(1, (total + PAGE - 1) / PAGE);
        int at = Math.clamp(page, 0, pages - 1);
        int from = at * PAGE;
        int to = Math.min(total, from + PAGE);
        return new CandidateList(found == null ? describe(actor, kept.subList(from, to)) : found.subList(from, to), total, at, pages,
                s.q() == null ? 0 : matching.size() - total);
    }

    /** The first of everyone the search finds, for a PDF or Ask AI. */
    public record First(List<Found> rows, int total) {}

    /** stage: also only those at this stage; null for any. */
    @Transactional(readOnly = true)
    public First first(AppUser actor, Search s, Stage stage, int most) {
        List<Application> kept = matching(actor, s).stream()
                .filter(a -> s.status().has(a.getStage()) && (stage == null || a.getStage().current() == stage.current())).toList();
        if (s.needsSteps()) {
            List<Found> found = narrowed(actor, s, kept);
            return new First(found.subList(0, Math.min(most, found.size())), found.size());
        }
        return new First(describe(actor, kept.subList(0, Math.min(most, kept.size()))), kept.size());
    }

    @Transactional(readOnly = true)
    public Found one(AppUser actor, UUID applicationId) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        Application a = applications.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found"));
        return describe(actor, List.of(a)).getFirst();
    }

    private List<Application> matching(AppUser actor, Search s) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        if (s.step() != null && !OpeningDashboardService.PLACES.contains(s.step())) {
            throw new IllegalArgumentException("Unknown step");
        }
        return applications.matching(s.q(), s.jobId());
    }

    /** With a score the best come first, with a silence the longest one; otherwise whoever something happened to last. */
    private List<Found> narrowed(AppUser actor, Search s, List<Application> from) {
        Instant quietSince = s.quietDays() == null ? null : Instant.now().minus(Duration.ofDays(s.quietDays()));
        Comparator<Found> latest = Comparator.comparing(Found::lastActivity, Comparator.reverseOrder());
        Comparator<Found> order = s.minScore() != null ? Comparator.comparing(Found::score, Comparator.reverseOrder())
                : s.quietDays() != null ? Comparator.comparing(CandidateSearchService::quietFrom) : latest;
        return describe(actor, from).stream()
                .filter(f -> s.step() == null || s.step().equals(f.step()))
                .filter(f -> s.waitingOn() == null || s.waitingOn() == f.turn())
                // A score out of fewer points can't be compared with a full one (ASMT-59).
                .filter(f -> s.minScore() == null || f.score() != null && f.scoreOf() == 100 && f.score() >= s.minScore())
                .filter(f -> quietSince == null || quietFrom(f).isBefore(quietSince))
                .sorted(order.thenComparing(latest)).toList();
    }

    /** Nobody was ever in touch: quiet since they were added. */
    private static Instant quietFrom(Found f) {
        return f.lastContact() == null ? f.addedAt() : f.lastContact();
    }

    private List<Found> describe(AppUser actor, List<Application> some) {
        if (some.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now();
        Data d = dashboards.load(some.stream().map(Application::getId).collect(Collectors.toSet()));
        Map<UUID, Instant> contact = lastInTouch(some);
        Map<UUID, Summary> scores = accessPolicy.has(actor, Capability.MANAGE_JOBS) ? codeReviews.summaries(some.stream()
                .map(a -> OpeningDashboardService.coding(d, a)).filter(h -> h != null && h.getSubmittedAt() != null).toList()) : Map.of();
        return some.stream().map(a -> {
            Row r = dashboards.row(a, d);
            TakeHome h = OpeningDashboardService.coding(d, a);
            Summary score = h == null ? null : scores.get(h.getId());
            boolean scored = score != null && score.score() != null;
            Instant last = Stream.concat(Stream.ofNullable(contact.get(a.getCandidate().getId())), metOrSent(a, d, now)).max(Instant::compareTo).orElse(null);
            return new Found(a.getId(), a.getCandidate().getName(), a.getCandidate().getEmail(), a.getCandidate().getPhone(), a.getJob().getId(),
                    a.getJob().getTitle(), a.getJob().getClient() == null ? null : a.getJob().getClient().getName(), r.stage(),
                    OpeningDashboardService.place(a, d), Happening.line(a, d, scored ? score.total() : null, now), words(r.waitingOn()),
                    turn(r.waitingOn()), scored ? score.score() : null, scored ? score.most() : null, last, a.getCreatedAt(), r.lastActivity());
        }).toList();
    }

    private Map<UUID, Instant> lastInTouch(List<Application> some) {
        Collection<UUID> people = some.stream().map(a -> a.getCandidate().getId()).collect(Collectors.toSet());
        Map<UUID, Instant> last = new HashMap<>();
        Stream.concat(messages.lastInTouch(people).stream(), events.lastInTouch(people, IN_TOUCH).stream())
                .forEach(r -> last.merge((UUID) r[0], (Instant) r[1], (x, y) -> x.isAfter(y) ? x : y));
        return last;
    }

    /** Assignments that went out or came in, AI interviews they took, and calls that took place. */
    private static Stream<Instant> metOrSent(Application a, Data d, Instant now) {
        return Stream.of(
                        d.coding().getOrDefault(a.getId(), List.of()).stream().flatMap(h -> Stream.of(h.getSentAt(), h.getSubmittedAt())),
                        d.invites().getOrDefault(a.getId(), List.<AssessmentInvite>of()).stream()
                                .flatMap(i -> Stream.of(i.getSentAt(), i.getStartedAt(), i.getSubmittedAt(), i.getLastRemindedAt())),
                        d.interviews().values().stream().filter(i -> i.getApplication().getId().equals(a.getId()) && tookPlace(d, i, now)).map(Interview::getStartAt))
                .flatMap(x -> x).filter(at -> Objects.nonNull(at) && !at.isAfter(now));
    }

    private static boolean tookPlace(Data d, Interview i, Instant now) {
        return i.getStatus() != InterviewStatus.CANCELLED && i.getEndAt().isBefore(now) && !OpeningDashboardService.missed(d, i)
                && (i.getJoined() != null || d.feedback().containsKey(i.getId()));
    }

    static Turn turn(String waitingOn) {
        return waitingOn == null || Set.of("—", "AI", "Interview day").contains(waitingOn) ? Turn.NOBODY : "Candidate".equals(waitingOn) ? Turn.CANDIDATE : Turn.US;
    }

    /** The list is read by several people, so "You" becomes "Us". */
    private static String words(String waitingOn) {
        return waitingOn == null ? "—" : waitingOn.startsWith("You") ? "Us" + waitingOn.substring(3) : waitingOn;
    }
}
