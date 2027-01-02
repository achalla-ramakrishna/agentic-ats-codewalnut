package com.codewalnut.ats.service;

import com.codewalnut.ats.client.AutopilotGoogle;
import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.GoogleAccess;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AutopilotAction;
import com.codewalnut.ats.domain.AutopilotSetting;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.dto.AutopilotDtos.Action;
import com.codewalnut.ats.dto.AutopilotDtos.RunResult;
import com.codewalnut.ats.dto.InterviewRequestDtos.CreateRequest;
import com.codewalnut.ats.dto.InterviewRequestDtos.Window;
import com.codewalnut.ats.dto.TakeHomeDtos.SendRequest;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.CompanyContext;
import com.codewalnut.ats.security.Members;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * PIPE-43: carries out the Autopilot's plan for each opening it's on: sends the Coffee Chat, the AI interview and the
 * coding assignment, asks for interview times and books the Meet in a free slot, reminds, and sends soft rejections
 * (or proposes them for approval), then emails a short digest. Runs every 30 minutes and on "Run now", acting as the
 * person who turned it on, with email and calendar from the connected Autopilot account.
 */
@Slf4j
@Service
public class AutopilotEngine {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int MAX_PER_RUN = 40;
    /** Most of these only put somebody on hold; the emails have their own limit (INT-61). */
    private static final int MAX_BY_SCOUT = 300;

    private final AutopilotService autopilot;
    private final AutopilotGoogle google;
    private final MailClient mailClient;
    private final AppUserRepository userRepository;
    private final ApplicationRepository applicationRepository;
    private final Members members;
    private final AccessPolicy accessPolicy;
    private final AiTechInterviewService techInterviews;
    private final AssessmentInviteService inviteService;
    private final TakeHomeService takeHomes;
    private final InterviewRequestService interviewRequests;
    private final TrackerService trackerService;
    private final InterviewerService interviewerService;
    private final ReviewAssignmentService reviewAssignments;
    private final FeedbackAskService feedbackAsks;
    private final MessageService messages;
    private final CodeReviewService codeReviews;
    private final ProfileResumeService profileResumes;
    private final TestsAgain testsAgain;
    private final String publicUrl;

    public AutopilotEngine(AutopilotService autopilot, AutopilotGoogle google, MailClient mailClient, AppUserRepository userRepository,
            ApplicationRepository applicationRepository, Members members, AccessPolicy accessPolicy, AiTechInterviewService techInterviews,
            AssessmentInviteService inviteService, TakeHomeService takeHomes, InterviewRequestService interviewRequests,
            TrackerService trackerService, InterviewerService interviewerService, ReviewAssignmentService reviewAssignments,
            FeedbackAskService feedbackAsks, MessageService messages, CodeReviewService codeReviews,
            ProfileResumeService profileResumes, TestsAgain testsAgain, @Value("${ats.public-url:}") String publicUrl) {
        this.autopilot = autopilot;
        this.google = google;
        this.mailClient = mailClient;
        this.userRepository = userRepository;
        this.applicationRepository = applicationRepository;
        this.members = members;
        this.accessPolicy = accessPolicy;
        this.techInterviews = techInterviews;
        this.inviteService = inviteService;
        this.takeHomes = takeHomes;
        this.interviewRequests = interviewRequests;
        this.trackerService = trackerService;
        this.interviewerService = interviewerService;
        this.reviewAssignments = reviewAssignments;
        this.feedbackAsks = feedbackAsks;
        this.messages = messages;
        this.codeReviews = codeReviews;
        this.profileResumes = profileResumes;
        this.testsAgain = testsAgain;
        this.publicUrl = publicUrl;
    }

    /** The app's address for links in emails, when running outside a request. */
    String baseUrl(String fromRequest) {
        return address(fromRequest, publicUrl);
    }

    static String address(String fromRequest, String publicUrl) {
        if (fromRequest != null) {
            return fromRequest;
        }
        String u = publicUrl == null ? "" : publicUrl.strip();
        if (u.isEmpty()) {
            return "/";
        }
        if (!u.startsWith("http")) {
            u = "https://" + u;
        }
        return u.endsWith("/") ? u : u + "/";
    }

