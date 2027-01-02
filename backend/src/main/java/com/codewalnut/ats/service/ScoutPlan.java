package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AutopilotAction;
import com.codewalnut.ats.domain.CodeReview;
import com.codewalnut.ats.domain.DocumentKind;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.JobStatus;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.InterviewRequestDtos.Window;
import com.codewalnut.ats.dto.TrackerDtos.PortalProfile;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AutopilotActionRepository;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.repository.CodeReviewRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.service.AutopilotService.Step;
import com.codewalnut.ats.service.HiringProcess.Stands;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * INT-61: what Scout does next for each candidate of an opening where it runs the hiring process (INT-60). Up to the 15 min call nobody
 * of the team has to do anything: the résumé match and the two scores move people on, each gets one reminder, and whoever scores too low
 * or doesn't answer goes on hold, never to Rejected. Scout stops where a person already said no, where the two scores disagree, where
 * someone waits for an answer from us, where somebody of the team deals with them already (a meeting is booked, or they were just written to
 * by hand), and after the call. This only works out the plan; {@link AutopilotEngine} carries it out.
 */
@Service
@RequiredArgsConstructor
public class ScoutPlan {

    /** From this résumé match on somebody gets the AI interview. */
    static final int FIT = StartOfDayService.GOOD_MATCH;
    /** A job portal's profile that names so many of the opening's technologies is worth a closer look, whatever its own match says. */
    private static final int NAMES = 3;
    static final int DAYS = HiringProcess.limit(HiringStep.AI_INTERVIEW.name());
    static final int CALL_MINUTES = 15;
    static final int EMAILS_A_DAY = 200;
    static final int EMAILS_A_RUN = 40;
    /** After a deadline, before somebody goes on hold: late work and late emails still come in. */
    private static final Duration GRACE = Duration.ofDays(1);
    private static final Duration AGAIN = Duration.ofDays(1);

    static final String ASK_RESUME = "ASK_RESUME";
    static final String MAKE_RESUME = "MAKE_RESUME";
    static final String REMIND_CODING = "REMIND_CODING";
    static final String ASK_ACCESS = "ASK_ACCESS";
    static final String REVIEW_CODE = "REVIEW_CODE";
    static final String ASK_FOR_CALL = "ASK_FOR_CALL";
    static final String BOOK_CALL = "BOOK_CALL";
    /** INT-65: the tests they didn't finish are open again, with one reminder about both. */
    static final String REOPEN = "REOPEN";
    static final int MORE_DAYS = 3;
    static final String HOLD = "HOLD";
    static final String BACK = "BACK";

    /** What sends the candidate something, the nearest to an offer first. */
    static final List<String> EMAILS = List.of(BOOK_CALL, ASK_FOR_CALL, "SEND_CODING", ASK_ACCESS, REMIND_CODING, "REMIND", REOPEN, "SECOND_CHANCE", "SEND_AI_INTERVIEW",
            ASK_RESUME);

    /** What goes on while somebody of the team deals with them: the tests and the code they have. */
    private static final Set<String> MEANWHILE = Set.of("REMIND", REMIND_CODING, REVIEW_CODE, ASK_ACCESS, "FLAG", BOOK_CALL);

    /** INT-65: what goes on where a person decides everything else. */
    private static final Set<String> REMINDERS = Set.of("REMIND", REMIND_CODING, REOPEN);

    private final OpeningDashboardService dashboards;
    private final StartOfDayService startOfDay;
    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final AutopilotActionRepository actions;
    private final MessageRepository messages;
    private final TakeHomeRepository takeHomes;
    private final CodeReviewRepository codeReviews;
    private final CandidateDocumentRepository documents;
    private final ObjectMapper objectMapper;

    /** Candidates hear from Scout on working days between 9 and 6, India time; off in tests, which run at any hour. */
    @Value("${ats.autopilot.quiet-weekends:true}")
    private boolean quiet = true;

    /** What the plan needs to know besides the steps themselves. wrote: when they last wrote to us; moved: when their stage last changed; done: what Scout did, by application. */
    private record Known(Map<UUID, Instant> emailed, Map<UUID, Instant> wrote, Map<UUID, Instant> moved, Set<UUID> waiting, Set<UUID> resumes, Set<UUID> made, Map<UUID, List<AutopilotAction>> done) {

        private boolean did(UUID id, String kind, String ref) {
            return last(id, kind, ref) != null;
        }

        private AutopilotAction last(UUID id, String kind, String ref) {
            return done.getOrDefault(id, List.of()).stream().filter(a -> kind.equals(a.getKind()) && (ref == null || ref.equals(a.getRefKey())))
                    .filter(a -> AutopilotAction.DONE.equals(a.getStatus())).max(Comparator.comparing(AutopilotAction::getCreatedAt)).orElse(null);
        }

