package com.codewalnut.ats.service;

import com.codewalnut.ats.client.AutopilotGoogle;
import com.codewalnut.ats.client.GoogleAccess;
import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AutopilotAccount;
import com.codewalnut.ats.domain.AutopilotAction;
import com.codewalnut.ats.domain.AutopilotSetting;
import com.codewalnut.ats.domain.CandidateInsight;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.AutopilotDtos.Action;
import com.codewalnut.ats.dto.AutopilotDtos.Rules;
import com.codewalnut.ats.dto.AutopilotDtos.View;
import com.codewalnut.ats.dto.InterviewRequestDtos.Window;
import com.codewalnut.ats.repository.AiInterviewVerdictRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.AutopilotAccountRepository;
import com.codewalnut.ats.repository.AutopilotActionRepository;
import com.codewalnut.ats.repository.AutopilotSettingRepository;
import com.codewalnut.ats.repository.CandidateInsightRepository;
import com.codewalnut.ats.repository.InterviewRequestRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * PIPE-43: the hiring Autopilot's rules, its connected Google account, the activity log and the plan of what to do
 * next for each candidate (worked out here in one read transaction; done by {@link AutopilotEngine}).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AutopilotService {

    static final Set<Stage> ACTIVE = EnumSet.of(Stage.SOURCED, Stage.SELECTED_FOR_INTERVIEW, Stage.INTERVIEWED);

    private final AutopilotSettingRepository settings;
    private final AutopilotActionRepository actions;
    private final AutopilotAccountRepository accounts;
    private final AutopilotGoogle google;
    private final JobOpeningRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final AssessmentInviteRepository inviteRepository;
    private final AiInterviewVerdictRepository verdictRepository;
    private final CandidateInsightRepository insightRepository;
    private final TakeHomeRepository takeHomeRepository;
    private final InterviewRequestRepository requestRepository;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<OAuth2AuthorizedClientRepository> authorizedClients;
    private final com.codewalnut.ats.repository.InterviewRepository interviewRepository;
    private final com.codewalnut.ats.repository.InterviewFeedbackRepository feedbackRepository;
    private final InterviewerService interviewerService;
    private final FeedbackAskService feedbackAsks;
    private final com.codewalnut.ats.repository.ApplicationEventRepository eventRepository;
    private final InterviewPackService packs;
    private final StepMarks stepMarks;
    private final ScoutPlan scout;

    public void requireManage(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
    }

    // ---- rules ----

    @Transactional(readOnly = true)
    public View view(AppUser actor, UUID jobId) {
        requireManage(actor);
        jobRepository.findById(jobId).orElseThrow(() -> new NotFoundException("Opening not found"));
        AutopilotSetting s = settings.findById(jobId).orElse(null);
        Rules rules = s == null ? defaults(actor) : rules(s);
        List<AutopilotAction> recent = actions.findTop200ByJobIdOrderByCreatedAtDesc(jobId);
        Map<UUID, String> names = names(recent.stream().map(AutopilotAction::getApplicationId).collect(Collectors.toSet()));
        List<Action> proposals = recent.stream().filter(a -> AutopilotAction.PROPOSED.equals(a.getStatus())).map(a -> action(a, names)).toList();
        List<Action> activity = recent.stream().filter(a -> !AutopilotAction.PROPOSED.equals(a.getStatus())).limit(100).map(a -> action(a, names)).toList();
        String lastRun = recent.isEmpty() ? null : recent.get(0).getCreatedAt().toString();
        return new View(jobId, rules, s == null ? actor.getEmail() : s.getOwnerEmail(), google.accountEmail(), google.configured(),
                proposals, activity, lastRun);
    }

    private Rules defaults(AppUser actor) {
        return new Rules(false, false, 60, 70, 70, 40, true, true, true, List.of(), "REPAIR", "main", null, List.of(), List.of(), null, null, 45, 1,
                true, 2, true, true,
                List.of(actor.getEmail()), List.of(actor.getEmail()), List.of());
    }

    static List<com.codewalnut.ats.dto.AutopilotDtos.SkillRoute> skillMap(AutopilotSetting s, ObjectMapper om) {
        if (s.getSkillMap() == null) {
            return List.of();
        }
        try {
            return om.readValue(s.getSkillMap(), new TypeReference<List<com.codewalnut.ats.dto.AutopilotDtos.SkillRoute>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    List<com.codewalnut.ats.dto.AutopilotDtos.SkillRoute> skillMap(AutopilotSetting s) {
        return skillMap(s, objectMapper);
    }

    public List<com.codewalnut.ats.dto.AutopilotDtos.SkillRoute> skillMapOf(AutopilotSetting s) {
        return skillMap(s, objectMapper);
    }

    private Rules rules(AutopilotSetting s) {
        return new Rules(s.isEnabled(), s.isFixedProcess(), s.getResumeMin(), s.getChatMin(), s.getInterviewMin(), s.getRejectBelow(), s.isCoffeeChat(),
                s.isAiInterview(), s.isNeedReviewer(), split(s.getReviewers()), s.getCodingTemplate(), s.getCodingRevision(), s.getCodingReviewer(),
                split(s.getInterviewers()), skillMap(s), s.getFallbackInterviewer(), s.getSchedulerEmail(), s.getInterviewMinutes(), Math.max(1, s.getInterviewersPerInterview()),
                s.isPickBySkill(), s.getRemindAfterDays(), s.isRejectEnabled(), s.isRejectAsk(),
                split(s.getNotifyEmails()), split(s.getEvaluationTo()), split(s.getHireTo()));
    }

    @Transactional
    public View save(AppUser actor, UUID jobId, Rules r) {
        requireManage(actor);
        jobRepository.findById(jobId).orElseThrow(() -> new NotFoundException("Opening not found"));
        boolean anyInterviewer = (r.interviewers() != null && !r.interviewers().isEmpty()) || StringUtils.hasText(r.fallbackInterviewer())
                || (r.skillMap() != null && r.skillMap().stream().anyMatch(x -> StringUtils.hasText(x.email())));
        if (r.enabled() && !r.fixedProcess() && !anyInterviewer) {
            throw new IllegalArgumentException("interviewers: choose who takes the personal interview before turning the Autopilot on");
        }
        if (r.codingTemplate() != null && !r.codingTemplate().isBlank()) {
            com.codewalnut.ats.bank.TakeHomeTemplates.of(r.codingTemplate());
        }
        AutopilotSetting s = settings.findById(jobId).orElseGet(() -> AutopilotSetting.builder().jobId(jobId).build());
        s.setEnabled(r.enabled());
        s.setFixedProcess(r.fixedProcess());
        s.setOwnerEmail(actor.getEmail());
        s.setResumeMin(r.resumeMin());
        s.setChatMin(r.chatMin());
        s.setInterviewMin(r.interviewMin());
        s.setRejectBelow(r.rejectBelow());
        s.setCoffeeChat(r.coffeeChat());
        s.setAiInterview(r.aiInterview());
        s.setNeedReviewer(r.needReviewer());
        s.setReviewers(join(r.reviewers()));
        s.setCodingTemplate(StringUtils.hasText(r.codingTemplate()) ? r.codingTemplate().strip().toUpperCase() : null);
        s.setCodingRevision(StringUtils.hasText(r.codingRevision()) ? r.codingRevision().strip() : "main");
        s.setCodingReviewer(StringUtils.hasText(r.codingReviewer()) ? r.codingReviewer().strip() : null);
        s.setInterviewers(join(r.interviewers()));
        List<com.codewalnut.ats.dto.AutopilotDtos.SkillRoute> map = r.skillMap() == null ? List.of() : r.skillMap().stream()
                .filter(x -> StringUtils.hasText(x.skill()) && StringUtils.hasText(x.email()))
                .map(x -> new com.codewalnut.ats.dto.AutopilotDtos.SkillRoute(x.skill().strip(), x.email().strip())).toList();
        try {
            s.setSkillMap(map.isEmpty() ? null : objectMapper.writeValueAsString(map));
        } catch (Exception e) {
            throw new IllegalArgumentException("skillMap: couldn't be saved");
        }
        s.setFallbackInterviewer(StringUtils.hasText(r.fallbackInterviewer()) ? r.fallbackInterviewer().strip() : null);
        map.forEach(x -> interviewerService.addSkill(actor, x.email(), x.skill()));
        s.setSchedulerEmail(StringUtils.hasText(r.schedulerEmail()) ? r.schedulerEmail().strip() : null);
        s.setInterviewMinutes(r.interviewMinutes());
        s.setInterviewersPerInterview(Math.max(1, r.interviewersPerInterview()));
        s.setPickBySkill(r.pickBySkill());
        s.setRemindAfterDays(r.remindAfterDays());
        s.setRejectEnabled(r.rejectEnabled());
        s.setRejectAsk(r.rejectAsk());
        s.setNotifyEmails(join(r.notifyEmails() == null || r.notifyEmails().isEmpty() ? List.of(actor.getEmail()) : r.notifyEmails()));
        s.setEvaluationTo(join(r.evaluationTo() == null || r.evaluationTo().isEmpty() ? List.of(actor.getEmail()) : r.evaluationTo()));
        s.setHireTo(join(r.hireTo()));
        s.setUpdatedAt(Instant.now());
        settings.saveAndFlush(s);
        if (s.isEnabled() && s.isFixedProcess()) {
            // INT-61: Scout rejects nobody, so what the older rules proposed is off the table.
            actions.findByJobIdAndStatus(jobId, AutopilotAction.PROPOSED).forEach(a ->
                    close(a.getId(), AutopilotAction.DISMISSED, "Withdrawn when Scout took over: " + a.getDetail()));
        }
        auditService.record(actor, com.codewalnut.ats.domain.AuditAction.AUTOPILOT_CHANGED, "JobOpening", jobId,
                Map.of("enabled", r.enabled(), "fixedProcess", r.fixedProcess(), "rejectAsk", r.rejectAsk()));
        return view(actor, jobId);
    }

    /** INT-61: what Scout would do in this opening if it ran now, whether or not it is on. Changes nothing. */
    @Transactional(readOnly = true)
    public com.codewalnut.ats.dto.AutopilotDtos.Preview preview(AppUser actor, UUID jobId) {
        requireManage(actor);
        jobRepository.findById(jobId).orElseThrow(() -> new NotFoundException("Opening not found"));
        List<Step> steps = scout.steps(jobId, Instant.now());
        Map<String, List<com.codewalnut.ats.dto.AutopilotDtos.Who>> by = new java.util.LinkedHashMap<>();
        steps.forEach(x -> by.computeIfAbsent(x.kind(), k -> new ArrayList<>())
                .add(new com.codewalnut.ats.dto.AutopilotDtos.Who(x.applicationId(), x.candidate(), ScoutWords.why(x))));
        return new com.codewalnut.ats.dto.AutopilotDtos.Preview(
                by.entrySet().stream().map(e -> new com.codewalnut.ats.dto.AutopilotDtos.Planned(e.getKey(), ScoutWords.plan(e.getKey()), e.getValue())).toList(),
                (int) steps.stream().filter(x -> ScoutPlan.EMAILS.contains(x.kind())).count(), ScoutPlan.EMAILS_A_DAY,
                OpeningDashboardService.PLACES.stream().map(p -> new com.codewalnut.ats.dto.AutopilotDtos.StepRule(p, HiringProcess.rule(p))).toList());
    }

    /** INT-61: what Scout did today in all openings where it runs the process. */
    @Transactional(readOnly = true)
    public List<com.codewalnut.ats.dto.AutopilotDtos.Doing> today(AppUser actor) {
        requireManage(actor);
        Set<UUID> run = settings.findByEnabledTrue().stream().filter(AutopilotSetting::isFixedProcess).map(AutopilotSetting::getJobId).collect(Collectors.toSet());
        if (run.isEmpty()) {
            return List.of();
        }
        List<AutopilotAction> did = actions.findByCreatedAtAfterAndStatus(java.time.LocalDate.now(AutopilotEngine.INDIA).atStartOfDay(AutopilotEngine.INDIA).toInstant(),
                AutopilotAction.DONE).stream().filter(a -> run.contains(a.getJobId()) && !Set.of("READ_EMAIL", "ASKED").contains(a.getKind())).toList();
        Map<UUID, String> names = names(did.stream().map(AutopilotAction::getApplicationId).collect(Collectors.toSet()));
        Map<String, List<String>> by = new java.util.LinkedHashMap<>();
        did.forEach(x -> by.computeIfAbsent(x.getKind(), k -> new ArrayList<>()).add(names.getOrDefault(x.getApplicationId(), "Candidate")));
        return by.entrySet().stream().map(e -> doing(e.getKey(), kindLabel(e.getKey()), e.getValue())).toList();
    }

    private static com.codewalnut.ats.dto.AutopilotDtos.Doing doing(String kind, String label, List<String> who) {
        return new com.codewalnut.ats.dto.AutopilotDtos.Doing(kind, label, who.size(), who.stream().limit(5).toList());
    }

    // ---- the Google account it sends from ----

    /** After Google's callback for "Connect the Autopilot's account": keep its refresh token (encrypted). */
    @Transactional
    public String saveConnection(AppUser actor, HttpServletRequest request, HttpServletResponse response) {
        requireManage(actor);
        OAuth2AuthorizedClientRepository repo = authorizedClients.getIfAvailable();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        OAuth2AuthorizedClient client = repo == null || auth == null ? null
                : repo.loadAuthorizedClient(GoogleAccess.REGISTRATION_ID, auth, request);
        if (client == null || client.getRefreshToken() == null) {
            return "no-refresh-token";
        }
        String email;
        try {
            email = google.emailOf(client.getAccessToken().getTokenValue());
        } catch (RuntimeException e) {
            email = null;
        }
        AutopilotAccount account = accounts.findFirstByOrderByConnectedAtDesc().orElseGet(() -> AutopilotAccount.builder().build());
        account.setEmail(email == null ? "unknown" : email);
        account.setRefreshToken(google.encrypt(client.getRefreshToken().getTokenValue()));
        account.setConnectedBy(actor.getEmail());
        account.setConnectedAt(Instant.now());
        account.setCanRead(client.getAccessToken().getScopes().contains(GoogleAccess.GMAIL_READ_SCOPE));
        account.setCanSeeMeets(client.getAccessToken().getScopes().contains(GoogleAccess.MEET_READ_SCOPE));
        accounts.save(account);
        // Don't leave the signed-in person sending as the Autopilot's account for the rest of their session.
        repo.removeAuthorizedClient(GoogleAccess.REGISTRATION_ID, auth, request, response);
        auditService.record(actor, com.codewalnut.ats.domain.AuditAction.AUTOPILOT_CHANGED, "AutopilotAccount", account.getId(),
                Map.of("account", account.getEmail()));
        return "connected";
    }

    @Transactional
    public void disconnect(AppUser actor) {
        requireManage(actor);
        accounts.findFirstByOrderByConnectedAtDesc().ifPresent(accounts::delete);
    }

    // ---- the plan ----

    /** One thing to do for one candidate. arg: a template, an invite id, a request id, a reason. */
    public record Step(UUID applicationId, String candidate, String kind, String refKey, String detail, UUID ref, List<Window> windows) {}

    public record Plan(AutopilotSetting setting, String jobTitle, List<Step> steps) {}

    /** What to do next for each candidate in the opening (nothing is done here). */
    @Transactional(readOnly = true)
    public Plan plan(UUID jobId, Instant now) {
        AutopilotSetting s = settings.findById(jobId).orElse(null);
        JobOpening job = jobRepository.findById(jobId).orElse(null);
        if (s == null || !s.isEnabled() || job == null || job.getStatus() != com.codewalnut.ats.domain.JobStatus.OPEN) {
            return new Plan(s, job == null ? "" : job.getTitle(), List.of());
        }
        if (s.isFixedProcess()) {
            return new Plan(s, job.getTitle(), scout.now(scout.steps(jobId, now), now));
        }
        List<Application> apps = applicationRepository.findByJobIdOrderByCandidateNameAsc(jobId).stream()
                .filter(a -> ACTIVE.contains(a.getStage().current())).toList();
        Set<UUID> ids = apps.stream().map(Application::getId).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return new Plan(s, job.getTitle(), List.of());
        }
        Map<UUID, Integer> fit = insightRepository.findByApplicationIdIn(ids).stream().filter(i -> i.getFitPercent() != null)
                .collect(Collectors.toMap(CandidateInsight::getApplicationId, CandidateInsight::getFitPercent, (a, b) -> a));
        Map<UUID, List<AssessmentInvite>> invites = inviteRepository.findByApplicationIdInOrderBySentAtDesc(ids).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW && i.getStatus() != AssessmentInvite.Status.CANCELLED)
                .collect(Collectors.groupingBy(i -> i.getApplication().getId()));
        List<UUID> submittedIds = invites.values().stream().flatMap(List::stream)
                .filter(i -> i.getStatus() == AssessmentInvite.Status.SUBMITTED).map(AssessmentInvite::getId).toList();
        Map<UUID, List<AiInterviewVerdict>> verdicts = submittedIds.isEmpty() ? Map.of()
                : verdictRepository.findByInviteIdInOrderByCreatedAtAsc(submittedIds).stream().collect(Collectors.groupingBy(AiInterviewVerdict::getInviteId));
        Map<UUID, List<TakeHome>> coding = takeHomeRepository.findByApplicationIdIn(ids).stream()
                .filter(h -> !TakeHome.CANCELLED.equals(h.getStatus())).collect(Collectors.groupingBy(TakeHome::getApplicationId));
        Map<UUID, List<InterviewRequest>> requests = requestRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(r -> ids.contains(r.getApplicationId()) && !InterviewRequest.CANCELLED.equals(r.getStatus()))
                .collect(Collectors.groupingBy(InterviewRequest::getApplicationId));
        Map<UUID, Call> calls = calls(ids, requests);
        // From here on only the interviews after the 15 min call matter (INT-52).
        requests.replaceAll((id, all) -> all.stream().filter(r -> r.getRound() != com.codewalnut.ats.domain.InterviewRound.SCREENING).toList());
        List<AutopilotAction> past = actions.findByApplicationIdIn(ids);
        Set<String> done = past.stream().filter(a -> !AutopilotAction.FAILED.equals(a.getStatus()) || a.getCreatedAt().isAfter(now.minus(Duration.ofHours(6))))
                .map(a -> a.getApplicationId() + "|" + a.getKind() + "|" + a.getRefKey()).collect(Collectors.toSet());
        Set<UUID> proposedReject = past.stream().filter(a -> "REJECT".equals(a.getKind()) && !AutopilotAction.DISMISSED.equals(a.getStatus()))
                .map(AutopilotAction::getApplicationId).collect(Collectors.toSet());
        Set<UUID> dismissedReject = past.stream().filter(a -> "REJECT".equals(a.getKind()) && AutopilotAction.DISMISSED.equals(a.getStatus()))
                .map(AutopilotAction::getApplicationId).collect(Collectors.toSet());

        Map<UUID, Map<com.codewalnut.ats.domain.HiringStep, com.codewalnut.ats.domain.StepMark>> marks = stepMarks.of(ids);

        List<Step> steps = new ArrayList<>();
        for (Application app : apps) {
            UUID id = app.getId();
            if (proposedReject.contains(id)) {
                continue;
            }
            String name = app.getCandidate().getName();
            List<AssessmentInvite> mine = invites.getOrDefault(id, List.of());
            AssessmentInvite chat = mine.stream().filter(i -> i.getAssessment().getFormat() == Assessment.Format.CALL).findFirst().orElse(null);
            AssessmentInvite ai = mine.stream().filter(i -> i.getAssessment().getFormat() != Assessment.Format.CALL).findFirst().orElse(null);
            Step step = next(s, app, name, fit.get(id), chat, calls.get(id), ai, verdicts, coding.getOrDefault(id, List.of()),
                    requests.getOrDefault(id, List.of()), now, !dismissedReject.contains(id), done, marks.getOrDefault(id, Map.of()));
            if (step != null && !done.contains(id + "|" + step.kind() + "|" + step.refKey())) {
                steps.add(step);
            }
        }
        return new Plan(s, job.getTitle(), steps);
    }

    /** INT-52: the 15 min call when a person makes it; accepted: null until every caller has answered. */
    private record Call(Boolean accepted) {}

    private Map<UUID, Call> calls(java.util.Collection<UUID> ids, Map<UUID, List<InterviewRequest>> requests) {
        Map<UUID, Call> out = new java.util.HashMap<>();
        requests.forEach((id, all) -> {
            if (all.stream().anyMatch(r -> r.getRound() == com.codewalnut.ats.domain.InterviewRound.SCREENING)) {
                out.put(id, new Call(null));
            }
        });
        interviewRepository.findByApplicationIdIn(ids).stream()
                .filter(i -> i.getRound() == com.codewalnut.ats.domain.InterviewRound.SCREENING
                        && i.getStatus() != com.codewalnut.ats.domain.InterviewStatus.CANCELLED)
                .sorted(Comparator.comparing(com.codewalnut.ats.domain.Interview::getStartAt)).forEach(i -> {
                    List<com.codewalnut.ats.domain.InterviewFeedback> given = feedbackRepository
                            .findByInterviewIdOrderBySubmittedAtAsc(i.getId()).stream()
                            .filter(f -> !f.isDraft() && f.getRecommendation() != null).toList();
                    out.put(i.getApplication().getId(), new Call(given.isEmpty() || !feedbackAsks.owing(i).isEmpty() ? null : hire(given)));
                });
        return out;
    }

    private Step next(AutopilotSetting s, Application app, String name, Integer fit, AssessmentInvite chat, Call call, AssessmentInvite ai,
            Map<UUID, List<AiInterviewVerdict>> verdicts, List<TakeHome> coding, List<InterviewRequest> requests, Instant now,
            boolean mayReject, Set<String> done, Map<com.codewalnut.ats.domain.HiringStep, com.codewalnut.ats.domain.StepMark> marks) {
        UUID id = app.getId();
        // PIPE-58: the hiring team's word on a step comes first. After "not passed", or once they run the last rounds, a person decides.
        if (marks.containsKey(com.codewalnut.ats.domain.HiringStep.IN_PERSON) || marks.containsKey(com.codewalnut.ats.domain.HiringStep.HR)
                || marks.values().stream().anyMatch(m -> !m.getStatus().opensNext())) {
            return null;
        }
        // ASMT-56: they handed in work by email, outside this flow: a person takes them on, not another automatic email.
        if (coding.stream().anyMatch(h -> h.isOutside() && !h.isUnanswered())) {
            return null;
        }
        boolean codingOver = marks.containsKey(com.codewalnut.ats.domain.HiringStep.CODING);
        boolean aiOver = codingOver || marks.containsKey(com.codewalnut.ats.domain.HiringStep.AI_INTERVIEW);
        boolean callOver = aiOver || marks.containsKey(com.codewalnut.ats.domain.HiringStep.CALL);
        // PIPE-46: after the personal interview: the evaluation sheet (and a soft rejection proposal if they all said no).
        InterviewRequest booked = requests.stream().filter(x -> InterviewRequest.SCHEDULED.equals(x.getStatus()) && x.getInterviewId() != null)
                .max(Comparator.comparing(InterviewRequest::getCreatedAt)).orElse(null);
        if (booked != null) {
            return afterInterview(s, app, name, booked, now, mayReject, done);
        }
        if (app.getStage().current() == Stage.INTERVIEWED) {
            return null;
        }
        // PIPE-51: one reminder while the link is open, one real second chance after a missed deadline, then close the loop.
        for (AssessmentInvite open : java.util.stream.Stream.of(aiOver ? null : ai, callOver ? null : chat).filter(java.util.Objects::nonNull).toList()) {
            boolean taken = open.getStatus() == AssessmentInvite.Status.SUBMITTED;
            if (taken || open.getDueAt() == null) {
                continue;
            }
            boolean isChat = open.getAssessment().getFormat() == Assessment.Format.CALL;
            boolean secondChanceGiven = done.contains(id + "|SECOND_CHANCE|" + open.getId());
            if (open.getDueAt().isAfter(now)) {
                // Link still active: at most one reminder per link (a person's reminder counts), never at the weekend.
                boolean reminded = open.getReminderCount() > 0 || done.contains(id + "|REMIND|" + open.getId() + ":due")
                        || done.contains(id + "|REMIND|" + open.getId() + ":early");
                boolean dueSoon = open.getDueAt().isBefore(now.plus(Duration.ofHours(24)));
                boolean quiet = s.getRemindAfterDays() > 0 && open.getStatus() == AssessmentInvite.Status.SENT && open.getSentAt() != null
                        && open.getSentAt().isBefore(now.minus(Duration.ofDays(s.getRemindAfterDays())));
                if (!reminded && !weekend(now) && (dueSoon || quiet)) {
                    return new Step(id, name, "REMIND", open.getId() + ":due",
                            "Reminded: " + label(open) + (dueSoon ? " due within a day" : " not started yet"), open.getId(), null);
                }
                return null;
            }
            if (open.getStatus() == AssessmentInvite.Status.STARTED) {
                // Started but not finished: likely access or format trouble. A person offers the live alternative.
                return flag(id, name, open, "started the " + label(open) + " but didn't finish — offer a fresh link or a short live exercise");
            }
            boolean fitOk = s.getResumeMin() == 0 || (fit != null && fit >= s.getResumeMin());
            if (!secondChanceGiven) {
                if (!fitOk) {
                    return flag(id, name, open, "missed the " + label(open) + "; below the résumé bar, so no automatic second chance");
                }
                if (weekend(now)) {
                    return null;
                }
                return new Step(id, name, "SECOND_CHANCE", open.getId().toString(),
                        "Second chance: " + label(open) + " link open for 2 more days" + (isChat ? "" : ", or a short live exercise on reply"),
                        open.getId(), null);
            }
            if (open.getDueAt().isBefore(now.minus(Duration.ofDays(1)))) {
                if (isChat) {
                    // A Coffee Chat timeout alone is never a reason to reject.
                    return flag(id, name, open, "didn't take the Coffee Chat after a second chance — a person decides the next step");
                }
                return reject(s, id, name, mayReject, NOT_COMPLETED + " (" + label(open) + ", after a second chance)");
            }
            return null;
        }
        boolean fitOk = s.getResumeMin() == 0 || (fit != null && fit >= s.getResumeMin());
        boolean screened;
        if (callOver) {
            screened = true;
        } else if (call != null) {
            // A person makes the call instead of the AI, so nothing is sent for it; their answer decides.
            if (call.accepted() == null) {
                return null;
            }
            if (!call.accepted()) {
                return reject(s, id, name, mayReject, "not accepted after the 15 min call");
            }
            screened = true;
        } else if (s.isCoffeeChat()) {
            if (chat == null) {
                if (ai == null && fitOk) {
                    return new Step(id, name, "SEND_COFFEE_CHAT", "chat",
                            "Sent the AI Coffee Chat" + (fit == null ? "" : " (résumé match " + fit + "%)"), null, null);
                }
                if (ai == null) {
                    return null;
                }
                screened = true;
            } else {
                if (chat.getStatus() != AssessmentInvite.Status.SUBMITTED || chat.getEvaluation() != AssessmentInvite.Evaluation.DONE
                        || chat.getAiScore() == null) {
                    return null;
                }
                if (chat.getAiScore() < s.getRejectBelow()) {
                    return reject(s, id, name, mayReject, "Coffee Chat score " + chat.getAiScore());
                }
                screened = chat.getAiScore() >= s.getChatMin();
                if (!screened) {
                    return null; // between the bars: a person decides
                }
            }
        } else {
            screened = fitOk;
        }
        boolean passed;
        if (aiOver) {
            passed = true;
        } else if (s.isAiInterview()) {
            if (ai == null) {
                return screened ? new Step(id, name, "SEND_AI_INTERVIEW", "ai", "Sent the AI Tech Interview", null, null) : null;
            }
            if (ai.getStatus() != AssessmentInvite.Status.SUBMITTED || ai.getEvaluation() != AssessmentInvite.Evaluation.DONE || ai.getAiScore() == null) {
                return null;
            }
            List<AiInterviewVerdict> v = verdicts.getOrDefault(ai.getId(), List.of());
            boolean select = v.stream().anyMatch(x -> x.getDecision() == AiInterviewVerdict.Decision.SELECT);
            boolean rejectV = v.stream().anyMatch(x -> x.getDecision() == AiInterviewVerdict.Decision.REJECT);
            if (rejectV && !select) {
                return reject(s, id, name, mayReject, "reviewer said don't progress");
            }
            if (ai.getAiScore() < s.getRejectBelow() && !select) {
                return reject(s, id, name, mayReject, "AI interview score " + ai.getAiScore());
            }
            // PIPE-45: nobody has reviewed it and nobody is assigned: give it to one of the chosen reviewers.
            if (s.isNeedReviewer() && v.isEmpty() && ai.getAssignedReviewerEmail() == null && !split(s.getReviewers()).isEmpty()) {
                return new Step(id, name, "ASSIGN_REVIEW", ai.getId().toString(), "Asked a reviewer to review the AI interview", ai.getId(), null);
            }
            passed = s.isNeedReviewer() ? select : ai.getAiScore() >= s.getInterviewMin() || select;
        } else {
            passed = screened;
        }
        if (!passed) {
            return null;
        }
        if (s.getCodingTemplate() != null && !codingOver) {
            TakeHome h = TakeHome.current(coding);
            if (h == null) {
                return new Step(id, name, "SEND_CODING", "coding", "Sent the coding assignment", null, null);
            }
            if (!TakeHome.REVIEWED.equals(h.getStatus())) {
                if (h.getSubmittedAt() == null && h.getDueAt().isBefore(now.minus(Duration.ofDays(2)))) {
                    return reject(s, id, name, mayReject, "didn't hand in the coding assignment");
                }
                return null;
            }
            if ("NO_HIRE".equals(h.getVerdict())) {
                return reject(s, id, name, mayReject, "coding assignment review: rejected");
            }
            if (!"HIRE".equals(h.getVerdict())) {
                return null; // Maybe: a person decides
            }
        }
        InterviewRequest r = requests.stream().max(Comparator.comparing(InterviewRequest::getCreatedAt)).orElse(null);
        if (r == null) {
            // INT-47: nobody interviews blind. A coding step that is on has been reviewed by now; the résumé must be there too.
            if (!packs.hasResume(app)) {
                return new Step(id, name, "FLAG", "resume:flag", "Needs a person: ready for the interview, but there's no résumé on file. "
                        + "Add it and the interview is arranged", null, null);
            }
            return new Step(id, name, "REQUEST_INTERVIEW", "interview", "Asked for interview times and sent the profile to the interviewers", null, null);
        }
        if (InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus())) {
            return new Step(id, name, "SCHEDULE_INTERVIEW", r.getId().toString(), "Booked the personal interview on Google Meet", r.getId(),
                    windows(r));
        }
        return null;
    }

    /** Feedback is in (everyone on the panel, or a day after the interview): send the sheet; all "no": propose rejecting. */
    private Step afterInterview(AutopilotSetting s, Application app, String name, InterviewRequest booked, Instant now, boolean mayReject,
            Set<String> done) {
        com.codewalnut.ats.domain.Interview interview = interviewRepository.findById(booked.getInterviewId()).orElse(null);
        if (interview == null || interview.getEndAt() == null || interview.getEndAt().isAfter(now)) {
            return null;
        }
        // INT-41: ask the interviewers who haven't answered: once it's over, and once more a day later. Never about old ones.
        boolean dayLater = interview.getEndAt().isBefore(now.minus(Duration.ofHours(24)));
        String ask = interview.getId() + (dayLater ? ":again" : ":ended");
        if (interview.getStatus() != com.codewalnut.ats.domain.InterviewStatus.CANCELLED
                && interview.getEndAt().isAfter(now.minus(Duration.ofDays(3)))
                && !done.contains(app.getId() + "|ASK_FEEDBACK|" + ask) && !feedbackAsks.owing(interview).isEmpty()) {
            return new Step(app.getId(), name, "ASK_FEEDBACK", ask, "Asked the interviewers for their feedback", interview.getId(), null);
        }
        List<com.codewalnut.ats.domain.InterviewFeedback> given = feedbackRepository.findByInterviewIdOrderBySubmittedAtAsc(interview.getId())
                .stream().filter(f -> !f.isDraft() && f.getRecommendation() != null).toList();
        int panel = split(interview.getInterviewerEmails()).size();
        // In an in person or HR round only the interviewers count, not a scheduler who is on the invite.
        boolean everyone = given.size() >= panel || (interview.getRound() != null && feedbackAsks.owing(interview).isEmpty());
        if (given.isEmpty() || (!everyone && !dayLater)) {
            return null;
        }
        String key = interview.getId().toString();
        if (!actions.findByApplicationIdIn(List.of(app.getId())).stream()
                .anyMatch(a -> "SEND_EVALUATION".equals(a.getKind()) && key.equals(a.getRefKey()) && !AutopilotAction.FAILED.equals(a.getStatus()))) {
            return new Step(app.getId(), name, "SEND_EVALUATION", key, "Sent the evaluation sheet", interview.getId(), null);
        }
        boolean allNo = given.stream().allMatch(f -> f.getRecommendation() == com.codewalnut.ats.domain.InterviewFeedback.Recommendation.NO
                || f.getRecommendation() == com.codewalnut.ats.domain.InterviewFeedback.Recommendation.STRONG_NO);
        return allNo ? reject(s, app.getId(), name, mayReject, "the interviewers recommended not hiring") : null;
    }

    /** PIPE-46: hire when nobody said no and at least one said yes. */
    static boolean hire(List<com.codewalnut.ats.domain.InterviewFeedback> given) {
        return !given.isEmpty() && given.stream().noneMatch(f -> f.getRecommendation() == com.codewalnut.ats.domain.InterviewFeedback.Recommendation.NO
                || f.getRecommendation() == com.codewalnut.ats.domain.InterviewFeedback.Recommendation.STRONG_NO);
    }

    public record Sheet(String subject, String body, boolean hire) {}

    /** PIPE-46: one candidate's evaluation sheet: every stage's result, the reviewers' and interviewers' words, links. */
    @Transactional(readOnly = true)
    public Sheet sheet(UUID applicationId, UUID interviewId, String base) {
        Application app = applicationRepository.findById(applicationId).orElseThrow();
        JobOpening job = app.getJob();
        StringBuilder b = new StringBuilder();
        b.append("EVALUATION SHEET\n").append(app.getCandidate().getName()).append(" — ").append(job.getTitle()).append("\n");
        if (app.getCandidate().getEmail() != null) {
            b.append(app.getCandidate().getEmail());
        }
        if (app.getCandidate().getPhone() != null) {
            b.append(" · ").append(app.getCandidate().getPhone());
        }
        b.append("\n\n");
        insightRepository.findByApplicationId(applicationId).ifPresent(i -> {
            b.append("1. Résumé match: ").append(i.getFitPercent() == null ? "not scored" : i.getFitPercent() + "%");
            if (i.getHeadline() != null) {
                b.append(" — ").append(i.getHeadline());
            }
            b.append("\n");
        });
        List<AssessmentInvite> invites = inviteRepository.findByApplicationIdOrderBySentAtDesc(applicationId).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW && i.getStatus() == AssessmentInvite.Status.SUBMITTED)
                .toList();
        for (AssessmentInvite i : invites) {
            boolean chat = i.getAssessment().getFormat() == Assessment.Format.CALL;
            b.append(chat ? "2. AI Coffee Chat (15-minute intro): " : "3. AI interview: ").append(i.getAiScore() == null ? "not scored" : i.getAiScore() + "/100");
            String summary = summary(i.getEvaluationJson());
            if (summary != null) {
                b.append("\n   ").append(summary);
            }
            for (AiInterviewVerdict v : verdictRepository.findByInviteIdOrderByCreatedAtAsc(i.getId())) {
                b.append("\n   Reviewer ").append(v.getReviewerName() == null ? v.getReviewerEmail() : v.getReviewerName()).append(": ")
                        .append(v.getDecision().label());
                if (StringUtils.hasText(v.getFeedback())) {
                    b.append(" — ").append(v.getFeedback().strip());
                }
            }
            b.append("\n   ").append(base).append("ai-reviews/").append(i.getId()).append("\n");
        }
        takeHomeRepository.findByApplicationIdIn(List.of(applicationId)).stream().filter(h -> TakeHome.REVIEWED.equals(h.getStatus()))
                .max(Comparator.comparing(TakeHome::getSentAt)).ifPresent(h -> {
                    b.append("4. Coding assignment (").append(com.codewalnut.ats.bank.TakeHomeTemplates.of(h.getTemplate()).title()).append("): ")
                            .append(h.getVerdict() == null ? "reviewed" : h.verdictLabel());
                    if (h.getReviewNotes() != null) {
                        b.append(" — ").append(h.getReviewNotes());
                    }
                    if (h.getPrUrl() != null) {
                        b.append("\n   Pull request: ").append(h.getPrUrl());
                    }
                    b.append("\n");
                });
        com.codewalnut.ats.domain.Interview interview = interviewId == null ? null : interviewRepository.findById(interviewId).orElse(null);
        List<com.codewalnut.ats.domain.InterviewFeedback> given = interview == null ? List.of()
                : feedbackRepository.findByInterviewIdOrderBySubmittedAtAsc(interviewId).stream()
                        .filter(f -> !f.isDraft() && f.getRecommendation() != null).toList();
        boolean hire = hire(given);
        b.append("5. Personal interview");
        if (interview != null && interview.getStartAt() != null) {
            b.append(" (").append(interview.getStartAt().atZone(java.time.ZoneId.of("Asia/Kolkata")).toLocalDate()).append(")");
        }
        b.append(":\n");
        for (com.codewalnut.ats.domain.InterviewFeedback f : given) {
            b.append("   ").append(f.getAuthorName() == null ? f.getAuthorEmail() : f.getAuthorName()).append(": ")
                    .append(f.getRecommendation().label());
            if (StringUtils.hasText(f.getDecisionReason())) {
                b.append("\n     Reason: ").append(f.getDecisionReason().strip());
            }
            if (StringUtils.hasText(f.getStrengths())) {
                b.append("\n     Strengths: ").append(f.getStrengths().strip());
            }
            if (StringUtils.hasText(f.getConcerns())) {
                b.append("\n     Concerns: ").append(f.getConcerns().strip());
            }
            b.append("\n");
        }
        if (given.isEmpty()) {
            b.append("   No interview feedback in Grove yet.\n");
        }
        // PIPE-52: team notes carry feedback that arrived outside Grove (emails, Meet / Fathom recaps).
        List<com.codewalnut.ats.domain.ApplicationEvent> notes = eventRepository.findByApplicationIdOrderByCreatedAtDesc(applicationId).stream()
                .filter(e -> e.getType() == com.codewalnut.ats.domain.ApplicationEventType.NOTE && StringUtils.hasText(e.getNote()))
                .limit(8).toList();
        if (!notes.isEmpty()) {
            b.append("\n6. Team notes (newest first):\n");
            notes.forEach(n -> b.append("   ").append(n.getCreatedAt().atZone(java.time.ZoneId.of("Asia/Kolkata")).toLocalDate())
                    .append(" · ").append(n.getActorEmail() == null ? "" : n.getActorEmail()).append(": ")
                    .append(n.getNote().strip().replace("\n", "\n     ")).append("\n"));
        }
        b.append("\nOutcome: ").append(given.isEmpty() ? "no interview recommendation recorded in Grove yet."
                : hire ? "the interviewers recommend HIRING. Please take it forward (final conversation and offer)."
                : "the interviewers did not recommend hiring.");
        b.append("\n\nCandidate in Grove: ").append(base).append("jobs/").append(job.getId()).append("\n");
        String subject = (hire ? "✅ Recommended to hire: " : "Evaluation: ") + app.getCandidate().getName() + " — " + job.getTitle();
        return new Sheet(subject, b.toString(), hire);
    }

    /** PIPE-52: the sheet for one candidate on demand (e.g. at Shortlisted), using their latest personal interview. */
    @Transactional(readOnly = true)
    public Sheet sheetFor(AppUser actor, UUID applicationId, String base) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        applicationRepository.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found"));
        // The 15 min call is not the interview the sheet is about (INT-52).
        List<com.codewalnut.ats.domain.Interview> personal = interviewRepository.findByApplicationIdOrderByStartAtDesc(applicationId).stream()
                .filter(i -> i.getRound() != com.codewalnut.ats.domain.InterviewRound.SCREENING).toList();
        UUID interviewId = personal.stream()
                .filter(i -> !feedbackRepository.findByInterviewIdOrderBySubmittedAtAsc(i.getId()).isEmpty())
                .findFirst().or(() -> personal.stream().findFirst()).map(com.codewalnut.ats.domain.Interview::getId).orElse(null);
        return sheet(applicationId, interviewId, base);
    }

    /** Who the sheet usually goes to for this opening: the Autopilot's evaluation and hire lists, else you. */
    @Transactional(readOnly = true)
    public List<String> sheetRecipients(AppUser actor, UUID applicationId) {
        Application app = applicationRepository.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found"));
        java.util.LinkedHashSet<String> to = new java.util.LinkedHashSet<>();
        settings.findById(app.getJob().getId()).ifPresent(s -> {
            to.addAll(split(s.getEvaluationTo()));
            to.addAll(split(s.getHireTo()));
        });
        if (to.isEmpty()) {
            to.add(actor.getEmail());
        }
        return List.copyOf(to);
    }

    private String summary(String evaluationJson) {
        if (evaluationJson == null) {
            return null;
        }
        try {
            // Stored as {usesAi, model, review: {summary, …}} (InterviewReviews.Stored).
            com.fasterxml.jackson.databind.JsonNode n = objectMapper.readTree(evaluationJson).path("review").path("summary");
            return n.isMissingNode() || n.isNull() || n.asText().isBlank() ? null : n.asText();
        } catch (Exception e) {
            return null;
        }
    }

    /** PIPE-51: the reason (and closing email) for someone who didn't complete a step: not a technical failure. */
    static final String NOT_COMPLETED = "Assessment not completed";

    /** PIPE-51: no candidate reminders or second chances at the weekend (ATS_AUTOPILOT_QUIET_WEEKENDS, default on). */
    @org.springframework.beans.factory.annotation.Value("${ats.autopilot.quiet-weekends:true}")
    private boolean quietWeekends = true;

    /** Saturday or Sunday in India, when quiet weekends are on. */
    boolean weekend(Instant now) {
        if (!quietWeekends) {
            return false;
        }
        java.time.DayOfWeek d = now.atZone(java.time.ZoneId.of("Asia/Kolkata")).getDayOfWeek();
        return d == java.time.DayOfWeek.SATURDAY || d == java.time.DayOfWeek.SUNDAY;
    }

    /** Logged once for a person to look at; the Autopilot does nothing else for this candidate on its own. */
    private static Step flag(UUID id, String name, AssessmentInvite open, String why) {
        return new Step(id, name, "FLAG", open.getId() + ":flag", "Needs a person: " + why, open.getId(), null);
    }

    private Step reject(AutopilotSetting s, UUID id, String name, boolean mayReject, String reason) {
        if (!s.isRejectEnabled() || !mayReject) {
            return null;
        }
        return new Step(id, name, "REJECT", "reject", reason, null, null);
    }

    private static String label(AssessmentInvite i) {
        return i.getAssessment().getFormat() == Assessment.Format.CALL ? "AI Coffee Chat" : "AI interview";
    }

    private List<Window> windows(InterviewRequest r) {
        if (r.getWindowsJson() == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(r.getWindowsJson(), new TypeReference<List<Window>>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    // ---- the log ----

    @Transactional
    public AutopilotAction record(UUID jobId, Step step, String status, String detail) {
        return actions.save(AutopilotAction.builder().jobId(jobId).applicationId(step.applicationId()).kind(step.kind())
                .refKey(step.refKey()).status(status).detail(detail).createdAt(Instant.now())
                .doneAt(AutopilotAction.DONE.equals(status) ? Instant.now() : null).build());
    }

    @Transactional
    public void markDigested(UUID jobId, Instant at) {
        settings.findById(jobId).ifPresent(s -> {
            s.setLastDigestAt(at);
            settings.save(s);
        });
    }

    @Transactional(readOnly = true)
    public List<Action> since(UUID jobId, Instant after) {
        List<AutopilotAction> rows = actions.findByJobIdAndCreatedAtAfterOrderByCreatedAtAsc(jobId, after);
        Map<UUID, String> names = names(rows.stream().map(AutopilotAction::getApplicationId).collect(Collectors.toSet()));
        return rows.stream().map(a -> action(a, names)).toList();
    }

    /** A proposed rejection, for approving or dismissing. */
    @Transactional(readOnly = true)
    public AutopilotAction proposal(AppUser actor, UUID actionId) {
        requireManage(actor);
        AutopilotAction a = actions.findById(actionId).orElseThrow(() -> new NotFoundException("Not found"));
        if (!AutopilotAction.PROPOSED.equals(a.getStatus())) {
            throw new IllegalArgumentException("This has already been decided");
        }
        return a;
    }

    @Transactional
    public void close(UUID actionId, String status, String detail) {
        actions.findById(actionId).ifPresent(a -> {
            a.setStatus(status);
            if (detail != null) {
                a.setDetail(detail);
            }
            a.setDoneAt(Instant.now());
            actions.save(a);
        });
    }

    @Transactional(readOnly = true)
    public List<UUID> proposals(UUID jobId) {
        return actions.findByJobIdAndStatus(jobId, AutopilotAction.PROPOSED).stream().map(AutopilotAction::getId).toList();
    }

    /** The opening's enabled settings (current company). */
    @Transactional(readOnly = true)
    public List<UUID> enabledJobs() {
        return settings.findByEnabledTrue().stream().map(AutopilotSetting::getJobId).toList();
    }

    private Map<UUID, String> names(Set<UUID> appIds) {
        if (appIds.isEmpty()) {
            return Map.of();
        }
        return applicationRepository.findAllById(appIds).stream()
                .collect(Collectors.toMap(Application::getId, a -> a.getCandidate().getName(), (a, b) -> a));
    }

    private static Action action(AutopilotAction a, Map<UUID, String> names) {
        return new Action(a.getId(), a.getApplicationId(), names.getOrDefault(a.getApplicationId(), "Candidate"), a.getKind(),
                kindLabel(a.getKind()), a.getStatus(), a.getDetail(), a.getCreatedAt());
    }

    static String kindLabel(String kind) {
        return switch (kind) {
            case "SEND_COFFEE_CHAT" -> "☕ Coffee Chat sent";
            case "SEND_AI_INTERVIEW" -> "🧠 AI interview sent";
            case "SEND_CODING" -> "💻 Coding assignment sent";
            case "REQUEST_INTERVIEW" -> "🤝 Interview times asked";
            case "SCHEDULE_INTERVIEW" -> "📅 Interview booked";
            case "REMIND" -> "⏰ Reminder";
            case "SECOND_CHANCE" -> "🔁 Second chance";
            case "FLAG" -> "👀 Needs a person";
            case "ASSIGN_REVIEW" -> "👀 Review assigned";
            case "ASK_FEEDBACK" -> "📝 Feedback asked";
            case "SEND_EVALUATION" -> "📋 Evaluation sheet sent";
            case "REJECT" -> "✉️ Soft rejection";
            case ScoutPlan.ASK_RESUME -> "📄 Résumé asked";
            case ScoutPlan.MAKE_RESUME -> "📄 ATS Generated résumé made";
            case ScoutPlan.REMIND_CODING -> "⏰ Coding reminder";
            case ScoutPlan.REOPEN -> "⏰ Reminder, tests open again";
            case ScoutPlan.ASK_ACCESS -> "🔓 Asked to open up the code";
            case ScoutPlan.REVIEW_CODE -> "🔎 Code sent for scoring";
            case ScoutPlan.ASK_FOR_CALL -> "📞 Call times asked";
            case ScoutPlan.BOOK_CALL -> "📅 15 min call booked";
            case ScoutPlan.HOLD -> "🌱 Moved to the talent pool";
            case ScoutPlan.BACK -> "↩️ Back in the process";
            default -> kind;
        };
    }

    static List<String> split(String csv) {
        return csv == null || csv.isBlank() ? List.of()
                : Arrays.stream(csv.split(",")).map(String::strip).filter(x -> !x.isEmpty()).toList();
    }

    private static String join(List<String> list) {
        if (list == null) {
            return null;
        }
        List<String> clean = new ArrayList<>(new java.util.LinkedHashSet<>(list.stream().filter(StringUtils::hasText).map(String::strip).toList()));
        return clean.isEmpty() ? null : String.join(",", clean);
    }

}