    /** Runs work with Gmail and Calendar as the connected Autopilot account (or the dev stand-ins). */
    <T> T asAccount(Supplier<T> work) {
        return google.acting(mailClient, work);
    }

    private AppUser owner(AutopilotSetting s) {
        AppUser u = userRepository.findByEmail(s.getOwnerEmail()).map(members::withRoles).orElse(null);
        if (u == null || !u.isActive() || !accessPolicy.has(u, Capability.MANAGE_JOBS)) {
            throw new IllegalStateException(s.getOwnerEmail() + " can no longer manage openings; turn the Autopilot on again as someone who can");
        }
        return u;
    }

    /** One opening: work out the plan and carry it out. Run as the opening's company. */
    public RunResult run(UUID jobId, String requestBase) {
        Instant now = Instant.now();
        AutopilotService.Plan plan = autopilot.plan(jobId, now);
        if (plan.setting() == null || !plan.setting().isEnabled()) {
            return new RunResult(0, 0, 0, "The Autopilot is off for this opening.");
        }
        AppUser owner = owner(plan.setting());
        String base = baseUrl(requestBase);
        int done = 0;
        int proposed = 0;
        int failed = 0;
        try {
            List<AutopilotService.Step> steps = plan.steps().stream().limit(plan.setting().isFixedProcess() ? MAX_BY_SCOUT : MAX_PER_RUN).toList();
            for (AutopilotService.Step step : steps) {
                String status;
                String detail = step.detail();
                try {
                    if ("REJECT".equals(step.kind()) && plan.setting().isRejectAsk()) {
                        autopilot.record(jobId, step, AutopilotAction.PROPOSED, "Proposed: " + step.detail());
                        proposed++;
                        continue;
                    }
                    detail = asAccount(() -> act(plan, owner, step, base));
                    status = AutopilotAction.DONE;
                    done++;
                } catch (CalendarNotConnectedException e) {
                    return new RunResult(done, proposed, failed + 1,
                            "Connect the Autopilot's Google account first: it sends the emails and Meet invites.");
                } catch (RuntimeException e) {
                    status = AutopilotAction.FAILED;
                    detail = step.detail() + ": couldn't, " + e.getMessage();
                    failed++;
                    log.warn("Autopilot step {} for {} failed: {}", step.kind(), step.applicationId(), e.getMessage());
                }
                autopilot.record(jobId, step, status, detail);
            }
        } finally {
            digest(plan, owner, base, now);
        }
        String message = done + proposed + failed == 0 ? "Nothing to do right now: everyone is waiting on a candidate or a reviewer."
                : "Done " + done + (proposed > 0 ? ", " + proposed + " rejection" + (proposed == 1 ? "" : "s") + " waiting for your approval" : "")
                        + (failed > 0 ? ", " + failed + " couldn't be done (see the log)" : "") + ".";
        return new RunResult(done, proposed, failed, message);
    }