        /** When somebody of the team last emailed them, unless that was Scout. */
        private Instant byHand(UUID id) {
            Instant at = emailed.get(id);
            return at == null || done.getOrDefault(id, List.of()).stream().anyMatch(a -> EMAILS.contains(a.getKind())
                    && Duration.between(at, a.getCreatedAt()).abs().compareTo(Duration.ofMinutes(10)) < 0) ? null : at;
        }

        private boolean wroteSince(UUID id, Instant since) {
            Instant at = wrote.get(id);
            return at != null && (since == null || at.isAfter(since));
        }
    }

    /** The whole plan, whatever the hour: what is left out now is done later. Call inside a transaction. */
    List<Step> steps(UUID jobId, Instant now) {
        List<Application> mine = applications.inOpenings(JobStatus.OPEN, jobId, null).stream().filter(a -> active(a) || picked(a) || a.getStage() == Stage.ON_HOLD).toList();
        if (mine.isEmpty()) {
            return List.of();
        }
        // Someone in two openings is one person: only where they got furthest do they hear from Scout.
        Set<UUID> people = mine.stream().map(a -> a.getCandidate().getId()).collect(Collectors.toSet());
        List<Application> elsewhere = applications.inOpenings(JobStatus.OPEN, null, null).stream()
                .filter(a -> !a.getJob().getId().equals(jobId) && !a.getStage().isExit() && people.contains(a.getCandidate().getId())).toList();
        Set<UUID> ids = Stream.concat(mine.stream(), elsewhere.stream()).map(Application::getId).collect(Collectors.toSet());
        Data d = dashboards.load(ids);
        Known k = known(mine);
        Map<UUID, List<Application>> twins = elsewhere.stream().collect(Collectors.groupingBy(a -> a.getCandidate().getId()));

        return mine.stream().filter(a -> a.getCandidate().getEmail() != null && !a.getCandidate().getEmail().isBlank())
                .filter(a -> twins.getOrDefault(a.getCandidate().getId(), List.of()).stream().noneMatch(t -> ahead(t, a, d)))
                .map(a -> next(a, d, k, now)).filter(Objects::nonNull)
                .filter(s -> !tried(k.done().getOrDefault(s.applicationId(), List.of()), s, now))
                .sorted(Comparator.comparingInt(s -> EMAILS.indexOf(s.kind()))).toList();
    }

    /** What of it happens in this run: emails only in working hours, and not too many a day. */
    List<Step> now(List<Step> all, Instant now) {
        long left = !working(now) ? 0 : Math.min(EMAILS_A_RUN, EMAILS_A_DAY
                - actions.countByKindInAndStatusAndCreatedAtAfter(EMAILS, AutopilotAction.DONE, now.atZone(AutopilotEngine.INDIA).toLocalDate().atStartOfDay(AutopilotEngine.INDIA).toInstant()));
        return Stream.concat(all.stream().filter(s -> !EMAILS.contains(s.kind())), all.stream().filter(s -> EMAILS.contains(s.kind())).limit(Math.max(0, left))).toList();
    }

    boolean working(Instant now) {
        ZonedDateTime t = now.atZone(AutopilotEngine.INDIA);
        return !quiet || t.getDayOfWeek() != DayOfWeek.SATURDAY && t.getDayOfWeek() != DayOfWeek.SUNDAY && t.getHour() >= 9 && t.getHour() < 18;
    }

    /** Picked for an interview by hand, interviewed, shortlisted: people decide from there. */
    private static boolean active(Application a) {
        return a.getStage().current() == Stage.SOURCED;
    }

    /** Picked for an interview that is still to be booked. */
    private static boolean picked(Application a) {
        return a.getStage().current() == Stage.SELECTED_FOR_INTERVIEW;
    }

