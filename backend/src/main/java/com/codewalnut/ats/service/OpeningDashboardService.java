package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEvent;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AutopilotAction;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepMark;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Dashboard;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Event;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Flow;
import com.codewalnut.ats.dto.OpeningDashboardDtos.FlowCoding;
import com.codewalnut.ats.dto.OpeningDashboardDtos.FlowLadder;
import com.codewalnut.ats.dto.OpeningDashboardDtos.FlowRow;
import com.codewalnut.ats.dto.OpeningDashboardDtos.FunnelStep;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Journey;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Row;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Step;
import com.codewalnut.ats.dto.OpeningDashboardDtos.StepLink;
import com.codewalnut.ats.repository.AiInterviewVerdictRepository;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.AutopilotActionRepository;
import com.codewalnut.ats.repository.AutopilotSettingRepository;
import com.codewalnut.ats.repository.CandidateInsightRepository;
import com.codewalnut.ats.repository.InterviewFeedbackRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.InterviewRequestRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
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
 * PIPE-49: the hiring dashboard for one opening (a funnel of how far candidates got, and where each one is now and who
 * they're waiting on) and each candidate's journey (every step with dates, scores and verdicts).
 */
@Service
@RequiredArgsConstructor
public class OpeningDashboardService {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH);

    private final AccessPolicy accessPolicy;
    private final JobOpeningRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationEventRepository eventRepository;
    private final CandidateInsightRepository insightRepository;
    private final AssessmentInviteRepository inviteRepository;
    private final AiInterviewVerdictRepository verdictRepository;
    private final TakeHomeRepository takeHomeRepository;
    private final com.codewalnut.ats.repository.CodeReviewRepository codeReviews;
    private final InterviewRequestRepository requestRepository;
    private final InterviewRepository interviewRepository;
    private final StepNotes stepNotes;
    private final InterviewFeedbackRepository feedbackRepository;
    private final AutopilotActionRepository actionRepository;
    private final AutopilotSettingRepository settingRepository;
    private final OfferService offers;
    private final StepMarks stepMarks;
    private final com.codewalnut.ats.config.OnboardingApp onboardingApp;
    private final com.codewalnut.ats.repository.MessageRepository messages;

    /** Everything about the candidates in one opening, loaded once. */
    record Data(Map<UUID, Integer> fit, Map<UUID, List<AssessmentInvite>> invites, Map<UUID, List<AiInterviewVerdict>> verdicts,
            Map<UUID, List<TakeHome>> coding, Map<UUID, List<InterviewRequest>> requests, Map<UUID, Interview> interviews,
            Map<UUID, List<InterviewFeedback>> feedback, Map<UUID, com.codewalnut.ats.domain.Offer> offers,
            Map<UUID, Map<HiringStep, StepMark>> marks, Map<UUID, Integer> codeScores) {}

    Data load(Set<UUID> ids) {
        Map<UUID, Integer> fit = insightRepository.fits(ids).stream()
                .collect(Collectors.toMap(f -> (UUID) f[0], f -> (Integer) f[1], (a, b) -> a));
        Map<UUID, List<AssessmentInvite>> invites = inviteRepository.findByApplicationIdInOrderBySentAtDesc(ids).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW && i.getStatus() != AssessmentInvite.Status.CANCELLED)
                .collect(Collectors.groupingBy(i -> i.getApplication().getId()));
        List<UUID> inviteIds = invites.values().stream().flatMap(List::stream).map(AssessmentInvite::getId).toList();
        Map<UUID, List<AiInterviewVerdict>> verdicts = inviteIds.isEmpty() ? Map.of()
                : verdictRepository.findByInviteIdInOrderByCreatedAtAsc(inviteIds).stream().collect(Collectors.groupingBy(AiInterviewVerdict::getInviteId));
        Map<UUID, List<TakeHome>> coding = takeHomeRepository.findByApplicationIdIn(ids).stream()
                .filter(h -> !TakeHome.CANCELLED.equals(h.getStatus())).collect(Collectors.groupingBy(TakeHome::getApplicationId));
        Map<UUID, List<InterviewRequest>> requests = requestRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(r -> ids.contains(r.getApplicationId()) && !InterviewRequest.CANCELLED.equals(r.getStatus()))
                .collect(Collectors.groupingBy(InterviewRequest::getApplicationId));
        Map<UUID, Interview> interviews = interviewRepository.findByApplicationIdIn(ids).stream()
                .collect(Collectors.toMap(Interview::getId, i -> i));
        Map<UUID, List<InterviewFeedback>> feedback = interviews.isEmpty() ? Map.of()
                : feedbackRepository.findByInterviewIdIn(interviews.keySet()).stream().filter(f -> !f.isDraft())
                        .collect(Collectors.groupingBy(InterviewFeedback::getInterviewId));
        List<UUID> handedIn = coding.values().stream().flatMap(List::stream).filter(h -> h.getSubmittedAt() != null).map(TakeHome::getId).toList();
        // The newest finished review counts.
        Map<UUID, Integer> codeScores = handedIn.isEmpty() ? Map.of() : codeReviews.scores(handedIn).stream()
                .collect(Collectors.toMap(s -> (UUID) s[0], s -> HiringProcess.percent((Integer) s[1], (Integer) s[2]), (newest, older) -> newest));
        return new Data(fit, invites, verdicts, coding, requests, interviews, feedback, offers.current(ids), stepMarks.of(ids), codeScores);
    }

    // ---- PIPE-58: what the hiring team said about a step ----

    private static final String FEEDBACK_DUE = "Done · feedback due";

    static StepStatus marked(Data d, Application a, HiringStep step) {
        StepMark m = d.marks().getOrDefault(a.getId(), Map.of()).get(step);
        return m == null ? null : m.getStatus();
    }

    static boolean recorded(Data d, Application a, HiringStep step) {
        return switch (step) {
            case CALL -> chat(d, a) != null || started(d, a, InterviewRound.SCREENING);
            case AI_INTERVIEW -> ai(d, a) != null;
            case CODING -> coding(d, a) != null;
            case IN_PERSON -> started(d, a, InterviewRound.IN_PERSON);
            case HR -> started(d, a, InterviewRound.HR);
        };
    }

    /** Null for a step skipped before it began: the candidate is still at the one before it. */
    static StepStatus decided(Data d, Application a, HiringStep step) {
        StepStatus s = marked(d, a, step);
        return s == StepStatus.SKIPPED && !recorded(d, a, step) ? null : s;
    }

    /** It took place, in the app or outside it. */
    private static boolean held(Data d, Application a, HiringStep step) {
        StepStatus s = marked(d, a, step);
        return s == StepStatus.PASSED || s == StepStatus.NOT_PASSED;
    }

    private static boolean passed(Data d, Application a, HiringStep step, boolean asRecorded) {
        return held(d, a, step) ? marked(d, a, step) == StepStatus.PASSED : asRecorded;
    }

    /** For the progress table: what happened, then what the hiring team said. */
    private static String withMark(String recorded, StepStatus mark) {
        return mark == null ? recorded : answered(recorded) == null ? mark.getLabel() : recorded + " · " + mark.getLabel();
    }

    /** PIPE-58: what a step says besides the hiring team's own answer: no feedback is due once they said how it went. */
    private static String answered(String recorded) {
        return FEEDBACK_DUE.equals(recorded) ? null : recorded;
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        JobOpening job = jobRepository.findById(jobId).orElseThrow(() -> new NotFoundException("Opening not found"));
        List<Application> apps = applicationRepository.findByJobIdOrderByCandidateNameAsc(jobId);
        Data d = load(apps.stream().map(Application::getId).collect(Collectors.toSet()));
        List<Row> rows = apps.stream().map(a -> row(a, d)).sorted(Comparator.comparing(Row::lastActivity, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        int n = apps.size();
        java.util.function.ToIntFunction<java.util.function.Predicate<Application>> count = p -> (int) apps.stream().filter(p).count();
        List<FunnelStep> funnel = List.of(
                new FunnelStep("in", "In the opening", n),
                new FunnelStep("ai", "AI interview sent", count.applyAsInt(a -> held(d, a, HiringStep.AI_INTERVIEW) || ai(d, a) != null)),
                new FunnelStep("aiDone", "AI interview taken", count.applyAsInt(a -> held(d, a, HiringStep.AI_INTERVIEW) || everTaken(d, a, false))),
                new FunnelStep("select", "AI interview passed", count.applyAsInt(a -> passed(d, a, HiringStep.AI_INTERVIEW, HiringProcess.interviewPassed(a, d)))),
                new FunnelStep("coding", "Coding assignment sent", count.applyAsInt(a -> held(d, a, HiringStep.CODING) || d.coding().containsKey(a.getId()))),
                new FunnelStep("codingHire", "Coding assignment passed", count.applyAsInt(a -> passed(d, a, HiringStep.CODING, HiringProcess.codePassed(a, d)))),
                new FunnelStep("chat", "15 min call arranged", count.applyAsInt(a -> held(d, a, HiringStep.CALL)
                        || recorded(d, a, HiringStep.CALL))),
                new FunnelStep("chatDone", "15 min call done", count.applyAsInt(a -> held(d, a, HiringStep.CALL) || taken(chat(d, a))
                        || !feedback(d, a, InterviewRound.SCREENING).isEmpty())),
                new FunnelStep("interview", "In person interview booked", count.applyAsInt(a -> held(d, a, HiringStep.IN_PERSON)
                        || interview(d, a, InterviewRound.IN_PERSON) != null)),
                new FunnelStep("recommend", "Recommended to hire", count.applyAsInt(a -> passed(d, a, HiringStep.IN_PERSON,
                        AutopilotService.hire(feedback(d, a, InterviewRound.IN_PERSON))))),
                new FunnelStep("hr", "HR round booked", count.applyAsInt(a -> held(d, a, HiringStep.HR) || interview(d, a, InterviewRound.HR) != null)),
                new FunnelStep("offer", "Offer sent / joined", count.applyAsInt(a -> EnumSetHolder.OFFER.contains(a.getStage().current()))));
        int rejected = count.applyAsInt(a -> a.getStage().isExit());
        int hired = count.applyAsInt(a -> a.getStage().current() == Stage.JOINED);
        long onCandidate = rows.stream().filter(r -> "Candidate".equals(r.waitingOn())).count();
        long onTeam = rows.stream().filter(r -> r.waitingOn() != null && !"Candidate".equals(r.waitingOn()) && !"—".equals(r.waitingOn())).count();
        boolean auto = settingRepository.findById(jobId).map(s -> s.isEnabled()).orElse(false);
        return new Dashboard(jobId, job.getTitle(), job.getOpenings(), n, n - rejected - hired, rejected, hired, funnel, rows, (int) onCandidate,
                (int) onTeam, auto);
    }

    private static final class EnumSetHolder {
        static final Set<Stage> OFFER = java.util.EnumSet.of(Stage.OFFER_SENT, Stage.JOINED);
    }

    static AssessmentInvite chat(Data d, Application a) {
        return d.invites().getOrDefault(a.getId(), List.of()).stream().filter(i -> i.getAssessment().getFormat() == Assessment.Format.CALL)
                .findFirst().orElse(null);
    }

    static AssessmentInvite ai(Data d, Application a) {
        return d.invites().getOrDefault(a.getId(), List.of()).stream().filter(i -> i.getAssessment().getFormat() != Assessment.Format.CALL)
                .findFirst().orElse(null);
    }

    static boolean taken(AssessmentInvite i) {
        return i != null && i.getStatus() == AssessmentInvite.Status.SUBMITTED;
    }

    /** Taken at least once (the Coffee Chat, or the AI interview), even when it was sent again since. */
    private static boolean everTaken(Data d, Application a, boolean coffeeChat) {
        return d.invites().getOrDefault(a.getId(), List.of()).stream()
                .anyMatch(i -> (i.getAssessment().getFormat() == Assessment.Format.CALL) == coffeeChat && taken(i));
    }

    static boolean selected(Data d, Application a) {
        AssessmentInvite i = ai(d, a);
        return i != null && d.verdicts().getOrDefault(i.getId(), List.of()).stream().anyMatch(v -> v.getDecision() == AiInterviewVerdict.Decision.SELECT);
    }

    static TakeHome coding(Data d, Application a) {
        return TakeHome.current(d.coding().getOrDefault(a.getId(), List.of()));
    }

    /** IN_PERSON also covers an unnamed personal interview. */
    static InterviewRequest request(Data d, Application a, InterviewRound round) {
        return d.requests().getOrDefault(a.getId(), List.of()).stream()
                .filter(r -> (r.getRound() == null ? InterviewRound.IN_PERSON : r.getRound()) == round)
                .max(Comparator.comparing(InterviewRequest::getCreatedAt)).orElse(null);
    }

    /** Booked from a request, or (INT-40) scheduled straight from the candidate's panel as that round. */
    static Interview interview(Data d, Application a, InterviewRound round) {
        InterviewRequest r = request(d, a, round);
        if (r != null) {
            return r.getInterviewId() == null ? null : d.interviews().get(r.getInterviewId());
        }
        List<Interview> all = d.interviews().values().stream().filter(i -> i.getRound() == round && i.getApplication().getId().equals(a.getId())
                        && i.getStatus() != com.codewalnut.ats.domain.InterviewStatus.CANCELLED)
                .sorted(Comparator.comparing(Interview::getStartAt).reversed()).toList();
        Interview last = all.isEmpty() ? null : all.get(0);
        // A 15 min call that took place counts, also when nobody came to a later one.
        return round == InterviewRound.SCREENING && last != null && missed(d, last)
                ? all.stream().filter(i -> !missed(d, i)).findFirst().orElse(last) : last;
    }

    static List<InterviewFeedback> feedback(Data d, Application a, InterviewRound round) {
        Interview i = interview(d, a, round);
        return i == null ? List.of() : d.feedback().getOrDefault(i.getId(), List.of()).stream().filter(f -> f.getRecommendation() != null).toList();
    }

    /** They were booked and it didn't take place: the interviewer said so, or Google saw nobody in the call. */
    static boolean missed(Data d, Interview iv) {
        List<InterviewFeedback> said = d.feedback().getOrDefault(iv.getId(), List.of());
        return said.isEmpty() ? iv.nobodyJoined() && iv.getEndAt().isBefore(Instant.now())
                : said.stream().allMatch(f -> f.getAttendance() == InterviewFeedback.Attendance.CANDIDATE_NO_SHOW
                        || f.getAttendance() == InterviewFeedback.Attendance.INTERVIEWER_COULD_NOT_JOIN);
    }

    /**
     * INT-56: the in person interview didn't take place and the candidate has an assignment to hand in, so they are at the assignment.
     * Once it is in, or the team decided about either step, they are where they were: waiting for a new time.
     */
    static boolean backToCoding(Data d, Application a) {
        Interview iv = interview(d, a, InterviewRound.IN_PERSON);
        TakeHome h = coding(d, a);
        return iv != null && !iv.getStartAt().isAfter(Instant.now()) && missed(d, iv)
                && h != null && h.getSubmittedAt() == null && !TakeHome.REVIEWED.equals(h.getStatus())
                && decided(d, a, HiringStep.CODING) == null && decided(d, a, HiringStep.IN_PERSON) == null;
    }

    private static String inviteStatus(AssessmentInvite i, Instant now) {
        if (i == null) {
            return null;
        }
        return switch (i.getStatus()) {
            case SUBMITTED -> i.getEvaluation() == AssessmentInvite.Evaluation.DONE ? "Taken" : "Taken · being scored";
            case STARTED -> "Started";
            case EXPIRED -> "Missed";
            default -> i.getDueAt() != null && i.getDueAt().isBefore(now) ? "Missed" : "Sent";
        };
    }

    /** How a round stands, in a few words; null when it hasn't come up. */
    private static String roundText(Data d, InterviewRequest r, Interview iv, List<InterviewFeedback> fb, Instant now) {
        if (iv == null) {
            return r == null ? null : InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus()) ? "Times given" : "Asked for times";
        }
        return !fb.isEmpty() ? (AutopilotService.hire(fb) ? "Accepted" : "Not accepted")
                : iv.getStartAt() != null && iv.getStartAt().isAfter(now) ? "On " + WHEN.format(iv.getStartAt().atZone(INDIA))
                : missed(d, iv) ? (iv.nobodyJoined() ? "Nobody joined" : "Didn't take place") : FEEDBACK_DUE;
    }

    private static String roundWaitsOn(Data d, InterviewRequest r, Interview iv, List<InterviewFeedback> fb, Instant now, String afterYes) {
        if (iv == null) {
            return InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus()) ? "You (book it)" : "Candidate";
        }
        return !fb.isEmpty() ? (AutopilotService.hire(fb) ? afterYes : "You (decide)")
                : iv.getStartAt() != null && iv.getStartAt().isAfter(now) ? "Interview day"
                : missed(d, iv) ? "You (new time)" : "Interviewer";
    }

    /** Where the candidate is now and who has to act next. */
    Row row(Application a, Data d) {
        Instant now = Instant.now();
        AssessmentInvite chat = chat(d, a);
        AssessmentInvite ai = ai(d, a);
        List<AiInterviewVerdict> v = ai == null ? List.of() : d.verdicts().getOrDefault(ai.getId(), List.of());
        String verdict = v.isEmpty() ? null : v.stream().map(x -> (x.getReviewerName() == null ? x.getReviewerEmail() : x.getReviewerName().split(" ")[0])
                + ": " + x.getDecision().label().split(" ")[0]).collect(Collectors.joining(", "));
        TakeHome h = coding(d, a);
        String codingText = h == null ? null : codingText(h, now);
        InterviewRequest callRequest = request(d, a, InterviewRound.SCREENING);
        Interview call = interview(d, a, InterviewRound.SCREENING);
        List<InterviewFeedback> callFeedback = feedback(d, a, InterviewRound.SCREENING);
        // A call with a person counts before the AI Coffee Chat, as on the candidate's own page.
        boolean person = started(d, a, InterviewRound.SCREENING);
        String callText = person || chat == null ? roundText(d, callRequest, call, callFeedback, now) : inviteStatus(chat, now);
        InterviewRequest r = request(d, a, InterviewRound.IN_PERSON);
        Interview iv = interview(d, a, InterviewRound.IN_PERSON);
        List<InterviewFeedback> fb = feedback(d, a, InterviewRound.IN_PERSON);
        String interviewText = roundText(d, r, iv, fb, now);
        InterviewRequest hrRequest = request(d, a, InterviewRound.HR);
        Interview hr = interview(d, a, InterviewRound.HR);
        List<InterviewFeedback> hrFeedback = feedback(d, a, InterviewRound.HR);
        String hrText = roundText(d, hrRequest, hr, hrFeedback, now);
        String step;
        String waiting;
        Stage stage = a.getStage().current();
        boolean inPerson = interviewText != null && (r != null ? r.getRound() : iv.getRound()) == InterviewRound.IN_PERSON;
        // Someone shortlisted before the rounds are over still shows the round they are in.
        StepStatus inPersonMark = decided(d, a, HiringStep.IN_PERSON);
        StepStatus hrMark = decided(d, a, HiringStep.HR);
        boolean inRounds = a.getStage() == Stage.SHORTLISTED && (inPerson || hrText != null || inPersonMark != null || hrMark != null);
        com.codewalnut.ats.domain.Offer offer = d.offers().get(a.getId());
        if (a.getStage().isExit()) {
            step = "Not progressing";
            waiting = "—";
        } else if (offer != null && stage != Stage.JOINED) {
            step = "Offer · " + offer.getStatus().getLabel();
            waiting = switch (offer.getStatus()) {
                case ACCEPTED -> "You (onboarding)";
                case DECLINED -> "You (decide)";
                default -> OfferService.waitingOn(offer.getStatus());
            };
        } else if (stage == Stage.OFFER_SENT || stage == Stage.JOINED || (stage == Stage.SHORTLISTED && !inRounds)) {
            step = a.getStage().getLabel();
            waiting = stage == Stage.JOINED ? "—" : "You";
        } else if (hrMark != null) {
            step = "HR round · " + hrMark.getLabel();
            waiting = afterMark(hrMark, "You (make the offer)");
        } else if (hrText != null) {
            step = "HR round · " + hrText;
            waiting = roundWaitsOn(d, hrRequest, hr, hrFeedback, now, "You (make the offer)");
        } else if (inPersonMark != null) {
            step = "In person interview · " + inPersonMark.getLabel();
            waiting = afterMark(inPersonMark, "You (book the HR round)");
        } else if (interviewText != null && !backToCoding(d, a)) {
            step = (inPerson ? "In person interview · " : "Personal interview · ") + interviewText;
            waiting = roundWaitsOn(d, r, iv, fb, now, inPerson ? "You (book the HR round)" : "You (decide)");
        } else {
            HiringStep shown = shown(a, d);
            if (shown == null) {
                step = d.fit().containsKey(a.getId()) ? "Résumé scored" : "New";
                waiting = "You";
            } else if (marked(d, a, shown) != null) {
                StepStatus mark = marked(d, a, shown);
                step = shown.getLabel() + " · " + mark.getLabel() + (shown != HiringStep.AI_INTERVIEW || ai == null || ai.getAiScore() == null ? "" : " (" + ai.getAiScore() + ")");
                waiting = afterMark(mark, stage == Stage.SELECTED_FOR_INTERVIEW ? "You (book it)" : "You");
            } else if (shown == HiringStep.CALL) {
                step = person || chat == null ? "15 min call · " + callText
                        : "Coffee Chat · " + inviteStatus(chat, now) + (chat.getAiScore() == null ? "" : " (" + chat.getAiScore() + ")");
                waiting = person || chat == null ? roundWaitsOn(d, callRequest, call, callFeedback, now, "You")
                        : !taken(chat) ? "Candidate" : chat.getEvaluation() != AssessmentInvite.Evaluation.DONE ? "AI" : "You";
            } else if (shown == HiringStep.CODING) {
                step = "Coding assignment · " + codingText;
                waiting = TakeHome.REVIEWED.equals(h.getStatus()) || d.codeScores().containsKey(h.getId()) ? "You" : TakeHome.SUBMITTED.equals(h.getStatus())
                        ? (h.getReviewerEmail() == null ? "Reviewer" : h.getReviewerEmail().split("@")[0]) : "Candidate";
            } else {
                step = "AI interview · " + inviteStatus(ai, now) + (ai.getAiScore() == null ? "" : " (" + ai.getAiScore() + ")");
                // Picked for the in person interview by hand: booking it doesn't wait for a link nobody used.
                waiting = !taken(ai) ? (stage == Stage.SELECTED_FOR_INTERVIEW ? "You (book it)" : "Candidate") : ai.getEvaluation() != AssessmentInvite.Evaluation.DONE ? "AI"
                        : v.isEmpty() && HiringProcess.stands(a, d, HiringStep.AI_INTERVIEW) == HiringProcess.Stands.TO_DECIDE && ai.getAssignedReviewerEmail() != null
                        ? ai.getAssignedReviewerEmail().split("@")[0] : "You";
            }
        }
        Instant last = Stream.of(a.getUpdatedAt(), chat == null ? null : latest(chat), ai == null ? null : latest(ai),
                        h == null ? null : (h.getSubmittedAt() != null ? h.getSubmittedAt() : h.getSentAt()),
                        r == null ? null : (r.getWindowsAt() != null ? r.getWindowsAt() : r.getCreatedAt()),
                        hrRequest == null ? null : (hrRequest.getWindowsAt() != null ? hrRequest.getWindowsAt() : hrRequest.getCreatedAt()),
                        offer == null ? null : offer.getUpdatedAt())
                .filter(Objects::nonNull).max(Instant::compareTo).orElse(a.getCreatedAt());
        return new Row(a.getId(), a.getCandidate().getName(), a.getStage().current().getLabel(), d.fit().get(a.getId()),
                chat == null ? null : chat.getAiScore(), withMark(callText, marked(d, a, HiringStep.CALL)), ai == null ? null : ai.getAiScore(),
                withMark(inviteStatus(ai, now), marked(d, a, HiringStep.AI_INTERVIEW)), verdict, withMark(codingText, marked(d, a, HiringStep.CODING)),
                withMark(interviewText, marked(d, a, HiringStep.IN_PERSON)), withMark(hrText, marked(d, a, HiringStep.HR)), step, waiting, last);
    }

    /** What a row says about somebody before the in person interview: the step they are at, or while it can start the last one they did. */
    private static HiringStep shown(Application a, Data d) {
        String at = place(a, d);
        List<HiringStep> before = List.of(HiringStep.CALL, HiringStep.CODING, HiringStep.AI_INTERVIEW);
        if (at != null && !HiringProcess.RESUME.equals(at) && !at.equals(nextStep(a, d)) && before.contains(HiringStep.valueOf(at)) && known(a, d, HiringStep.valueOf(at))) {
            return HiringStep.valueOf(at);
        }
        return before.stream().filter(s -> known(a, d, s)).findFirst().orElse(null);
    }

    private static boolean known(Application a, Data d, HiringStep step) {
        return marked(d, a, step) != null || recorded(d, a, step);
    }

    private static String afterMark(StepStatus mark, String next) {
        return mark.opensNext() ? next : "You (decide)";
    }

    private static Instant latest(AssessmentInvite i) {
        return Stream.of(i.getSubmittedAt(), i.getStartedAt(), i.getLastRemindedAt(), i.getSentAt()).filter(Objects::nonNull)
                .max(Instant::compareTo).orElse(null);
    }

    static String roundName(InterviewRound round) {
        return round == null ? "personal interview" : switch (round) {
            case SCREENING -> "15 min call";
            case IN_PERSON -> "in person interview";
            case HR -> "HR round";
        };
    }

    /** The booking and what each interviewer recommended. */
    private static void interviewEvents(List<Event> ev, Data d, Interview iv) {
        String name = roundName(iv.getRound());
        ev.add(new Event(iv.getCreatedAt(), "📅", Character.toUpperCase(name.charAt(0)) + name.substring(1) + " booked",
                iv.getStartAt() == null ? null : "for " + WHEN.format(iv.getStartAt().atZone(INDIA)) + " (India time)"));
        for (InterviewFeedback f : d.feedback().getOrDefault(iv.getId(), List.of())) {
            if (f.getRecommendation() != null) {
                ev.add(new Event(f.getSubmittedAt() == null ? f.getUpdatedAt() : f.getSubmittedAt(), "📝",
                        (f.getAuthorName() == null ? f.getAuthorEmail() : f.getAuthorName()) + ": " + f.getRecommendation().label(), f.getStrengths()));
            }
        }
    }

    // ---- INT-54: the Hiring steps page: who is at each step, and starting the next one ----

    /** The steps the hiring team starts, in order. */
    private static final List<String> STARTED_HERE = Stream.of(HiringStep.values()).map(Enum::name).toList();
    /** After the HR round: HR makes the offer. */
    static final String OFFER = "OFFER";
    /** Every step someone can be at, in order (INT-56, INT-60): the résumé check, the steps the team starts, the offer. */
    static final List<String> PLACES = Stream.of(Stream.of(HiringProcess.RESUME), STARTED_HERE.stream(), Stream.of(OFFER)).flatMap(x -> x).toList();
    static final int FLOW_PAGE = 20;

    /**
     * The step the hiring team can start for this candidate now. Null while someone else has to act (the candidate, a reviewer, an
     * interviewer), after a result that needs a decision first, and once there is an offer. A step the hiring team skipped is passed over.
     */
    static String nextStep(Application a, Data d) {
        String next = readyFor(a, d);
        int at = next == null ? STARTED_HERE.size() : STARTED_HERE.indexOf(next);
        while (at < STARTED_HERE.size() && marked(d, a, HiringStep.values()[at]) == StepStatus.SKIPPED) {
            at++;
        }
        return at < STARTED_HERE.size() ? STARTED_HERE.get(at) : null;
    }

    private static String readyFor(Application a, Data d) {
        Stage stage = a.getStage().current();
        if (a.getStage().isExit() || stage == Stage.OFFER_SENT || stage == Stage.JOINED || d.offers().containsKey(a.getId())
                || decided(d, a, HiringStep.HR) != null || started(d, a, InterviewRound.HR)) {
            return null;
        }
        StepStatus inPerson = decided(d, a, HiringStep.IN_PERSON);
        if (inPerson != null) {
            return inPerson.opensNext() ? "HR" : null;
        }
        if (started(d, a, InterviewRound.IN_PERSON)) {
            return AutopilotService.hire(feedback(d, a, InterviewRound.IN_PERSON)) ? "HR" : null;
        }
        if (stage != Stage.SOURCED) {
            // Picked for it by hand, whatever the steps before it say, unless they are in the middle of the assignment. Interviewed or
            // shortlisted outside these rounds: a person decides what is next.
            HiringProcess.Stands work = HiringProcess.stands(a, d, HiringStep.CODING);
            return work == HiringProcess.Stands.PASSED || work == HiringProcess.Stands.NOT_STARTED && stage == Stage.SELECTED_FOR_INTERVIEW ? "IN_PERSON" : null;
        }
        HiringStep at = HiringProcess.at(a, d);
        return at == null ? "IN_PERSON" : HiringProcess.stands(a, d, at) == HiringProcess.Stands.NOT_STARTED ? at.name() : null;
    }

    static boolean started(Data d, Application a, InterviewRound round) {
        return request(d, a, round) != null || interview(d, a, round) != null;
    }

    /**
     * INT-56: the one step a candidate is at: the one the team can start for them now, else the one they are in the middle of. Null
     * once they are out or have joined.
     */
    static String place(Application a, Data d) {
        Stage stage = a.getStage().current();
        if (a.getStage().isExit() || stage == Stage.JOINED) {
            return null;
        }
        String ready = nextStep(a, d);
        if (ready != null) {
            return stage == Stage.SOURCED && HiringProcess.untouched(a, d) ? HiringProcess.RESUME : ready;
        }
        StepStatus hr = decided(d, a, HiringStep.HR);
        if (stage == Stage.OFFER_SENT || d.offers().containsKey(a.getId())
                || (hr != null ? hr.opensNext() : AutopilotService.hire(feedback(d, a, InterviewRound.HR)))) {
            return OFFER;
        }
        if (hr != null || started(d, a, InterviewRound.HR)) {
            return "HR";
        }
        if (decided(d, a, HiringStep.IN_PERSON) != null || started(d, a, InterviewRound.IN_PERSON) && !backToCoding(d, a)) {
            return "IN_PERSON";
        }
        if (backToCoding(d, a)) {
            return "CODING";
        }
        if (stage != Stage.SOURCED) {
            HiringProcess.Stands work = HiringProcess.stands(a, d, HiringStep.CODING);
            // Interviewed or shortlisted outside these rounds: a person decides what is next.
            return work == HiringProcess.Stands.UNDER_WAY || work == HiringProcess.Stands.TO_DECIDE ? "CODING" : "IN_PERSON";
        }
        HiringStep before = HiringProcess.at(a, d);
        return before == null ? "IN_PERSON" : before.name();
    }

    /** INT-56: how many are at each step of every open opening. */
    @Transactional(readOnly = true)
    public Map<UUID, Map<String, Integer>> openingSteps(AppUser actor) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        List<Application> all = applicationRepository.inOpenings(com.codewalnut.ats.domain.JobStatus.OPEN, null, null);
        Data d = load(all.stream().map(Application::getId).collect(Collectors.toSet()));
        Map<UUID, Map<String, Integer>> counts = new java.util.HashMap<>();
        for (Application a : all) {
            String at = place(a, d);
            if (at != null) {
                counts.computeIfAbsent(a.getJob().getId(), k -> new java.util.HashMap<>()).merge(at, 1, Integer::sum);
            }
        }
        return counts;
    }

    /** INT-56: the step of everyone in one opening who is still in the process. */
    @Transactional(readOnly = true)
    public Map<UUID, String> candidateSteps(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        if (!jobRepository.existsById(jobId)) {
            throw new NotFoundException("Opening not found");
        }
        List<Application> all = applicationRepository.findByJobIdOrderByCandidateNameAsc(jobId);
        Data d = load(all.stream().map(Application::getId).collect(Collectors.toSet()));
        Map<UUID, String> steps = new java.util.HashMap<>();
        all.forEach(a -> {
            String at = place(a, d);
            if (at != null) {
                steps.put(a.getId(), at);
            }
        });
        return steps;
    }

    /** Who needs the hiring team first: those whose step can start now, then whoever waits on someone here, then on the candidate. */
    private static int turn(Row r, String ready) {
        return ready != null ? 0 : "Candidate".equals(r.waitingOn()) ? 2 : 1;
    }

    /** INT-66: who left the ladder without being rejected: too low a score, or no answer. They can come back. */
    static final String POOL = "POOL";
    private static final String POOL_RULE = "Who didn't make the cut at a step, or didn't answer, with the reason. Nobody here is rejected: "
            + "put them back on the ladder when they reply or fit another opening.";

    /** Who is at each step, across the open openings or in one; with q, anyone in them. need can be the talent pool too. */
    @Transactional(readOnly = true)
    public Flow flow(AppUser actor, String need, UUID jobId, String q, int page) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        boolean pool = POOL.equals(need);
        if (need != null && !pool && !PLACES.contains(need)) {
            throw new IllegalArgumentException("Unknown step");
        }
        List<Application> all = applicationRepository.inOpenings(com.codewalnut.ats.domain.JobStatus.OPEN, jobId, q == null || q.isBlank() ? null : q.strip());
        Data d = load(all.stream().map(Application::getId).collect(Collectors.toSet()));
        Map<UUID, String> next = new java.util.HashMap<>();
        Map<UUID, String> places = new java.util.HashMap<>();
        Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        PLACES.forEach(s -> counts.put(s, 0));
        for (Application a : all) {
            String at = place(a, d);
            if (at != null) {
                places.put(a.getId(), at);
                next.put(a.getId(), nextStep(a, d));
                counts.merge(at, 1, Integer::sum);
            }
        }
        boolean searching = q != null && !q.isBlank();
        // The furthest step someone is ready for comes first: they are closest to an offer.
        String chosen = searching ? null : need != null ? need : PLACES.reversed().stream()
                .filter(s -> places.entrySet().stream().anyMatch(e -> s.equals(e.getValue()) && next.get(e.getKey()) != null)).findFirst().orElse(HiringProcess.RESUME);
        List<Application> there = all.stream().filter(a -> searching || (pool ? a.getStage() == Stage.ON_HOLD : chosen.equals(places.get(a.getId())))).toList();
        Map<UUID, Instant> left = new java.util.HashMap<>();
        if (pool && !searching && !there.isEmpty()) {
            eventRepository.lastMoved(there.stream().map(Application::getId).toList()).forEach(r -> left.put((UUID) r[0], (Instant) r[1]));
        }
        Map<UUID, Integer> turns = searching ? Map.of()
                : there.stream().collect(Collectors.toMap(Application::getId, a -> turn(row(a, d), next.get(a.getId()))));
        Comparator<Application> first = Comparator.comparing((Application a) -> turns.get(a.getId()));
        Comparator<Application> order = searching ? Comparator.comparing(Application::getUpdatedAt).reversed()
                : pool ? Comparator.comparing((Application a) -> left.getOrDefault(a.getId(), a.getCreatedAt())).reversed()
                : HiringProcess.RESUME.equals(chosen)
                        ? first.thenComparing((Application a) -> d.fit().get(a.getId()), Comparator.nullsLast(Comparator.reverseOrder()))
                                .thenComparing(Application::getCreatedAt)
                        : first.thenComparing(Application::getUpdatedAt);
        List<Application> found = there.stream().sorted(order).toList();
        Map<UUID, HiringProcess.Clock> clocks = pool ? Map.of() : clocks(there, places, d);
        int pages = Math.max(1, (found.size() + FLOW_PAGE - 1) / FLOW_PAGE);
        int at = Math.clamp(page, 0, pages - 1);
        List<Application> shown = found.subList(at * FLOW_PAGE, Math.min(found.size(), (at + 1) * FLOW_PAGE));
        Map<UUID, String> reasons = pool && !searching ? poolReasons(shown) : Map.of();
        return new Flow(counts, chosen, shown.stream().map(a -> {
            Row r = row(a, d);
            return new FlowRow(a.getId(), r.name(), a.getJob().getId(), a.getJob().getTitle(), r.fit(), reasons.getOrDefault(a.getId(), r.step()), r.waitingOn(), next.get(a.getId()),
                    r.lastActivity(), clocks.containsKey(a.getId()) ? clocks.get(a.getId()).since() : left.get(a.getId()),
                    clocks.containsKey(a.getId()) && clocks.get(a.getId()).late());
        }).toList(), found.size(), at, pages, codingSoFar(all, d), ladder(all, d),
                searching ? 0 : (int) clocks.values().stream().filter(HiringProcess.Clock::late).count(), searching ? null : pool ? POOL_RULE : HiringProcess.rule(chosen),
                (int) all.stream().filter(a -> a.getStage() == Stage.ON_HOLD).count());
    }

    /** INT-66: what was written when they left the ladder. */
    private Map<UUID, String> poolReasons(List<Application> shown) {
        Map<UUID, String> reasons = new java.util.HashMap<>();
        eventRepository.findByApplicationIdIn(shown.stream().map(Application::getId).toList()).stream()
                .filter(e -> e.getType() == ApplicationEventType.STAGE_CHANGED && e.getToStage() == Stage.ON_HOLD)
                .sorted(Comparator.comparing(ApplicationEvent::getCreatedAt))
                .forEach(e -> reasons.put(e.getApplication().getId(),
                        e.getNote() == null || e.getNote().isBlank() ? "No reason written" : e.getNote().strip().replaceFirst("^Scout: ", "")));
        return reasons;
    }

    /** INT-60: how long each of them has been where they are. When we last wrote only counts while their résumé is missing. */
    private Map<UUID, HiringProcess.Clock> clocks(List<Application> there, Map<UUID, String> places, Data d) {
        Instant now = Instant.now();
        List<UUID> waiting = there.stream().map(Application::getId).filter(id -> HiringProcess.RESUME.equals(places.get(id))).toList();
        Map<UUID, Instant> emailed = new java.util.HashMap<>();
        if (!waiting.isEmpty()) {
            Stream.of(messages.lastEmailed(waiting), takeHomeRepository.lastEmailed(waiting), eventRepository.lastEmailed(waiting)).flatMap(List::stream)
                    .forEach(r -> emailed.merge((UUID) r[0], (Instant) r[1], (x, y) -> x.isAfter(y) ? x : y));
        }
        Map<UUID, HiringProcess.Clock> clocks = new java.util.HashMap<>();
        there.forEach(a -> {
            HiringProcess.Clock c = HiringProcess.clock(a, d, emailed.get(a.getId()), now);
            if (c != null) {
                clocks.put(a.getId(), c);
            }
        });
        return clocks;
    }

    /** INT-59: how far everyone in these openings got, whether or not they are still in the process. */
    private static FlowLadder ladder(List<Application> all, Data d) {
        Instant now = Instant.now();
        Map<String, Integer> finished = new java.util.LinkedHashMap<>();
        PLACES.forEach(step -> finished.put(step, (int) all.stream().filter(a -> finished(d, a, step, now)).count()));
        List<Integer> seats = all.stream().map(Application::getJob).collect(Collectors.toMap(JobOpening::getId, j -> j, (x, y) -> x)).values().stream()
                .map(JobOpening::getOpenings).toList();
        return new FlowLadder(finished, (int) all.stream().filter(a -> a.getStage().current() == Stage.JOINED).count(),
                seats.isEmpty() || seats.contains(null) ? null : seats.stream().mapToInt(Integer::intValue).sum());
    }

    private static boolean finished(Data d, Application a, String step, Instant now) {
        if (OFFER.equals(step)) {
            return EnumSetHolder.OFFER.contains(a.getStage().current());
        }
        if (HiringProcess.RESUME.equals(step)) {
            return d.fit().containsKey(a.getId()) || !HiringProcess.untouched(a, d);
        }
        HiringStep s = HiringStep.valueOf(step);
        return held(d, a, s) || switch (s) {
            case CALL -> everTaken(d, a, true) || tookPlace(d, a, InterviewRound.SCREENING, now);
            case AI_INTERVIEW -> everTaken(d, a, false);
            case CODING -> d.coding().getOrDefault(a.getId(), List.of()).stream().anyMatch(h -> h.getSubmittedAt() != null);
            case IN_PERSON -> tookPlace(d, a, InterviewRound.IN_PERSON, now);
            case HR -> tookPlace(d, a, InterviewRound.HR, now);
        };
    }

    private static boolean tookPlace(Data d, Application a, InterviewRound round, Instant now) {
        Interview i = interview(d, a, round);
        return i != null && !missed(d, i) && (i.getEndAt().isBefore(now) || !feedback(d, a, round).isEmpty());
    }

    /** How the coding assignments stand: to review leaves out people who are out or further on already. */
    private static FlowCoding codingSoFar(List<Application> all, Data d) {
        List<Application> sent = all.stream().filter(a -> d.coding().containsKey(a.getId())).toList();
        return new FlowCoding(sent.size(),
                (int) sent.stream().filter(a -> d.coding().get(a.getId()).stream().anyMatch(h -> h.getSubmittedAt() != null)).count(),
                (int) sent.stream().filter(a -> !a.getStage().isExit() && coding(d, a) != null && TakeHome.SUBMITTED.equals(coding(d, a).getStatus())
                        && Stream.of(HiringStep.CODING, HiringStep.IN_PERSON, HiringStep.HR).allMatch(s -> decided(d, a, s) == null)
                        && !started(d, a, InterviewRound.IN_PERSON) && !started(d, a, InterviewRound.HR) && !d.offers().containsKey(a.getId())).count());
    }

    // ---- PIPE-54: the candidate's steps ----

    private static String names(List<InterviewFeedback> given) {
        return given.isEmpty() ? null : given.stream().map(f -> f.getAuthorName() == null ? f.getAuthorEmail() : f.getAuthorName())
                .distinct().collect(Collectors.joining(", "));
    }

    /** A round a person runs: the 15 min call, the in person interview or the HR round. Null: it hasn't come up. */
    private static Step round(Data d, Application a, InterviewRound round, String key, Instant now) {
        InterviewRequest r = request(d, a, round);
        Interview iv = interview(d, a, round);
        List<InterviewFeedback> given = feedback(d, a, round);
        String text = roundText(d, r, iv, given, now);
        if (text == null) {
            return null;
        }
        List<StepLink> links = new ArrayList<>();
        if (iv != null) {
            links.add(new StepLink(given.isEmpty() ? "Open the interview" : "Read the feedback", "/interviews/" + iv.getId() + "/feedback", false));
            if (iv.getRecordingUrl() != null) {
                links.add(new StepLink("Recording", iv.getRecordingUrl(), true));
            }
        }
        String who = given.isEmpty() && iv != null ? String.join(", ", iv.interviewers()) : names(given);
        Instant at = iv != null ? iv.getStartAt() : r.getCreatedAt();
        return new Step(key, round.getLabel(), given.isEmpty() ? "NOW" : "DONE", text, who, at, links);
    }

    private static Step aiStep(String key, String label, AssessmentInvite i, List<AiInterviewVerdict> verdicts, Instant now) {
        boolean scored = taken(i) && i.getEvaluation() == AssessmentInvite.Evaluation.DONE;
        String result = inviteStatus(i, now) + (i.getAiScore() == null ? "" : ", AI score " + i.getAiScore())
                + verdicts.stream().map(v -> ", " + v.getDecision().label()).distinct().collect(Collectors.joining());
        String who = verdicts.isEmpty() ? i.getAssignedReviewerEmail() : verdicts.stream()
                .map(v -> v.getReviewerName() == null ? v.getReviewerEmail() : v.getReviewerName()).distinct().collect(Collectors.joining(", "));
        // The Coffee Chat needs no reviewer; the AI interview is done once someone reviewed it.
        boolean done = scored && (i.getAssessment().getFormat() == Assessment.Format.CALL || !verdicts.isEmpty());
        return new Step(key, label, done ? "DONE" : "NOW", result, who, latest(i),
                taken(i) ? List.of(new StepLink("See the answers", "/ai-reviews/" + i.getId(), false)) : List.of());
    }

    /** The agreed hiring flow, in order; what a later step made unnecessary counts as skipped. */
    private List<Step> steps(AppUser actor, Application a, Data d) {
        Instant now = Instant.now();
        AssessmentInvite chat = chat(d, a);
        AssessmentInvite ai = ai(d, a);
        TakeHome h = coding(d, a);
        List<Step> steps = new ArrayList<>();
        steps.add(ai == null ? next("AI_INTERVIEW", "AI interview")
                : aiStep("AI_INTERVIEW", "AI interview", ai, d.verdicts().getOrDefault(ai.getId(), List.of()), now));
        if (h == null) {
            // ASMT-56: sent from someone's mailbox and never answered: said here, but it holds nobody up.
            steps.add(d.coding().getOrDefault(a.getId(), List.of()).stream().max(Comparator.comparing(TakeHome::getSentAt))
                    .map(b -> new Step("CODING", "Coding assignment", "NEXT", "Sent by email, nothing handed in yet", null, b.getSentAt(), List.of()))
                    .orElseGet(() -> next("CODING", "Coding assignment")));
        } else {
            boolean reviewed = TakeHome.REVIEWED.equals(h.getStatus());
            steps.add(new Step("CODING", "Coding assignment", reviewed ? "DONE" : "NOW", codingText(h, now), h.getReviewerEmail(),
                    reviewed && h.getReviewedAt() != null ? h.getReviewedAt() : h.getSubmittedAt() != null ? h.getSubmittedAt() : h.getSentAt(),
                    h.getPrUrl() == null ? List.of() : List.of(new StepLink(h.workLabel(), h.getPrUrl(), true)))
                    .withScorecard(h.getSubmittedAt() != null && accessPolicy.has(actor, Capability.MANAGE_JOBS) ? h.getId() : null));
        }
        Step call = round(d, a, InterviewRound.SCREENING, "CALL", now);
        steps.add(call != null ? call : chat == null ? next("CALL", "15 min call")
                : aiStep("CALL", "15 min call (AI Coffee Chat)", chat, d.verdicts().getOrDefault(chat.getId(), List.of()), now));
        // INT-60: a score that passes needs nobody to decide.
        for (HiringStep s : List.of(HiringStep.AI_INTERVIEW, HiringStep.CODING)) {
            Step was = steps.get(s.ordinal());
            if ("NOW".equals(was.state()) && HiringProcess.stands(a, d, s) == HiringProcess.Stands.PASSED) {
                steps.set(s.ordinal(), new Step(was.key(), was.label(), "DONE", was.result(), was.who(), was.at(), was.links()).withScorecard(was.scorecard()));
            }
        }
        Step inPerson = round(d, a, InterviewRound.IN_PERSON, "IN_PERSON", now);
        steps.add(inPerson != null ? inPerson : next("IN_PERSON", InterviewRound.IN_PERSON.getLabel()));
        Step hr = round(d, a, InterviewRound.HR, "HR", now);
        steps.add(hr != null ? hr : next("HR", InterviewRound.HR.getLabel()));
        steps.add(offers.step(actor, a));
        boolean joined = a.getStage().current() == Stage.JOINED;
        boolean accepted = d.offers().containsKey(a.getId()) && d.offers().get(a.getId()).getStatus() == com.codewalnut.ats.domain.OfferStatus.ACCEPTED;
        steps.add(new Step("ONBOARDING", "Onboarding", joined ? "DONE" : "NEXT", joined ? "Joined" : null, null, null,
                onboardingApp.url() != null && accessPolicy.has(actor, Capability.MANAGE_OFFERS) && (joined || accepted)
                        ? List.of(new StepLink("Onboarding Grove", onboardingApp.url() + "/onboarding", true)) : List.of()));
        int reached = -1;
        for (int i = 0; i < steps.size(); i++) {
            // Skipping a step before it began doesn't mean the ones before it are over.
            if (!"NEXT".equals(steps.get(i).state()) || i < HiringStep.values().length && held(d, a, HiringStep.values()[i])) {
                reached = i;
            }
        }
        for (HiringStep s : HiringStep.values()) {
            StepMark m = d.marks().getOrDefault(a.getId(), Map.of()).get(s);
            if (m != null) {
                Step was = steps.get(s.ordinal());
                steps.set(s.ordinal(), new Step(was.key(), was.label(), m.getStatus() == StepStatus.SKIPPED ? "SKIPPED" : "DONE", answered(was.result()),
                        m.who(), m.getMarkedAt(), was.links(), m.getStatus()).withScorecard(was.scorecard()));
            }
        }
        for (int i = 0; i < reached; i++) {
            Step s = steps.get(i);
            // INT-60: the tests and the call don't replace each other; only what comes after all three does.
            if ("NEXT".equals(s.state()) && (i >= HiringStep.IN_PERSON.ordinal() || reached >= HiringStep.IN_PERSON.ordinal() || a.getStage().current() != Stage.SOURCED)) {
                steps.set(i, new Step(s.key(), s.label(), "SKIPPED", null, null, null, s.links()));
            }
        }
        return steps;
    }

    private static Step next(String key, String label) {
        return new Step(key, label, "NEXT", null, null, null, List.of());
    }

    private static String codingText(TakeHome h, Instant now) {
        return TakeHome.REVIEWED.equals(h.getStatus()) ? (h.getVerdict() == null ? "Reviewed" : h.verdictLabel())
                : TakeHome.SUBMITTED.equals(h.getStatus()) ? "Handed in" : h.getDueAt().isBefore(now) ? "Missed" : "Sent";
    }

    /** One candidate's journey: everything that happened, in order. */
    @Transactional(readOnly = true)
    public Journey journey(AppUser actor, UUID applicationId) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        Application a = applicationRepository.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found"));
        Data d = load(Set.of(applicationId));
        Row row = row(a, d);
        List<Event> ev = new ArrayList<>();
        ev.add(new Event(a.getCreatedAt(), "📥", "Added to the opening", a.getSource() == null ? null : a.getSource().name().replace('_', ' ').toLowerCase(Locale.ROOT)));
        insightRepository.findByApplicationId(applicationId).filter(i -> i.getFitPercent() != null).ifPresent(i ->
                ev.add(new Event(i.getUpdatedAt(), "📄", "Résumé matched " + i.getFitPercent() + "%", i.getHeadline())));
        for (AssessmentInvite i : d.invites().getOrDefault(applicationId, List.of())) {
            boolean chat = i.getAssessment().getFormat() == Assessment.Format.CALL;
            String what = chat ? "AI Coffee Chat" : "AI interview";
            ev.add(new Event(i.getSentAt(), chat ? "☕" : "🧠", what + " sent", i.getDueAt() == null ? null : "due " + WHEN.format(i.getDueAt().atZone(INDIA))));
            if (i.getLastRemindedAt() != null) {
                ev.add(new Event(i.getLastRemindedAt(), "⏰", "Reminded about the " + what,
                        i.getReminderCount() > 1 ? i.getReminderCount() + " reminders so far" : null));
            }
            if (i.getStartedAt() != null) {
                ev.add(new Event(i.getStartedAt(), "▶", what + " started", null));
            }
            if (i.getSubmittedAt() != null) {
                ev.add(new Event(i.getSubmittedAt(), "✅", what + " taken" + (i.getAiScore() == null ? "" : ": AI score " + i.getAiScore()), null));
            }
            for (AiInterviewVerdict v : d.verdicts().getOrDefault(i.getId(), List.of())) {
                ev.add(new Event(v.getCreatedAt(), "👀", (v.getReviewerName() == null ? v.getReviewerEmail() : v.getReviewerName()) + ": "
                        + v.getDecision().label(), v.getFeedback()));
            }
        }
        for (TakeHome h : d.coding().getOrDefault(applicationId, List.of())) {
            String t = com.codewalnut.ats.bank.TakeHomeTemplates.of(h.getTemplate()).title();
            ev.add(new Event(h.getSentAt(), "💻", "Coding assignment sent" + (h.isOutside() ? " by email" : ""),
                    h.isOutside() ? t : t + " · due " + WHEN.format(h.getDueAt().atZone(INDIA))));
            if (h.getSubmittedAt() != null) {
                ev.add(new Event(h.getSubmittedAt(), "📬", h.workLabel() + " handed in", h.getPrUrl()));
            }
            if (h.getReviewedAt() != null) {
                ev.add(new Event(h.getReviewedAt(), "🧪", "Coding review: " + (h.getVerdict() == null ? "reviewed" : h.verdictLabel()), h.getReviewNotes()));
            }
        }
        Set<UUID> fromRequests = new java.util.HashSet<>();
        for (InterviewRequest r : d.requests().getOrDefault(applicationId, List.of())) {
            ev.add(new Event(r.getCreatedAt(), "🤝", "Asked for " + roundName(r.getRound()) + " times", null));
            if (r.getWindowsAt() != null) {
                ev.add(new Event(r.getWindowsAt(), "🗓", "Candidate gave their free times", r.getCandidateNote()));
            }
            Interview iv = r.getInterviewId() == null ? null : d.interviews().get(r.getInterviewId());
            if (iv != null) {
                fromRequests.add(iv.getId());
                interviewEvents(ev, d, iv);
            }
        }
        // INT-40: rounds scheduled straight from the candidate's panel.
        d.interviews().values().stream().filter(i -> i.getRound() != null && !fromRequests.contains(i.getId())
                && i.getStatus() != com.codewalnut.ats.domain.InterviewStatus.CANCELLED).forEach(i -> interviewEvents(ev, d, i));
        List<ApplicationEvent> history = eventRepository.findByApplicationIdOrderByCreatedAtDesc(applicationId);
        for (ApplicationEvent e : history) {
            if (e.getToStage() != null) {
                ev.add(new Event(e.getCreatedAt(), "➡", "Moved to " + e.getToStage().current().getLabel(), e.getNote()));
                continue;
            }
            // Tests, slots and interviews are above, from their own records.
            String title = switch (e.getType()) {
                case NOTE -> "Note";
                case CONTACT_LOGGED -> "Contact outside ATS Grove";
                case EMAIL_SENT -> "Email sent";
                case WHATSAPP_SENT -> "WhatsApp sent";
                case DOCS_REQUESTED -> "Documents requested";
                case DOC_UPLOADED -> "Document uploaded";
                case SHARED_WITH_CLIENT -> "Client sharing changed";
                case INTERVIEW_CANCELLED -> "Interview cancelled";
                case INTERVIEW_MOVED -> "Interview rescheduled";
                case STEP_MARKED -> "Hiring step updated";
                default -> null;
            };
            if (title != null) {
                ev.add(new Event(e.getCreatedAt(), "📌", title + (e.getActorEmail() == null ? "" : " by " + e.getActorEmail()), e.getNote()));
            }
        }
        for (AutopilotAction x : actionRepository.findByApplicationIdIn(List.of(applicationId))) {
            if ("SEND_EVALUATION".equals(x.getKind()) || "PROPOSED".equals(x.getStatus()) || "FAILED".equals(x.getStatus())) {
                ev.add(new Event(x.getCreatedAt(), "🤖", "Autopilot: " + AutopilotService.kindLabel(x.getKind())
                        + ("PROPOSED".equals(x.getStatus()) ? " (waiting for your approval)" : "FAILED".equals(x.getStatus()) ? " (couldn't)" : ""), x.getDetail()));
            }
        }
        ev.removeIf(e -> e.at() == null);
        ev.sort(Comparator.comparing(Event::at));
        return new Journey(a.getId(), a.getJob().getId(), a.getCandidate().getName(), a.getCandidate().getEmail(), a.getJob().getTitle(),
                a.getStage().current().getLabel(), row.step(), row.waitingOn(), stepNotes.on(steps(actor, a, d), a, d, history), ev);
    }
}