    private String act(AutopilotService.Plan plan, AppUser owner, AutopilotService.Step step, String base) {
        AutopilotSetting s = plan.setting();
        List<UUID> one = List.of(step.applicationId());
        return switch (step.kind()) {
            case "SEND_COFFEE_CHAT" -> {
                var r = techInterviews.sendCoffeeChats(owner, one, 3, true, base);
                if (r.sent().isEmpty()) {
                    throw new IllegalStateException(String.join("; ", r.skipped()));
                }
                yield step.detail();
            }
            case "SEND_AI_INTERVIEW" -> {
                var r = techInterviews.send(owner, one, 3, true, base);
                if (r.sent().isEmpty()) {
                    throw new IllegalStateException(String.join("; ", r.skipped()));
                }
                yield step.detail();
            }
            case "SEND_CODING" -> {
                String template = s.isFixedProcess() ? "GREENFIELD" : s.getCodingTemplate();
                var r = takeHomes.send(owner, new SendRequest(one, template, s.isFixedProcess() ? "main" : s.getCodingRevision(),
                        com.codewalnut.ats.bank.TakeHomeTemplates.of(template).defaultHours(), s.isFixedProcess() ? ScoutPlan.DAYS : 5,
                        s.isFixedProcess() ? null : s.getCodingReviewer(), null, true), base);
                if (r.sent() == 0) {
                    throw new IllegalStateException(r.message());
                }
                yield step.detail();
            }
            case "REQUEST_INTERVIEW" -> {
                List<String> panel = panel(s, step.applicationId());
                if (panel.isEmpty()) {
                    throw new IllegalStateException("no interviewer is set for this candidate's skills (add a row or a fallback interviewer)");
                }
                var r = interviewRequests.create(owner, new CreateRequest(one, panel,
                        s.getSchedulerEmail(), s.getInterviewMinutes(), "Personal interview: " + step.candidate() + " for " + plan.jobTitle(),
                        "The Autopilot selected this candidate for a personal interview. They're giving their free times; Grove will book "
                                + "the Google Meet in a slot you're free.", com.codewalnut.ats.domain.InterviewRound.IN_PERSON), base);
                if (r.created() == 0) {
                    throw new IllegalStateException(r.message());
                }
                yield step.detail() + " (" + String.join(", ", panel) + ")";
            }
            case "SCHEDULE_INTERVIEW" -> {
                LocalDateTime start = slot(s, step.windows());
                if (start == null) {
                    throw new IllegalStateException("no free slot in the candidate's times; pick one under Interviews");
                }
                String notice = interviewRequests.schedule(owner, step.ref(), start, base).notice();
                yield step.detail() + " for " + start.toLocalDate() + " " + start.toLocalTime() + " (India time)"
                        + (notice == null ? "" : ". " + notice);
            }
            case "ASSIGN_REVIEW" -> {
                String reviewer = reviewer(owner, s, step.applicationId());
                reviewAssignments.assign(owner, new com.codewalnut.ats.dto.AiReviewDtos.AssignRequest(reviewer, List.of(step.ref()), null, null, true),
                        base);
                yield "Asked " + reviewer + " to review the AI interview";
            }
            case "ASK_FEEDBACK" -> {
                var r = feedbackAsks.ask(owner, step.ref(), base);
                if (r.asked().isEmpty()) {
                    throw new IllegalStateException(r.message());
                }
                yield r.message();
            }
            case "SEND_EVALUATION" -> {
                AutopilotService.Sheet sheet = autopilot.sheet(step.applicationId(), step.ref(), base);
                java.util.LinkedHashSet<String> to = new java.util.LinkedHashSet<>(AutopilotService.split(s.getEvaluationTo()));
                if (to.isEmpty()) {
                    to.add(owner.getEmail());
                }
                if (sheet.hire()) {
                    to.addAll(AutopilotService.split(s.getHireTo()));
                }
                for (String email : to) {
                    mailClient.send(new MailClient.Email(email, sheet.subject(), sheet.body()));
                }
                yield (sheet.hire() ? "Recommended to hire: evaluation sheet sent to " : "Evaluation sheet sent to ") + String.join(", ", to);
            }
            case "REMIND" -> {
                inviteService.remind(owner, step.ref(), new com.codewalnut.ats.dto.AssessmentDtos.RemindRequest(true, false), base);
                yield step.detail();
            }
            case "REJECT" -> {
                rejectNow(owner, step.applicationId(), step.detail());
                yield "Soft rejection sent: " + step.detail();
            }
            case "SECOND_CHANCE" -> {
                inviteService.secondChance(owner, step.ref(), base);
                yield step.detail();
            }
            case "FLAG" -> step.detail();
            case ScoutPlan.ASK_RESUME, ScoutPlan.REMIND_CODING, ScoutPlan.ASK_ACCESS -> {
                ScoutWords.Mail mail = ScoutWords.of(step.kind(), applicationRepository.findById(step.applicationId()).orElseThrow());
                var sent = messages.post(owner, step.applicationId(), new com.codewalnut.ats.dto.MessageDtos.PostMessageRequest(
                        com.codewalnut.ats.domain.MessageChannel.CANDIDATE, mail.body(), mail.subject(), true, false, mail.template()), base);
                if (!sent.emailed()) {
                    throw new IllegalStateException("the email didn't go out");
                }
                yield step.detail();
            }
            case ScoutPlan.REOPEN -> {
                testsAgain.open(owner, step.applicationId(), base);
                yield step.detail();
            }
            case ScoutPlan.MAKE_RESUME -> {
                profileResumes.make(owner, step.applicationId());
                yield step.detail();
            }
            case ScoutPlan.REVIEW_CODE -> {
                codeReviews.run(owner, step.ref(), null);
                yield step.detail();
            }
            case ScoutPlan.ASK_FOR_CALL -> {
                var r = interviewRequests.create(owner, new CreateRequest(one, List.of(owner.getEmail()), null, ScoutPlan.CALL_MINUTES,
                        "15 min call: " + step.candidate() + " for " + plan.jobTitle(), null, com.codewalnut.ats.domain.InterviewRound.SCREENING), base);
                if (r.created() == 0) {
                    throw new IllegalStateException(r.message());
                }
                yield step.detail();
            }
            case ScoutPlan.BOOK_CALL -> {
                com.codewalnut.ats.domain.InterviewRequest asked = interviewRequests.request(step.ref());
                LocalDateTime start = slot(AutopilotService.split(asked.getInterviewers()), asked.getDurationMinutes(), step.windows(), true);
                if (start == null) {
                    throw new IllegalStateException("no free slot on a working day in the times they gave; pick one under Hiring steps");
                }
                String notice = interviewRequests.schedule(owner, step.ref(), start, base).notice();
                yield step.detail() + " for " + start.toLocalDate() + " " + start.toLocalTime() + " (India time)" + (notice == null ? "" : ". " + notice);
            }
            case ScoutPlan.HOLD -> {
                trackerService.moveStage(owner, step.applicationId(), new com.codewalnut.ats.dto.TrackerDtos.MoveStageRequest(Stage.ON_HOLD, "Scout: " + step.detail()));
                yield step.detail();
            }
            case ScoutPlan.BACK -> {
                trackerService.moveStage(owner, step.applicationId(), new com.codewalnut.ats.dto.TrackerDtos.MoveStageRequest(Stage.SOURCED, "Scout: " + step.detail()));
                yield step.detail();
            }
            default -> throw new IllegalStateException("unknown step " + step.kind());
        };
    }