    /**
     * Scout goes on with them by itself, so nobody of the team has to act. Not when a person was asked to decide, said no, or has to look
     * because the two scores disagree.
     */
    static boolean alone(Application a, Data d) {
        String at = OpeningDashboardService.place(a, d);
        if (!active(a) || a.getCandidate().getEmail() == null || a.getCandidate().getEmail().isBlank() || at == null
                || OpeningDashboardService.PLACES.indexOf(at) >= OpeningDashboardService.PLACES.indexOf(HiringStep.IN_PERSON.name())
                || d.marks().getOrDefault(a.getId(), Map.of()).values().stream().anyMatch(m -> !m.getStatus().opensNext())
                || HiringProcess.stands(a, d, HiringStep.CALL) == Stands.TO_DECIDE || doubtful(a, d)
                // Scout books the call within the hour; if it couldn't, a person picks the time.
                || gaveTimes(a, d) != null && gaveTimes(a, d).getWindowsAt().isBefore(Instant.now().minus(Duration.ofHours(3)))) {
            return false;
        }
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        TakeHome h = OpeningDashboardService.coding(d, a);
        boolean reviewed = h != null && TakeHome.REVIEWED.equals(h.getStatus()) && HiringProcess.stands(a, d, HiringStep.CODING) == Stands.TO_DECIDE;
        if (reviewed || !OpeningDashboardService.taken(ai)) {
            return !reviewed;
        }
        Integer code = h == null ? null : d.codeScores().get(h.getId());
        return ai.getEvaluation() != AssessmentInvite.Evaluation.FAILED && (HiringProcess.stands(a, d, HiringStep.AI_INTERVIEW) != Stands.TO_DECIDE
                || d.verdicts().getOrDefault(ai.getId(), List.of()).isEmpty() && (code == null || code < HiringProcess.CODE_PASS));
    }

    private static boolean ahead(Application other, Application a, Data d) {
        int there = OpeningDashboardService.PLACES.indexOf(OpeningDashboardService.place(other, d));
        int here = OpeningDashboardService.PLACES.indexOf(OpeningDashboardService.place(a, d));
        return there > here || there == here && other.getCreatedAt().isBefore(a.getCreatedAt());
    }

    /** What failed is tried again after some hours; the rest happens once. */
    private static boolean tried(List<AutopilotAction> done, Step s, Instant now) {
        return done.stream().filter(a -> s.kind().equals(a.getKind()) && s.refKey().equals(a.getRefKey()))
                .anyMatch(a -> !AutopilotAction.FAILED.equals(a.getStatus()) || a.getCreatedAt().isAfter(now.minus(Duration.ofHours(6))));
    }

    private Known known(List<Application> mine) {
        Set<UUID> ids = mine.stream().map(Application::getId).collect(Collectors.toSet());
        Map<UUID, UUID> who = mine.stream().collect(Collectors.toMap(Application::getId, a -> a.getCandidate().getId()));
        Map<Object, Set<UUID>> files = documents.kindsFor(new HashSet<>(who.values())).stream()
                .collect(Collectors.groupingBy(r -> r[1], Collectors.mapping(r -> (UUID) r[0], Collectors.toSet())));
        Set<UUID> own = files.getOrDefault(DocumentKind.ORIGINAL_RESUME, Set.of());
        Set<UUID> made = files.getOrDefault(DocumentKind.GENERATED_RESUME, Set.of());
        return new Known(latest(List.of(messages.lastEmailed(ids), takeHomes.lastEmailed(ids), events.lastEmailed(ids))),
                latest(List.of(messages.lastWritten(ids), events.lastWritten(ids))), latest(List.of(events.lastMoved(ids))), startOfDay.unanswered().keySet(),
                ids.stream().filter(id -> own.contains(who.get(id))).collect(Collectors.toSet()),
                ids.stream().filter(id -> made.contains(who.get(id))).collect(Collectors.toSet()),
                actions.findByApplicationIdIn(ids).stream().collect(Collectors.groupingBy(AutopilotAction::getApplicationId)));
    }

    private static Map<UUID, Instant> latest(Collection<List<Object[]>> found) {
        Map<UUID, Instant> at = new HashMap<>();
        found.stream().flatMap(List::stream).forEach(r -> at.merge((UUID) r[0], (Instant) r[1], (x, y) -> x.isAfter(y) ? x : y));
        return at;
    }

    // ---- one candidate ----

    private Step next(Application a, Data d, Known k, Instant now) {
        if (a.getStage() == Stage.ON_HOLD) {
            return back(a, d, k);
        }
        Step s = due(a, d, k, now);
        return s == null || withAPerson(a, d, k, s, now) ? null : s;
    }

    /**
     * Somebody of the team deals with them: a meeting is coming up, they were asked for times for one, or they were written to by hand after
     * their last result. Then no new test goes out and nobody is put on hold; an email or a question may take three working days.
     */
    private static boolean withAPerson(Application a, Data d, Known k, Step s, Instant now) {
        if (MEANWHILE.contains(s.kind())) {
            return false;
        }
        UUID person = a.getCandidate().getId();
        if (d.interviews().values().stream().anyMatch(i -> i.getApplication().getCandidate().getId().equals(person) && i.getEndAt().isAfter(now)
                && i.getStatus() != InterviewStatus.CANCELLED)) {
            return true;
        }
        InterviewRequest asked = OpeningDashboardService.request(d, a, InterviewRound.SCREENING);
        if (asked != null && asked.getInterviewId() == null && InterviewRequest.WAITING.equals(asked.getStatus()) && recent(asked.getCreatedAt(), now)) {
            return true;
        }
        Instant wrote = k.byHand(a.getId());
        return Set.of("SEND_CODING", ASK_FOR_CALL, REOPEN, HOLD).contains(s.kind()) && wrote != null && wrote.isAfter(HiringProcess.lastResult(a, d, now)) && recent(wrote, now);
    }

