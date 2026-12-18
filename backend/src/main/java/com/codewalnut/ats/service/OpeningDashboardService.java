package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEvent;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AutopilotAction;
import com.codewalnut.ats.domain.CandidateInsight;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Dashboard;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Event;
import com.codewalnut.ats.dto.OpeningDashboardDtos.FunnelStep;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Journey;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Row;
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

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH);

    private final AccessPolicy accessPolicy;
    private final JobOpeningRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationEventRepository eventRepository;
    private final CandidateInsightRepository insightRepository;
    private final AssessmentInviteRepository inviteRepository;
    private final AiInterviewVerdictRepository verdictRepository;
    private final TakeHomeRepository takeHomeRepository;
    private final InterviewRequestRepository requestRepository;
    private final InterviewRepository interviewRepository;
    private final InterviewFeedbackRepository feedbackRepository;
    private final AutopilotActionRepository actionRepository;
    private final AutopilotSettingRepository settingRepository;

    /** Everything about the candidates in one opening, loaded once. */
    private record Data(Map<UUID, Integer> fit, Map<UUID, List<AssessmentInvite>> invites, Map<UUID, List<AiInterviewVerdict>> verdicts,
            Map<UUID, List<TakeHome>> coding, Map<UUID, List<InterviewRequest>> requests, Map<UUID, Interview> interviews,
            Map<UUID, List<InterviewFeedback>> feedback) {}

    private Data load(Set<UUID> ids) {
        Map<UUID, Integer> fit = insightRepository.findByApplicationIdIn(ids).stream().filter(i -> i.getFitPercent() != null)
                .collect(Collectors.toMap(CandidateInsight::getApplicationId, CandidateInsight::getFitPercent, (a, b) -> a));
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
        return new Data(fit, invites, verdicts, coding, requests, interviews, feedback);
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
                new FunnelStep("chat", "AI Coffee Chat sent", count.applyAsInt(a -> chat(d, a) != null)),
                new FunnelStep("chatDone", "Coffee Chat taken", count.applyAsInt(a -> taken(chat(d, a)))),
                new FunnelStep("ai", "AI interview sent", count.applyAsInt(a -> ai(d, a) != null)),
                new FunnelStep("aiDone", "AI interview taken", count.applyAsInt(a -> taken(ai(d, a)))),
                new FunnelStep("select", "Reviewer said Select", count.applyAsInt(a -> selected(d, a))),
                new FunnelStep("coding", "Coding assignment sent", count.applyAsInt(a -> coding(d, a) != null)),
                new FunnelStep("codingHire", "Coding review: Hire", count.applyAsInt(a -> coding(d, a) != null && "HIRE".equals(coding(d, a).getVerdict()))),
                new FunnelStep("interview", "Personal interview booked", count.applyAsInt(a -> interview(d, a) != null)),
                new FunnelStep("recommend", "Recommended to hire", count.applyAsInt(a -> AutopilotService.hire(feedback(d, a)))),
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

    private static AssessmentInvite chat(Data d, Application a) {
        return d.invites().getOrDefault(a.getId(), List.of()).stream().filter(i -> i.getAssessment().getFormat() == Assessment.Format.CALL)
                .findFirst().orElse(null);
    }

    private static AssessmentInvite ai(Data d, Application a) {
        return d.invites().getOrDefault(a.getId(), List.of()).stream().filter(i -> i.getAssessment().getFormat() != Assessment.Format.CALL)
                .findFirst().orElse(null);
    }

    private static boolean taken(AssessmentInvite i) {
        return i != null && i.getStatus() == AssessmentInvite.Status.SUBMITTED;
    }

    private static boolean selected(Data d, Application a) {
        AssessmentInvite i = ai(d, a);
        return i != null && d.verdicts().getOrDefault(i.getId(), List.of()).stream().anyMatch(v -> v.getDecision() == AiInterviewVerdict.Decision.SELECT);
    }

    private static TakeHome coding(Data d, Application a) {
        return d.coding().getOrDefault(a.getId(), List.of()).stream().max(Comparator.comparing(TakeHome::getSentAt)).orElse(null);
    }

    private static InterviewRequest request(Data d, Application a) {
        return d.requests().getOrDefault(a.getId(), List.of()).stream().max(Comparator.comparing(InterviewRequest::getCreatedAt)).orElse(null);
    }

    private static Interview interview(Data d, Application a) {
        InterviewRequest r = request(d, a);
        return r == null || r.getInterviewId() == null ? null : d.interviews().get(r.getInterviewId());
    }

    private static List<InterviewFeedback> feedback(Data d, Application a) {
        Interview i = interview(d, a);
        return i == null ? List.of() : d.feedback().getOrDefault(i.getId(), List.of()).stream().filter(f -> f.getRecommendation() != null).toList();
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

    /** Where the candidate is now and who has to act next. */
    private Row row(Application a, Data d) {
        Instant now = Instant.now();
        AssessmentInvite chat = chat(d, a);
        AssessmentInvite ai = ai(d, a);
        List<AiInterviewVerdict> v = ai == null ? List.of() : d.verdicts().getOrDefault(ai.getId(), List.of());
        String verdict = v.isEmpty() ? null : v.stream().map(x -> (x.getReviewerName() == null ? x.getReviewerEmail() : x.getReviewerName().split(" ")[0])
                + ": " + x.getDecision().label().split(" ")[0]).collect(Collectors.joining(", "));
        TakeHome h = coding(d, a);
        String codingText = h == null ? null : TakeHome.REVIEWED.equals(h.getStatus())
                ? (h.getVerdict() == null ? "Reviewed" : switch (h.getVerdict()) {
                    case "HIRE" -> "Hire";
                    case "MAYBE" -> "Maybe";
                    default -> "No hire";
                }) : TakeHome.SUBMITTED.equals(h.getStatus()) ? "Handed in" : h.getDueAt().isBefore(now) ? "Missed" : "Sent";
        InterviewRequest r = request(d, a);
        Interview iv = interview(d, a);
        List<InterviewFeedback> fb = feedback(d, a);
        String interviewText = r == null ? null : iv == null
                ? (InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus()) ? "Times given" : "Asked for times")
                : !fb.isEmpty() ? (AutopilotService.hire(fb) ? "Recommend hire" : "Not recommended")
                : iv.getStartAt() != null && iv.getStartAt().isAfter(now) ? "On " + WHEN.format(iv.getStartAt().atZone(INDIA)) : "Done · feedback due";
        String step;
        String waiting;
        Stage stage = a.getStage().current();
        if (a.getStage().isExit()) {
            step = "Not progressing";
            waiting = "—";
        } else if (stage == Stage.OFFER_SENT || stage == Stage.JOINED || stage == Stage.SHORTLISTED) {
            step = a.getStage().getLabel();
            waiting = stage == Stage.JOINED ? "—" : "You";
        } else if (r != null) {
            step = "Personal interview · " + interviewText;
            waiting = iv == null ? (InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus()) ? "You (book it)" : "Candidate")
                    : !fb.isEmpty() ? "You (decide)" : iv.getStartAt() != null && iv.getStartAt().isAfter(now) ? "Interview day" : "Interviewer";
        } else if (h != null) {
            step = "Coding assignment · " + codingText;
            waiting = TakeHome.REVIEWED.equals(h.getStatus()) ? "You" : TakeHome.SUBMITTED.equals(h.getStatus())
                    ? (h.getReviewerEmail() == null ? "Reviewer" : h.getReviewerEmail().split("@")[0]) : "Candidate";
        } else if (ai != null) {
            step = "AI interview · " + inviteStatus(ai, now) + (ai.getAiScore() == null ? "" : " (" + ai.getAiScore() + ")");
            waiting = !taken(ai) ? "Candidate" : ai.getEvaluation() != AssessmentInvite.Evaluation.DONE ? "AI"
                    : v.isEmpty() ? (ai.getAssignedReviewerEmail() == null ? "Reviewer" : ai.getAssignedReviewerEmail().split("@")[0]) : "You";
        } else if (chat != null) {
            step = "Coffee Chat · " + inviteStatus(chat, now) + (chat.getAiScore() == null ? "" : " (" + chat.getAiScore() + ")");
            waiting = !taken(chat) ? "Candidate" : chat.getEvaluation() != AssessmentInvite.Evaluation.DONE ? "AI" : "You";
        } else {
            step = d.fit().containsKey(a.getId()) ? "Résumé scored" : "New";
            waiting = "You";
        }
        Instant last = Stream.of(a.getUpdatedAt(), chat == null ? null : latest(chat), ai == null ? null : latest(ai),
                        h == null ? null : (h.getSubmittedAt() != null ? h.getSubmittedAt() : h.getSentAt()),
                        r == null ? null : (r.getWindowsAt() != null ? r.getWindowsAt() : r.getCreatedAt()))
                .filter(Objects::nonNull).max(Instant::compareTo).orElse(a.getCreatedAt());
        return new Row(a.getId(), a.getCandidate().getName(), a.getStage().current().getLabel(), d.fit().get(a.getId()),
                chat == null ? null : chat.getAiScore(), inviteStatus(chat, now), ai == null ? null : ai.getAiScore(), inviteStatus(ai, now),
                verdict, codingText, interviewText, step, waiting, last);
    }

    private static Instant latest(AssessmentInvite i) {
        return Stream.of(i.getSubmittedAt(), i.getStartedAt(), i.getLastRemindedAt(), i.getSentAt()).filter(Objects::nonNull)
                .max(Instant::compareTo).orElse(null);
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
            ev.add(new Event(h.getSentAt(), "💻", "Coding assignment sent", t + " · due " + WHEN.format(h.getDueAt().atZone(INDIA))));
            if (h.getSubmittedAt() != null) {
                ev.add(new Event(h.getSubmittedAt(), "📬", "Pull request handed in", h.getPrUrl()));
            }
            if (h.getReviewedAt() != null) {
                ev.add(new Event(h.getReviewedAt(), "🧪", "Coding review: " + (h.getVerdict() == null ? "reviewed" : switch (h.getVerdict()) {
                    case "HIRE" -> "Hire";
                    case "MAYBE" -> "Maybe";
                    default -> "No hire";
                }), h.getReviewNotes()));
            }
        }
        for (InterviewRequest r : d.requests().getOrDefault(applicationId, List.of())) {
            ev.add(new Event(r.getCreatedAt(), "🤝", "Asked for personal interview times", null));
            if (r.getWindowsAt() != null) {
                ev.add(new Event(r.getWindowsAt(), "🗓", "Candidate gave their free times", r.getCandidateNote()));
            }
            Interview iv = r.getInterviewId() == null ? null : d.interviews().get(r.getInterviewId());
            if (iv != null) {
                ev.add(new Event(iv.getCreatedAt(), "📅", "Personal interview booked", iv.getStartAt() == null ? null
                        : "for " + WHEN.format(iv.getStartAt().atZone(INDIA)) + " (India time)"));
                for (InterviewFeedback f : d.feedback().getOrDefault(iv.getId(), List.of())) {
                    if (f.getRecommendation() != null) {
                        ev.add(new Event(f.getSubmittedAt() == null ? f.getUpdatedAt() : f.getSubmittedAt(), "📝",
                                (f.getAuthorName() == null ? f.getAuthorEmail() : f.getAuthorName()) + ": " + switch (f.getRecommendation()) {
                                    case STRONG_YES -> "Strong yes";
                                    case YES -> "Yes";
                                    case NO -> "No";
                                    case STRONG_NO -> "Strong no";
                                }, f.getStrengths()));
                    }
                }
            }
        }
        for (ApplicationEvent e : eventRepository.findByApplicationIdOrderByCreatedAtDesc(applicationId)) {
            if (e.getToStage() != null) {
                ev.add(new Event(e.getCreatedAt(), "➡", "Moved to " + e.getToStage().current().getLabel(), e.getNote()));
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
                a.getStage().current().getLabel(), row.step(), row.waitingOn(), ev);
    }
}