    /**
     * PIPE-47: who interviews this candidate: the interviewers mapped to skills the opening and candidate need (least
     * busy first), else the fallback; without a table, the older skill-matched pool.
     */
    List<String> panel(AutopilotSetting s, UUID applicationId) {
        List<com.codewalnut.ats.dto.AutopilotDtos.SkillRoute> map = autopilot.skillMapOf(s);
        int n = Math.max(1, s.getInterviewersPerInterview());
        if (!map.isEmpty()) {
            String need = interviewerService.neededText(null, applicationId);
            List<String> matched = map.stream().filter(r -> !InterviewerService.matches(List.of(r.skill()), need).isEmpty())
                    .map(com.codewalnut.ats.dto.AutopilotDtos.SkillRoute::email).distinct().toList();
            if (!matched.isEmpty()) {
                return interviewerService.leastBusy(matched, n);
            }
            return StringUtils.hasText(s.getFallbackInterviewer()) ? List.of(s.getFallbackInterviewer()) : List.of();
        }
        List<String> pool = AutopilotService.split(s.getInterviewers());
        if (pool.isEmpty() && StringUtils.hasText(s.getFallbackInterviewer())) {
            return List.of(s.getFallbackInterviewer());
        }
        return s.isPickBySkill() ? interviewerService.pick(pool, null, applicationId, n) : pool;
    }

