package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.DocumentKind;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.domain.JobStatus;
import com.codewalnut.ats.domain.ResumeIntake;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.dto.HiringBriefDtos.Brief;
import com.codewalnut.ats.dto.HiringBriefDtos.Count;
import com.codewalnut.ats.dto.HiringBriefDtos.Day;
import com.codewalnut.ats.dto.HiringBriefDtos.Decision;
import com.codewalnut.ats.dto.HiringBriefDtos.Opening;
import com.codewalnut.ats.dto.HiringBriefDtos.Slot;
import com.codewalnut.ats.dto.HiringBriefDtos.Totals;
import com.codewalnut.ats.repository.AiInterviewVerdictRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.InterviewRequestRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.repository.ResumeIntakeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
 * PIPE-42: the daily hiring brief, like the one the team used to put together by hand: headline numbers, the pipeline
 * per open opening, the next three days of interviews booked in Grove, and what needs a decision. Read-only; only
 * Grove's own records (not Gmail or the calendar outside Grove).
 */
@Service
@RequiredArgsConstructor
public class HiringBriefService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    private final AccessPolicy accessPolicy;
    private final JobOpeningRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final AssessmentInviteRepository inviteRepository;
    private final AiInterviewVerdictRepository verdictRepository;
    private final InterviewRepository interviewRepository;
    private final InterviewRequestRepository requestRepository;
    private final ResumeIntakeRepository intakeRepository;
    private final CandidateDocumentRepository documentRepository;
    private final Members members;
    private final TakeHomeService takeHomes;
    private final StepMarks stepMarks;

    @Transactional(readOnly = true)
    public Brief brief(AppUser actor) {
        accessPolicy.require(actor, Capability.VIEW_REPORTS);
        LocalDate today = LocalDate.now(INDIA);
        List<JobOpening> jobs = jobRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(j -> j.getStatus() == JobStatus.OPEN).toList();
        Map<String, String> byEmail = members.activeUsers().stream().collect(Collectors.toMap(
                u -> u.getEmail().toLowerCase(Locale.ROOT), u -> u.getName() == null || u.getName().isBlank() ? u.getEmail() : u.getName(),
                (a, b) -> a));

        List<Opening> openings = new ArrayList<>();
        List<Decision> decisions = new ArrayList<>();
        List<Application> allApps = new ArrayList<>();
        for (JobOpening job : jobs) {
            List<Application> apps = applicationRepository.findByJobIdOrderByCandidateNameAsc(job.getId());
            allApps.addAll(apps);
            Set<UUID> appIds = apps.stream().map(Application::getId).collect(Collectors.toSet());
            Set<UUID> withResume = new HashSet<>();
            if (!apps.isEmpty()) {
                Map<UUID, UUID> candidateToApp = apps.stream().collect(Collectors.toMap(a -> a.getCandidate().getId(), Application::getId, (a, b) -> a));
                for (Object[] row : documentRepository.kindsFor(candidateToApp.keySet())) {
                    if (row[1] == DocumentKind.ORIGINAL_RESUME) {
                        withResume.add((UUID) row[0]);
                    }
                }
            }
            List<AssessmentInvite> invites = appIds.isEmpty() ? List.of() : inviteRepository.findByApplicationIdInOrderBySentAtDesc(appIds)
                    .stream().filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW
                            && i.getStatus() != AssessmentInvite.Status.CANCELLED).toList();
            List<AssessmentInvite> chats = invites.stream().filter(i -> i.getAssessment().getFormat() == Assessment.Format.CALL).toList();
            List<AssessmentInvite> ai = invites.stream().filter(i -> i.getAssessment().getFormat() != Assessment.Format.CALL).toList();
            List<AssessmentInvite> submitted = invites.stream().filter(i -> i.getStatus() == AssessmentInvite.Status.SUBMITTED).toList();
            Map<UUID, List<AiInterviewVerdict>> verdicts = submitted.isEmpty() ? Map.of()
                    : verdictRepository.findByInviteIdInOrderByCreatedAtAsc(submitted.stream().map(AssessmentInvite::getId).toList())
                            .stream().collect(Collectors.groupingBy(AiInterviewVerdict::getInviteId));
            int[] coding = takeHomes.counts(appIds);
            Map<Stage, Long> stages = apps.stream().collect(Collectors.groupingBy(a -> a.getStage().current(), Collectors.counting()));
            openings.add(new Opening(job.getId().toString(), job.getTitle(), job.getOpenings(), apps.size(), withResume.size(),
                    chats.size(), (int) chats.stream().filter(i -> i.getStatus() == AssessmentInvite.Status.SUBMITTED).count(),
                    ai.size(), (int) ai.stream().filter(i -> i.getStatus() == AssessmentInvite.Status.SUBMITTED).count(),
                    verdicts.size(), n(stages, Stage.SELECTED_FOR_INTERVIEW), n(stages, Stage.INTERVIEWED),
                    n(stages, Stage.SHORTLISTED), n(stages, Stage.OFFER_SENT) + n(stages, Stage.JOINED), coding[0], coding[1]));
            if (coding[2] > 0) {
                decisions.add(new Decision("CODING_TO_REVIEW", "Coding assignments to review · " + job.getTitle(),
                        coding[2] + " pull request" + (coding[2] == 1 ? " is" : "s are") + " handed in and waiting for a review.", "/coding-assignments"));
            }

            // What needs a decision, per opening.
            String link = "/jobs/" + job.getId();
            // Already sent the coding assignment or booked for a round: that decision has been made.
            Set<UUID> movedOn = new HashSet<>(takeHomes.sentTo(appIds));
            if (!appIds.isEmpty()) {
                interviewRepository.findByApplicationIdIn(appIds).stream().filter(i -> i.getStatus() != InterviewStatus.CANCELLED
                        && i.getRound() != InterviewRound.SCREENING).forEach(i -> movedOn.add(i.getApplication().getId()));
            }
            // PIPE-58: the hiring team already said how the AI interview went, or that a later step did.
            Set<UUID> decided = stepMarks.of(appIds).entrySet().stream().filter(e -> e.getValue().keySet().stream().anyMatch(s -> s != HiringStep.CALL))
                    .map(Map.Entry::getKey).collect(Collectors.toSet());
            List<String> selectNotMoved = new ArrayList<>();
            List<String> split = new ArrayList<>();
            int waiting = 0;
            for (AssessmentInvite i : submitted) {
                List<AiInterviewVerdict> v = verdicts.getOrDefault(i.getId(), List.of());
                Application app = i.getApplication();
                if (decided.contains(app.getId())) {
                    continue;
                }
                if (v.isEmpty()) {
                    waiting++;
                    continue;
                }
                boolean select = v.stream().anyMatch(x -> x.getDecision() == AiInterviewVerdict.Decision.SELECT);
                boolean reject = v.stream().anyMatch(x -> x.getDecision() == AiInterviewVerdict.Decision.REJECT);
                if (select && reject) {
                    split.add(app.getCandidate().getName());
                } else if (select && !app.getStage().isExit() && !movedOn.contains(app.getId())
                        && app.getStage().current().ordinal() < Stage.SELECTED_FOR_INTERVIEW.ordinal()) {
                    selectNotMoved.add(app.getCandidate().getName() + " (" + String.join(", ", v.stream()
                            .filter(x -> x.getDecision() == AiInterviewVerdict.Decision.SELECT).map(x -> first(x.getReviewerName(), x.getReviewerEmail())).toList()) + ")");
                }
            }
            if (!selectNotMoved.isEmpty()) {
                decisions.add(new Decision("SELECT_NOT_MOVED", "Reviewers said Select · " + job.getTitle(),
                        names(selectNotMoved) + ": a reviewer recommends the next round, but " + (selectNotMoved.size() == 1 ? "they're" : "they're all")
                                + " waiting for the next step. Send the coding assignment, book the in person interview, or decide.", link));
            }
            if (!split.isEmpty()) {
                decisions.add(new Decision("SPLIT_VERDICT", "Reviewers disagree · " + job.getTitle(),
                        names(split) + ": one reviewer says Select and another Don't progress. Decide, or ask for a third view.", link));
            }
            if (waiting > 0) {
                decisions.add(new Decision("WAITING_REVIEW", "Waiting for a human review · " + job.getTitle(),
                        waiting + " submitted AI interview" + (waiting == 1 ? " has" : "s have") + " no reviewer verdict yet. Assign them under Interviews → AI interviews.",
                        "/ai-interviews"));
            }
            long failed = intakeRepository.findByJobIdAndCreatedAtAfterOrderByCreatedAtAsc(job.getId(), Instant.now().minus(Duration.ofDays(7)))
                    .stream().filter(r -> r.getStatus() == ResumeIntake.Status.FAILED).count();
            if (failed > 0) {
                decisions.add(new Decision("RESUMES_FAILED", "Résumés not read · " + job.getTitle(),
                        failed + " résumé" + (failed == 1 ? "" : "s") + " uploaded this week couldn't be read. Open Upload résumés to try again or add them by hand.", link));
            }
        }

        // Personal interviews: candidates have given times and nobody has picked one.
        Map<UUID, Application> appsById = allApps.stream().collect(Collectors.toMap(Application::getId, a -> a, (a, b) -> a));
        List<String> windows = requestRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(r -> InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus()) && appsById.containsKey(r.getApplicationId()))
                .map(r -> appsById.get(r.getApplicationId()).getCandidate().getName()).toList();
        if (!windows.isEmpty()) {
            decisions.add(0, new Decision("WINDOWS_GIVEN", "Pick an interview time",
                    names(windows) + (windows.size() == 1 ? " has" : " have") + " sent their free times. Pick one under Interviews and the Meet goes out.",
                    "/interviews"));
        }

        // The next three days: interviews booked in Grove.
        Instant from = today.atStartOfDay(INDIA).toInstant();
        Instant to = today.plusDays(3).atStartOfDay(INDIA).toInstant();
        Set<UUID> openIds = jobs.stream().map(JobOpening::getId).collect(Collectors.toSet());
        List<Interview> upcoming = interviewRepository.findByStatusAndEndAtAfterOrderByStartAtAsc(InterviewStatus.SCHEDULED, from).stream()
                .filter(i -> i.getStartAt().isBefore(to) && openIds.contains(i.getApplication().getJob().getId())).toList();
        List<Day> days = new ArrayList<>();
        for (int d = 0; d < 3; d++) {
            LocalDate date = today.plusDays(d);
            List<Interview> on = upcoming.stream().filter(i -> i.getStartAt().atZone(INDIA).toLocalDate().equals(date)).toList();
            List<Slot> slots = on.stream().map(i -> new Slot(i.getStartAt(), i.getEndAt(), i.getApplication().getCandidate().getName(),
                    interviewers(i.getInterviewerEmails(), byEmail), i.getApplication().getJob().getTitle(), i.getTitle())).toList();
            Map<String, Integer> counts = new LinkedHashMap<>();
            jobs.forEach(j -> counts.put(j.getTitle(), 0));
            on.forEach(i -> counts.merge(i.getApplication().getJob().getTitle(), 1, Integer::sum));
            days.add(new Day(date, (d == 0 ? "Today · " : d == 1 ? "Tomorrow · " : "") + date.format(DAY), slots,
                    counts.entrySet().stream().filter(e -> e.getValue() > 0).map(e -> new Count(e.getKey(), e.getValue())).toList()));
        }
        // Someone is selected for interview but nothing is booked for that opening in the next three days.
        for (Opening o : openings) {
            boolean booked = upcoming.stream().anyMatch(i -> i.getApplication().getJob().getId().toString().equals(o.id()));
            if (o.selectedForInterview() > 0 && !booked) {
                decisions.add(new Decision("NO_INTERVIEW_BOOKED", "Nothing booked · " + o.title(),
                        o.selectedForInterview() + " selected for interview, but no interview is booked in the next three days.", "/jobs/" + o.id()));
            }
        }

        // The busiest openings first (the brief shows four).
        openings.sort(java.util.Comparator.comparingInt(Opening::applications).reversed());
        Totals totals = new Totals(openings.stream().mapToInt(Opening::applications).sum(), openings.stream().mapToInt(Opening::coffeeChatsSent).sum(),
                openings.stream().mapToInt(Opening::aiSubmitted).sum(), openings.stream().mapToInt(Opening::selectedForInterview).sum());
        int next = days.stream().mapToInt(d -> d.interviews().size()).sum();
        String headline = totals.selectedForInterview() == 0 && next == 0
                ? "No one is selected for interview yet. Review the AI interviews and pick the strongest."
                : totals.selectedForInterview() + (totals.selectedForInterview() == 1 ? " candidate is" : " candidates are")
                        + " selected for interview, with " + next + " interview" + (next == 1 ? "" : "s")
                        + " booked in the next three days. Decide from these before opening another batch.";
        return new Brief(today, headline, totals, openings, days, decisions, Instant.now());
    }

    private static int n(Map<Stage, Long> stages, Stage s) {
        return stages.getOrDefault(s, 0L).intValue();
    }

    private static String names(List<String> list) {
        return list.size() <= 4 ? String.join(", ", list) : String.join(", ", list.subList(0, 4)) + " and " + (list.size() - 4) + " more";
    }

    private static String first(String name, String email) {
        String n = name == null || name.isBlank() ? email : name;
        return n == null ? "" : n.split(" ")[0];
    }

    private static String interviewers(String emails, Map<String, String> byEmail) {
        if (emails == null || emails.isBlank()) {
            return "";
        }
        return java.util.Arrays.stream(emails.split(","))
                .map(e -> e.strip().toLowerCase(Locale.ROOT)).filter(e -> !e.isEmpty())
                .map(e -> byEmail.getOrDefault(e, e).split(" ")[0]).collect(Collectors.joining(", "));
    }
}