    private static boolean recent(Instant at, Instant now) {
        return !HiringProcess.workingDaysAfter(at, DAYS).isBefore(LocalDate.ofInstant(now, AutopilotEngine.INDIA));
    }

    /** They gave times for the 15 min call, and nobody picked one yet. */
    private static InterviewRequest gaveTimes(Application a, Data d) {
        InterviewRequest r = OpeningDashboardService.request(d, a, InterviewRound.SCREENING);
        return r != null && r.getInterviewId() == null && InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus()) ? r : null;
    }

    /** One of the times still fits the call, Monday to Friday from 9 to 6: Scout books no other (AutopilotEngine.slot). */
    static boolean workable(List<Window> given, int minutes, Instant now) {
        LocalDateTime earliest = LocalDateTime.ofInstant(now.plus(Duration.ofHours(3)), AutopilotEngine.INDIA);
        return given.stream().filter(w -> w.date().getDayOfWeek() != DayOfWeek.SATURDAY && w.date().getDayOfWeek() != DayOfWeek.SUNDAY).anyMatch(w -> {
            LocalDateTime from = Stream.of(w.date().atTime(w.from()), w.date().atTime(9, 0), earliest).max(Comparator.naturalOrder()).orElseThrow();
            LocalDateTime to = w.to().isAfter(LocalTime.of(18, 0)) ? w.date().atTime(18, 0) : w.date().atTime(w.to());
            return !from.plusMinutes(minutes).isAfter(to);
        });
    }

    /**
     * The AI interview was too low, or a reviewer said no to it, and still a meeting was arranged afterwards: whether they get the coding
     * assignment is for the person who arranged it.
     */
    private static boolean doubtful(Application a, Data d) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        return ai != null && OpeningDashboardService.taken(ai) && !HiringProcess.interviewPassed(a, d)
                && OpeningDashboardService.marked(d, a, HiringStep.AI_INTERVIEW) == null && HiringProcess.stands(a, d, HiringStep.AI_INTERVIEW) == Stands.PASSED
                && HiringProcess.stands(a, d, HiringStep.CODING) == Stands.NOT_STARTED;
    }

    private Step due(Application a, Data d, Known k, Instant now) {
        UUID id = a.getId();
        String at = OpeningDashboardService.place(a, d);
        // A question or "I want to withdraw" needs a person's answer first; so does a "no" somebody gave.
        if (at == null || k.waiting().contains(id) || d.marks().getOrDefault(id, Map.of()).values().stream().anyMatch(m -> !m.getStatus().opensNext())) {
            return null;
        }
        // Further on, or a call nobody wrote about: a person decides, but the tests they have are still theirs to finish.
        if (!active(a) || OpeningDashboardService.PLACES.indexOf(at) >= OpeningDashboardService.PLACES.indexOf(HiringStep.IN_PERSON.name())
                || HiringProcess.stands(a, d, HiringStep.CALL) == Stands.TO_DECIDE) {
            return onlyReminds(a, d, k, now);
        }
        InterviewRequest times = gaveTimes(a, d);
        if (times != null) {
            List<Window> given = windows(times);
            if (workable(given, times.getDurationMinutes(), now)) {
                return new Step(id, a.getCandidate().getName(), BOOK_CALL, times.getId().toString(), "Booked the 15 min call", times.getId(), given);
            }
            if (!k.did(id, "FLAG", times.getId() + ":times")) {
                return step(a, "FLAG", times.getId() + ":times", "Needs a person: none of the times they gave for the 15 min call is still ahead on a working day", null);
            }
        }
        if (HiringProcess.RESUME.equals(at)) {
            return resume(a, d, k, now);
        }
        TakeHome h = OpeningDashboardService.coding(d, a);
        if (h != null && h.getSubmittedAt() != null && !TakeHome.REVIEWED.equals(h.getStatus()) && !d.codeScores().containsKey(h.getId())
                && HiringProcess.stands(a, d, HiringStep.CODING) != Stands.PASSED) {
            return score(a, h, k, now);
        }
        return switch (HiringStep.valueOf(at)) {
            case AI_INTERVIEW -> aiInterview(a, d, h, k, now);
            case CODING -> coding(a, d, h, k, now);
            case CALL -> call(a, d);
            default -> null;
        };
    }

    private Step resume(Application a, Data d, Known k, Instant now) {
        UUID id = a.getId();
        Integer fit = d.fit().get(id);
        if (fit != null) {
            return fit >= FIT ? step(a, "SEND_AI_INTERVIEW", "ai", "Sent the AI interview (résumé match " + fit + "%)", null)
                    : hold(a, "RESUME:fit", "Résumé match " + fit + "%, below " + FIT + "%");
        }
        if (k.resumes().contains(id)) {
            return null; // the AI reads it first
        }
        PortalProfile portal = PortalProfile.read(a.getPortalProfile());
        StartOfDayService.Match match = StartOfDayService.match(a, d, portal);
        boolean named = BestFirst.names(a.getJob(), portal) >= NAMES;
        // INT-62: a good profile goes on without a résumé. The ATS writes down what the portal told us, and the tests say the rest.
        if (ProfileResumeService.enough(portal) && (match == null ? named : match.percent() >= FIT)) {
            String fits = match == null ? "the profile names the opening's technologies" : match.text();
            return k.made().contains(id) ? step(a, "SEND_AI_INTERVIEW", "ai", "Sent the AI interview (" + fits + ")", null)
                    : step(a, MAKE_RESUME, "resume", "Made an ATS Generated résumé from the profile (" + fits + ")", null);
        }
        boolean low = match != null && match.percent() < FIT;
        if (low && !named) {
            return hold(a, "RESUME:fit", match.text() + ", below " + FIT + "%");
        }
        Instant emailed = k.emailed().get(id);
        if (emailed == null) {
            return step(a, ASK_RESUME, "resume", "Asked for the résumé" + (match == null ? "" : " (" + match.text() + ")"), null);
        }
        HiringProcess.Clock clock = HiringProcess.clock(a, d, emailed, now);
        if (clock == null || !clock.late()) {
            return null;
        }
        return k.wroteSince(id, clock.since()) ? step(a, "FLAG", HiringProcess.RESUME + ":wrote", "Needs a person: wrote to us, but sent no résumé", null)
                : low ? hold(a, HiringProcess.RESUME, match.text() + ", below " + FIT + "%, and no résumé to say otherwise")
                        : step(a, "FLAG", HiringProcess.RESUME + ":none", "Needs a person: no résumé, and too few details to make one from", null);
    }

    private Step aiInterview(Application a, Data d, TakeHome h, Known k, Instant now) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        if (HiringProcess.stands(a, d, HiringStep.AI_INTERVIEW) == Stands.NOT_STARTED) {
            // Their code is already known to be too low: an hour of AI interview wouldn't change that.
            if (h != null && !TakeHome.REVIEWED.equals(h.getStatus()) && d.codeScores().containsKey(h.getId())
                    && HiringProcess.stands(a, d, HiringStep.CODING) == Stands.TO_DECIDE) {
                return lowCode(a, d, h);
            }
            return step(a, "SEND_AI_INTERVIEW", "ai", "Sent the AI interview", null);
        }
        if (!OpeningDashboardService.taken(ai)) {
            // Only while they can still take it: whoever let the deadline pass goes on hold, not on to the next test.
            Step both = ai.getDueAt() == null || ai.getDueAt().isAfter(now) ? alongside(a, d, h, k, now) : null;
            return both != null ? both : open(a, d, ai, k, now);
        }
        if (ai.getEvaluation() == AssessmentInvite.Evaluation.FAILED) {
            return step(a, "FLAG", ai.getId() + ":score", "Needs a person: the AI interview couldn't be scored", null);
        }
        if (ai.getEvaluation() != AssessmentInvite.Evaluation.DONE || ai.getAiScore() == null || !d.verdicts().getOrDefault(ai.getId(), List.of()).isEmpty()) {
            return null; // being scored, or a reviewer said no
        }
        if (h != null && h.getSubmittedAt() == null && h.getDueAt().plus(GRACE).isAfter(now)) {
            return null; // the code they are writing may still speak for them
        }
        Integer code = h == null ? null : d.codeScores().get(h.getId());
        String low = "AI interview " + ai.getAiScore() + ", below " + HiringProcess.AI_PASS;
        return code != null && code >= HiringProcess.CODE_PASS
                ? step(a, "FLAG", ai.getId() + ":decide", "Needs a person: " + low + ", but the coding score is " + code, null)
                : hold(a, ai.getId() + ":score", low);
    }

    /**
     * INT-63: the coding assignment goes out right after the AI interview, so candidates can do either first; whichever is handed in is
     * scored at once. Only while the AI interview isn't taken yet: who already has a score goes on as before. The call still needs both
     * to pass. One reminder for the code while it is open.
     */
    private Step alongside(Application a, Data d, TakeHome h, Known k, Instant now) {
        if (!d.marks().getOrDefault(a.getId(), Map.of()).isEmpty() || k.did(a.getId(), REOPEN, null)) {
            return null; // the team has taken a step with them by hand, or Scout opened what they missed: no more tests on top
        }
        if (HiringProcess.stands(a, d, HiringStep.CODING) == Stands.NOT_STARTED) {
            return step(a, "SEND_CODING", "coding", "Sent the coding assignment alongside the AI interview", null);
        }
        if (h != null && h.getSubmittedAt() == null && !TakeHome.REVIEWED.equals(h.getStatus()) && h.getDueAt() != null && h.getDueAt().isAfter(now)
                && h.getDueAt().isBefore(now.plus(Duration.ofDays(1))) && !k.did(a.getId(), REMIND_CODING, h.getId() + ":due")) {
            return step(a, REMIND_CODING, h.getId() + ":due", "Reminded: coding assignment due within a day", h.getId());
        }
        return null;
    }

    /** One reminder while it is open; a second chance only for somebody who came back from hold. */
    private Step open(Application a, Data d, AssessmentInvite ai, Known k, Instant now) {
        UUID id = a.getId();
        if (ai.getDueAt() == null || ai.getDueAt().isAfter(now)) {
            boolean soon = ai.getDueAt() != null && ai.getDueAt().isBefore(now.plus(Duration.ofDays(1)));
            boolean unopened = ai.getStatus() == AssessmentInvite.Status.SENT && ai.getSentAt() != null && ai.getSentAt().isBefore(now.minus(Duration.ofDays(2)));
            return ai.getReminderCount() == 0 && ai.getStatus() == AssessmentInvite.Status.SENT && (soon || unopened) && !k.did(id, REOPEN, null)
                    ? step(a, "REMIND", ai.getId() + ":due", "Reminded: AI interview " + (soon ? "due within a day" : "not started yet"), ai.getId()) : null;
        }
        if (k.did(id, BACK, null) && !k.did(id, "SECOND_CHANCE", ai.getId().toString()) && ai.getStatus() != AssessmentInvite.Status.STARTED) {
            return step(a, "SECOND_CHANCE", ai.getId().toString(), "Back from hold: the AI interview is open for 2 more days", ai.getId());
        }
        Step again = reopen(a, d, k, now);
        return again != null ? again : ai.getDueAt().plus(GRACE).isBefore(now) ? unanswered(a, d, HiringStep.AI_INTERVIEW.name(), since(id, ai.getSentAt(), k), k) : null;
    }

    /** INT-65: a test they can't finish any more, or that nobody is waiting for: the AI interview whose link ended, the assignment not handed in. */
    record Missed(AssessmentInvite ai, TakeHome code) {}

    /** Null: nothing ended. The assignment comes along when it is the AI interview that ended, also one sent from somebody's own mailbox. */
    static Missed missed(Application a, Data d, Instant now) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        boolean ended = ai != null && OpeningDashboardService.marked(d, a, HiringStep.AI_INTERVIEW) == null && ai.getDueAt() != null && !ai.getDueAt().isAfter(now)
                && (ai.getStatus() == AssessmentInvite.Status.SENT || ai.getStatus() == AssessmentInvite.Status.EXPIRED);
        TakeHome h = OpeningDashboardService.coding(d, a);
        if (h == null && ended) {
            h = d.coding().getOrDefault(a.getId(), List.of()).stream().filter(x -> x.isUnanswered() && !TakeHome.CANCELLED.equals(x.getStatus()))
                    .max(Comparator.comparing(TakeHome::getSentAt)).orElse(null);
        }
        if (h != null && (h.getSubmittedAt() != null || TakeHome.REVIEWED.equals(h.getStatus()) || OpeningDashboardService.marked(d, a, HiringStep.CODING) != null
                || !ended && h.getDueAt().isAfter(now))) {
            h = null;
        }
        return ended || h != null ? new Missed(ended ? ai : null, h) : null;
    }

    /**
     * INT-65: everybody hears from Scout once before they leave the process, also when the deadline had passed before Scout came: what they
     * didn't finish is open for three more days. Not after a reminder from Scout while it was open: one is enough.
     */
    private static Step reopen(Application a, Data d, Known k, Instant now) {
        Missed m = missed(a, d, now);
        UUID id = a.getId();
        if (m == null || k.did(id, REOPEN, null) || m.ai() != null && (k.did(id, "REMIND", m.ai().getId() + ":due") || k.did(id, "SECOND_CHANCE", m.ai().getId().toString()))
                || m.ai() == null && k.did(id, REMIND_CODING, m.code().getId() + ":due")) {
            return null;
        }
        UUID about = m.ai() != null ? m.ai().getId() : m.code().getId();
        String what = m.ai() == null ? "coding assignment" : m.code() == null ? "AI interview" : "AI interview and coding assignment";
        return step(a, REOPEN, about.toString(), "Reminded, and open for " + MORE_DAYS + " more days (" + what + ")", about);
    }

    /** From when on an answer counts: after the tests were opened again, what they wrote before doesn't. */
    private static Instant since(UUID id, Instant sent, Known k) {
        AutopilotAction again = k.last(id, REOPEN, null);
        return again == null || again.getCreatedAt().isBefore(sent) ? sent : again.getCreatedAt();
    }

    /**
     * INT-65: a person decides how they go on (picked for an interview, or nobody wrote how the call went), but a test they were sent is
     * still theirs to finish: Scout reminds them, and does nothing else. Not once the in person interview is arranged.
     */
    private Step onlyReminds(Application a, Data d, Known k, Instant now) {
        if (!active(a) && !picked(a) || d.offers().containsKey(a.getId()) || OpeningDashboardService.started(d, a, InterviewRound.IN_PERSON)
                || OpeningDashboardService.started(d, a, InterviewRound.HR) || OpeningDashboardService.decided(d, a, HiringStep.IN_PERSON) != null) {
            return null;
        }
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        TakeHome h = OpeningDashboardService.coding(d, a);
        Step s = ai != null && !OpeningDashboardService.taken(ai) && OpeningDashboardService.marked(d, a, HiringStep.AI_INTERVIEW) == null ? open(a, d, ai, k, now)
                : h != null && h.getSubmittedAt() == null && OpeningDashboardService.marked(d, a, HiringStep.CODING) == null ? coding(a, d, h, k, now) : null;
        return s != null && REMINDERS.contains(s.kind()) ? s : null;
    }

    private Step coding(Application a, Data d, TakeHome h, Known k, Instant now) {
        Stands stands = HiringProcess.stands(a, d, HiringStep.CODING);
        if (stands == Stands.NOT_STARTED) {
            AssessmentInvite ai = OpeningDashboardService.ai(d, a);
            Step send = step(a, "SEND_CODING", "coding", "Sent the coding assignment" + (ai == null || ai.getAiScore() == null ? "" : " (AI interview " + ai.getAiScore() + ")"), null);
            if (doubtful(a, d)) {
                return withAPerson(a, d, k, send, now) ? null : step(a, "FLAG", ai.getId() + ":coding", "Needs a person: " + (d.verdicts().getOrDefault(ai.getId(), List.of()).isEmpty()
                        ? "AI interview " + ai.getAiScore() + ", below " + HiringProcess.AI_PASS : "the reviewer of the AI interview said no")
                        + ", but a meeting was arranged after it", null);
            }
            return send;
        }
        if (h == null || TakeHome.REVIEWED.equals(h.getStatus())) {
            return null; // a person reviewed it and said no
        }
        if (h.getSubmittedAt() != null) {
            return stands == Stands.TO_DECIDE ? lowCode(a, d, h) : null;
        }
        if (h.getDueAt().isAfter(now)) {
            return h.getDueAt().isBefore(now.plus(Duration.ofDays(1))) && !k.did(a.getId(), REOPEN, null) ? step(a, REMIND_CODING, h.getId() + ":due", "Reminded: coding assignment due within a day", h.getId()) : null;
        }
        Step again = reopen(a, d, k, now);
        return again != null ? again : h.getDueAt().plus(GRACE).isBefore(now) ? unanswered(a, d, HiringStep.CODING.name(), since(a.getId(), h.getSentAt(), k), k) : null;
    }

    /** They handed in code that has no score yet. */
    private Step score(Application a, TakeHome h, Known k, Instant now) {
        CodeReview last = codeReviews.findByTakeHomeIdOrderByVersionDesc(h.getId()).stream().findFirst().orElse(null);
        if (last == null) {
            return step(a, REVIEW_CODE, h.getId() + ":1", "Started scoring the code", h.getId());
        }
        if (CodeReview.RUNNING.equals(last.getStatus()) || CodeReview.DONE.equals(last.getStatus())) {
            return null;
        }
        AutopilotAction asked = k.last(a.getId(), ASK_ACCESS, h.getId().toString());
        if (CodeReview.BLOCKED.equals(last.getStatus()) && asked == null) {
            return step(a, ASK_ACCESS, h.getId().toString(), "Asked to open up the code: the link can't be read", h.getId());
        }
        if (asked != null && asked.getCreatedAt().isBefore(now.minus(Duration.ofDays(DAYS)))) {
            return k.wroteSince(a.getId(), asked.getCreatedAt()) ? step(a, "FLAG", h.getId() + ":code", "Needs a person: wrote back, but the code still can't be read", null)
                    : hold(a, h.getId() + ":code", "The code can't be opened, and no answer within " + DAYS + " days");
        }
        List<AutopilotAction> tries = k.done().getOrDefault(a.getId(), List.of()).stream().filter(x -> REVIEW_CODE.equals(x.getKind()) && x.getRefKey().startsWith(h.getId().toString())).toList();
        if (asked == null && tries.size() >= DAYS) {
            return step(a, "FLAG", h.getId() + ":failed", "Needs a person: the code couldn't be scored", null);
        }
        return last.getRequestedAt().isBefore(now.minus(AGAIN)) ? step(a, REVIEW_CODE, h.getId() + ":" + (tries.size() + 1), "Tried to score the code again", h.getId()) : null;
    }

    private static Step call(Application a, Data d) {
        return HiringProcess.stands(a, d, HiringStep.CALL) == Stands.NOT_STARTED
                ? step(a, ASK_FOR_CALL, "call", "Passed both tests: asked for times for the 15 min call", null) : null;
    }

    /** Somebody Scout put on hold comes back when they write, take the interview, hand in their work or send a résumé. */
    private static Step back(Application a, Data d, Known k) {
        AutopilotAction held = k.last(a.getId(), HOLD, null);
        AutopilotAction back = k.last(a.getId(), BACK, null);
        Instant moved = k.moved().get(a.getId());
        if (held == null || back != null && back.getCreatedAt().isAfter(held.getCreatedAt()) || moved != null && moved.isAfter(held.getCreatedAt())) {
            return null; // on hold because a person said so
        }
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        TakeHome h = OpeningDashboardService.coding(d, a);
        boolean resume = held.getRefKey().startsWith(HiringProcess.RESUME) && d.fit().getOrDefault(a.getId(), 0) >= FIT;
        boolean work = Stream.of(ai == null ? null : ai.getSubmittedAt(), h == null ? null : h.getSubmittedAt()).anyMatch(t -> t != null && t.isAfter(held.getCreatedAt()));
        return resume || work || !held.getRefKey().endsWith(":score") && !held.getRefKey().endsWith(":fit") && k.wroteSince(a.getId(), held.getCreatedAt())
                ? step(a, BACK, held.getId().toString(), "Back in the process: " + (resume ? "the résumé came" : work ? "handed in after all" : "wrote back"), null) : null;
    }

    private static Step unanswered(Application a, Data d, String place, Instant since, Known k) {
        if (k.wroteSince(a.getId(), since)) {
            return step(a, "FLAG", place + ":wrote", "Needs a person: missed the deadline, but wrote to us", null);
        }
        // Somebody of the team said yes to them while they had the test: that isn't undone behind their back.
        if (d.marks().getOrDefault(a.getId(), Map.of()).values().stream().anyMatch(m -> m.getStatus() == StepStatus.PASSED && m.getMarkedAt().isAfter(since))) {
            return step(a, "FLAG", place + ":passed", "Needs a person: you passed them, but there was " + HiringProcess.heldBecause(place).replaceFirst("^No", "no"), null);
        }
        // Somebody who came back once can go on hold once more.
        long before = k.done().getOrDefault(a.getId(), List.of()).stream().filter(x -> BACK.equals(x.getKind())).count();
        return hold(a, before == 0 ? place : place + ":" + (before + 1), HiringProcess.heldBecause(place));
    }

    private static Step lowCode(Application a, Data d, TakeHome h) {
        return hold(a, h.getId() + ":score", "Coding score " + d.codeScores().get(h.getId()) + ", below " + HiringProcess.CODE_PASS);
    }

    private static Step hold(Application a, String ref, String why) {
        return step(a, HOLD, ref, why, null);
    }

    private static Step step(Application a, String kind, String ref, String detail, UUID about) {
        return new Step(a.getId(), a.getCandidate().getName(), kind, ref, detail, about, null);
    }

    private List<Window> windows(InterviewRequest r) {
        try {
            return r.getWindowsJson() == null ? List.of() : objectMapper.readValue(r.getWindowsJson(), new TypeReference<List<Window>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }
}