    /** PIPE-45: the reviewer for this candidate: skills that match first, then the fewest reviews waiting. */
    String reviewer(AppUser owner, AutopilotSetting s, UUID applicationId) {
        List<String> pool = AutopilotService.split(s.getReviewers());
        Map<String, Integer> waiting = new java.util.HashMap<>();
        reviewAssignments.reviewers(owner).forEach(r -> waiting.put(r.email().toLowerCase(java.util.Locale.ROOT), r.toReview()));
        List<String> able = pool.stream().filter(e -> waiting.containsKey(e.toLowerCase(java.util.Locale.ROOT))).toList();
        if (able.isEmpty()) {
            throw new IllegalStateException("none of the chosen reviewers can review AI interviews (they need the Hiring manager or AI interview reviewer role)");
        }
        Map<String, Integer> match = new java.util.HashMap<>();
        interviewerService.list(owner, null, applicationId).forEach(i -> match.put(i.email().toLowerCase(java.util.Locale.ROOT), i.matches().size()));
        return able.stream().min(java.util.Comparator.comparingInt((String e) -> -match.getOrDefault(e.toLowerCase(java.util.Locale.ROOT), 0))
                .thenComparingInt(e -> waiting.getOrDefault(e.toLowerCase(java.util.Locale.ROOT), 0)).thenComparing(e -> e)).orElseThrow();
    }

    /** The first start inside the candidate's windows, at least 3 hours ahead, when the interviewers are free. */
    LocalDateTime slot(AutopilotSetting s, List<Window> windows) {
        return slot(AutopilotService.split(s.getInterviewers()), s.getInterviewMinutes(), windows, false);
    }

    /** workingHours: only Monday to Friday, 9 to 6. */
    LocalDateTime slot(List<String> who, int minutes, List<Window> windows, boolean workingHours) {
        if (windows == null || windows.isEmpty()) {
            return null;
        }
        Instant earliest = Instant.now().plus(Duration.ofHours(3));
        Instant from = windows.stream().map(w -> w.date().atTime(w.from()).atZone(INDIA).toInstant()).min(Instant::compareTo).orElse(earliest);
        Instant to = windows.stream().map(w -> w.date().atTime(w.to()).atZone(INDIA).toInstant()).max(Instant::compareTo).orElse(earliest);
        List<String> people = new ArrayList<>(who);
        List<Instant[]> busy = mailClient instanceof com.codewalnut.ats.client.GmailClient && to.isAfter(earliest)
                ? google.busy(google.accessToken(), people, from.isBefore(earliest) ? earliest : from, to) : List.of();
        Duration length = Duration.ofMinutes(minutes);
        for (Window w : windows.stream().sorted(java.util.Comparator.comparing(Window::date).thenComparing(Window::from)).toList()) {
            LocalDateTime t = w.date().atTime(w.from());
            LocalDateTime end = w.date().atTime(w.to());
            while (!t.plus(length).isAfter(end)) {
                Instant start = t.atZone(INDIA).toInstant();
                Instant finish = start.plus(length);
                boolean clash = busy.stream().anyMatch(b -> start.isBefore(b[1]) && finish.isAfter(b[0]));
                boolean off = workingHours && (t.getDayOfWeek().getValue() > 5 || t.getHour() < 9 || t.plus(length).isAfter(t.toLocalDate().atTime(18, 0)));
                if (!start.isBefore(earliest) && !clash && !off) {
                    return t;
                }
                t = t.plusMinutes(30);
            }
        }
        return null;
    }

    /** Sends the soft rejection email and moves the candidate to Rejected with the reason. */
    void rejectNow(AppUser owner, UUID applicationId, String reason) {
        Application app = applicationRepository.findById(applicationId).orElseThrow();
        if (app.getStage().isExit()) {
            return;
        }
        String email = app.getCandidate().getEmail();
        if (StringUtils.hasText(email)) {
            mailClient.send(new MailClient.Email(email, "Your application for " + app.getJob().getTitle() + " at CodeWalnut",
                    reason.startsWith(AutopilotService.NOT_COMPLETED) ? notCompleted(app) : softRejection(app)));
        }
        trackerService.moveStage(owner, applicationId, new com.codewalnut.ats.dto.TrackerDtos.MoveStageRequest(Stage.REJECTED,
                "Autopilot: " + reason + (StringUtils.hasText(email) ? ". Soft rejection emailed." : ". No email on file, so nothing was sent.")));
    }

    /** PIPE-51: closing the loop when someone didn't complete a step, even after a second chance. Not a technical judgement. */
    static String notCompleted(Application app) {
        String first = app.getCandidate().getName() == null ? "there" : app.getCandidate().getName().strip().split("\\s+")[0];
        return "Hi " + first + ",\n\n"
                + "Thank you for your interest in the " + app.getJob().getTitle() + " role at CodeWalnut.\n\n"
                + "We haven't received your completed assessment, even after the extra time, so we're closing your application "
                + "for now as \"assessment not completed\". This is not a judgement of your technical ability.\n\n"
                + "If your situation changes, you're welcome to apply again for this or a future opening.\n\n"
                + "Best wishes,\nThe CodeWalnut hiring team";
    }

    static String softRejection(Application app) {
        String first = app.getCandidate().getName() == null ? "there" : app.getCandidate().getName().strip().split("\\s+")[0];
        return "Hi " + first + ",\n\n"
                + "Thank you for the time and effort you put into the " + app.getJob().getTitle() + " process at CodeWalnut. "
                + "We genuinely appreciate it.\n\n"
                + "After careful consideration, we won't be moving forward with your application for this role. This isn't a "
                + "judgement on your potential: the bar for this particular role and the timing didn't line up this time.\n\n"
                + "We'd be glad to see you apply again for future openings that match your skills, and we'll keep your profile "
                + "in mind.\n\nWishing you every success,\nThe CodeWalnut hiring team";
    }

    /** Approve a proposed rejection: send the soft email and move them to Rejected. */
    public void approve(AppUser actor, UUID actionId) {
        AutopilotAction a = autopilot.proposal(actor, actionId);
        try {
            asAccount(() -> {
                rejectNow(actor, a.getApplicationId(), a.getDetail() == null ? "approved" : a.getDetail().replaceFirst("^Proposed: ", ""));
                return null;
            });
            autopilot.close(actionId, AutopilotAction.DONE, "Soft rejection sent (approved by " + actor.getEmail() + "): "
                    + (a.getDetail() == null ? "" : a.getDetail().replaceFirst("^Proposed: ", "")));
        } catch (CalendarNotConnectedException e) {
            throw new IllegalArgumentException("Connect the Autopilot's Google account first: it sends the rejection emails.");
        } catch (CalendarException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    public void dismiss(AppUser actor, UUID actionId) {
        AutopilotAction a = autopilot.proposal(actor, actionId);
        autopilot.close(a.getId(), AutopilotAction.DISMISSED, "Kept in the process by " + actor.getEmail() + ": " + a.getDetail());
    }

    public int approveAll(AppUser actor, UUID jobId) {
        autopilot.requireManage(actor);
        int n = 0;
        for (UUID id : autopilot.proposals(jobId)) {
            approve(actor, id);
            n++;
        }
        return n;
    }

    /** A short email to the people who want to know: what it did, what waits for approval. At most every 3 hours. */
    private void digest(AutopilotService.Plan plan, AppUser owner, String base, Instant runStart) {
        AutopilotSetting s = plan.setting();
        Instant since = s.getLastDigestAt() == null ? runStart.minus(Duration.ofDays(1)) : s.getLastDigestAt();
        // Scout writes once a day.
        if (s.getLastDigestAt() != null && s.getLastDigestAt().isAfter(runStart.minus(Duration.ofHours(s.isFixedProcess() ? 20 : 3)))) {
            return;
        }
        List<Action> news = autopilot.since(s.getJobId(), since).stream().filter(a -> !s.isFixedProcess() || !"READ_EMAIL".equals(a.kind())).toList();
        if (news.isEmpty()) {
            return;
        }
        StringBuilder b = new StringBuilder("Hi,\n\n" + (s.isFixedProcess() ? "Scout's work on " : "The hiring Autopilot for ")).append(plan.jobTitle()).append(" since the last update:\n\n");
        Map<String, Long> counts = news.stream().collect(java.util.stream.Collectors.groupingBy(Action::label, java.util.LinkedHashMap::new,
                java.util.stream.Collectors.counting()));
        counts.forEach((k, v) -> b.append("• ").append(k).append(": ").append(v).append('\n'));
        long waiting = news.stream().filter(a -> AutopilotAction.PROPOSED.equals(a.status())).count();
        if (waiting > 0) {
            b.append("\n").append(waiting).append(" soft rejection").append(waiting == 1 ? " is" : "s are").append(" waiting for your approval:\n");
            news.stream().filter(a -> AutopilotAction.PROPOSED.equals(a.status()))
                    .forEach(a -> b.append("  – ").append(a.candidateName()).append(" (").append(a.detail().replaceFirst("^Proposed: ", "")).append(")\n"));
        }
        news.stream().filter(a -> s.isFixedProcess() && "FLAG".equals(a.kind()))
                .forEach(a -> b.append("\n👀 ").append(a.candidateName()).append(": ").append(a.detail()));
        news.stream().filter(a -> ("SCHEDULE_INTERVIEW".equals(a.kind()) || ScoutPlan.BOOK_CALL.equals(a.kind())) && AutopilotAction.DONE.equals(a.status()))
                .forEach(a -> b.append("\n📅 ").append(a.candidateName()).append(": ").append(a.detail()));
        news.stream().filter(a -> AutopilotAction.FAILED.equals(a.status()))
                .forEach(a -> b.append("\n⚠ ").append(a.candidateName()).append(": ").append(a.detail()));
        b.append(s.isFixedProcess() ? "\n\nSee it in ATS Grove: " : "\n\nOpen the Autopilot: ").append(base).append("jobs/").append(s.getJobId()).append("?tab=autopilot\n");
        try {
            asAccount(() -> {
                for (String to : AutopilotService.split(s.getNotifyEmails())) {
                    mailClient.send(new MailClient.Email(to, (s.isFixedProcess() ? "Scout today: " : "Hiring Autopilot: ") + plan.jobTitle(), b.toString()));
                }
                return null;
            });
            autopilot.markDigested(s.getJobId(), Instant.now());
        } catch (RuntimeException e) {
            log.warn("Autopilot digest for {} not sent: {}", s.getJobId(), e.getMessage());
        }
    }

    /** Every 30 minutes, every opening that has the Autopilot on, in each company. */
    @org.springframework.stereotype.Component
    @EnableScheduling
    @ConditionalOnProperty(name = "ats.autopilot.schedule", havingValue = "true", matchIfMissing = true)
    @lombok.RequiredArgsConstructor
    static class Timer {
        private final AutopilotEngine engine;
        private final AutopilotService autopilot;
        private final com.codewalnut.ats.repository.AutopilotSettingRepository settings;

        @Scheduled(fixedDelayString = "${ats.autopilot.interval-ms:1800000}", initialDelayString = "${ats.autopilot.initial-ms:300000}")
        public void tick() {
            List<AutopilotSetting> on = CompanyContext.runAs(CompanyContext.ROOT, settings::findByEnabledTrue);
            for (AutopilotSetting s : on) {
                try {
                    CompanyContext.runAs(s.getCompanyId(), () -> {
                        RunResult r = engine.run(s.getJobId(), null);
                        if (r.done() + r.proposed() + r.failed() > 0) {
                            log.info("Autopilot {}: {}", s.getJobId(), r.message());
                        }
                    });
                } catch (RuntimeException e) {
                    log.warn("Autopilot for {} stopped: {}", s.getJobId(), e.getMessage());
                }
            }
        }
    }
}
