package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.client.ResumeInsight;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.dto.InterviewDtos.ScheduleInterviewRequest;
import com.codewalnut.ats.dto.InterviewRequestDtos.CreateRequest;
import com.codewalnut.ats.dto.InterviewRequestDtos.CreateResult;
import com.codewalnut.ats.dto.InterviewRequestDtos.Person;
import com.codewalnut.ats.dto.InterviewRequestDtos.PublicView;
import com.codewalnut.ats.dto.InterviewRequestDtos.View;
import com.codewalnut.ats.dto.InterviewRequestDtos.Window;
import com.codewalnut.ats.dto.JoiningDtos.JoiningRequest;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.InterviewRequestRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * PIPE-40: arranging personal interviews. The hiring team picks candidates, the interviewers and who schedules, and an
 * email template; Grove emails the interviewers and the scheduler the candidates' profiles, and each candidate a private
 * link to give up to three time windows. An interviewer or the scheduler then picks a time inside a window and the
 * Google Meet invite goes to everyone from their calendar, which closes the request.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InterviewRequestService {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private final InterviewRequestRepository requestRepository;
    private final ApplicationRepository applicationRepository;
    private final AssessmentInviteRepository inviteRepository;
    private final InterviewRepository interviewRepository;
    private final InterviewService interviewService;
    private final TrackerService trackerService;
    private final ResumeIntelligenceService resumes;
    private final InterviewBriefingService briefings;
    private final JoiningService joining;
    private final AiReviewAccess aiReviewAccess;
    private final MailClient mailClient;
    private final Members members;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    /** Creates a request per candidate (one open request each) and sends the emails from the sender's Gmail. */
    @Transactional
    public CreateResult create(AppUser actor, CreateRequest r, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        List<AppUser> interviewers = r.interviewerEmails().stream().map(e -> staff(e, true)).distinct().toList();
        AppUser scheduler = StringUtils.hasText(r.schedulerEmail()) ? staff(r.schedulerEmail(), false) : null;
        List<String> skipped = new ArrayList<>();
        List<InterviewRequest> made = new ArrayList<>();
        List<Application> apps = new ArrayList<>();
        for (UUID id : new LinkedHashSet<>(r.applicationIds())) {
            Application app = applicationRepository.findById(id).orElseThrow(() -> new NotFoundException("Candidate not found"));
            String name = app.getCandidate().getName();
            if (!StringUtils.hasText(app.getCandidate().getEmail())) {
                skipped.add(name + ": no email on file");
                continue;
            }
            boolean open = requestRepository.findByApplicationIdOrderByCreatedAtDesc(id).stream()
                    .anyMatch(x -> InterviewRequest.WAITING.equals(x.getStatus()) || InterviewRequest.WINDOWS_GIVEN.equals(x.getStatus()));
            if (open) {
                skipped.add(name + ": already has an interview being arranged");
                continue;
            }
            byte[] bytes = new byte[24];
            RANDOM.nextBytes(bytes);
            InterviewRequest req = requestRepository.save(InterviewRequest.builder()
                    .applicationId(id)
                    .token(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes))
                    .interviewers(String.join(",", interviewers.stream().map(AppUser::getEmail).toList()))
                    .schedulerEmail(scheduler == null ? null : scheduler.getEmail())
                    .title(r.subject().strip())
                    .message(StringUtils.hasText(r.message()) ? r.message().strip() : null)
                    .round(r.round())
                    .durationMinutes(r.durationMinutes())
                    .status(InterviewRequest.WAITING)
                    .createdBy(actor.getEmail())
                    .build());
            made.add(req);
            apps.add(app);
            // PIPE-40: into "Selected for interview" in the grid, unless already further along or it is only the 15 min call (INT-52).
            if (r.round() != com.codewalnut.ats.domain.InterviewRound.SCREENING && !app.getStage().isExit() && app.getStage().current().ordinal() < Stage.SELECTED_FOR_INTERVIEW.ordinal()) {
                trackerService.moveStage(actor, id, new com.codewalnut.ats.dto.TrackerDtos.MoveStageRequest(Stage.SELECTED_FOR_INTERVIEW,
                        "Selected for a personal interview with " + String.join(", ", interviewers.stream().map(InterviewRequestService::name).toList())));
            }
            auditService.record(actor, AuditAction.INTERVIEW_REQUESTED, "Application", id,
                    Map.of("interviewers", interviewers.size(), "scheduler", scheduler == null ? "" : scheduler.getEmail()));
        }
        requestRepository.flush();
        if (made.isEmpty()) {
            return new CreateResult(0, skipped, "Nothing sent." + (skipped.isEmpty() ? "" : " " + String.join("; ", skipped) + "."));
        }
        List<String> problems = new ArrayList<>();
        // The candidates: a link to give their time windows.
        int candidatesEmailed = 0;
        for (int i = 0; i < made.size(); i++) {
            Application app = apps.get(i);
            if (!send(app.getCandidate().getEmail(), "Interview with CodeWalnut: " + app.getJob().getTitle(),
                    candidateBody(app, made.get(i), baseUrl), problems)) {
                return result(made.size(), skipped, "Saved, but your Google account isn't connected, so no emails went. "
                        + "Connect Google, then use Remind on each request.");
            }
            candidatesEmailed++;
        }
        // The interviewers and the scheduler: the profiles, once.
        Set<AppUser> team = new LinkedHashSet<>(interviewers);
        if (scheduler != null) {
            team.add(scheduler);
        }
        int teamEmailed = 0;
        for (AppUser u : team) {
            if (u.getEmail().equalsIgnoreCase(actor.getEmail())) {
                continue;
            }
            if (send(u.getEmail(), r.subject().strip(), teamBody(actor, u, scheduler, interviewers, apps, made, r, baseUrl), problems)) {
                teamEmailed++;
            }
        }
        String message = "Asked " + candidatesEmailed + " candidate" + (candidatesEmailed == 1 ? "" : "s") + " for their time windows"
                + (teamEmailed > 0 ? " and emailed the profiles to " + teamEmailed + " interviewer" + (teamEmailed == 1 ? "" : "s")
                        + (scheduler != null ? " and the scheduler" : "") : "") + "."
                + (problems.isEmpty() ? "" : " Not emailed: " + String.join("; ", problems) + ".");
        return result(made.size(), skipped, message);
    }

    private static CreateResult result(int created, List<String> skipped, String message) {
        return new CreateResult(created, skipped, message + (skipped.isEmpty() ? "" : " Skipped: " + String.join("; ", skipped) + "."));
    }

    private boolean send(String to, String subject, String body, List<String> problems) {
        try {
            mailClient.send(new MailClient.Email(to, subject, body));
            return true;
        } catch (CalendarNotConnectedException e) {
            return false;
        } catch (CalendarException e) {
            problems.add(to + " (" + e.getMessage() + ")");
            return true;
        }
    }

    private String candidateBody(Application app, InterviewRequest req, String baseUrl) {
        return "Hi " + first(app.getCandidate().getName()) + ",\n\n"
                + "Thank you for your time so far on the " + app.getJob().getTitle() + " role at CodeWalnut. We'd like to invite "
                + "you to " + (req.getRound() == null ? "a personal interview with our team" : switch (req.getRound()) {
                    case SCREENING -> "a short call with our team";
                    case IN_PERSON -> "an in person interview with our team";
                    case HR -> "a conversation with our HR team";
                }) + ": about " + req.getDurationMinutes() + " minutes on Google Meet.\n\n"
                + "Please share two or three time windows that suit you over the next few days (India time)"
                + (joining.answered(app.getCandidate().getId()) ? "" : ", and answer a few short questions about when you can join and what you expect") + ":\n"
                + baseUrl + "interview-window/" + req.getToken() + "\n\n"
                + "We'll confirm one of them with a calendar invite.\n\nBest regards,\nThe CodeWalnut hiring team";
    }

    /** INT-61: who takes it and how long it is, for finding a free time. */
    @Transactional(readOnly = true)
    public InterviewRequest request(UUID id) {
        return requestRepository.findById(id).orElseThrow(() -> new NotFoundException("Not found"));
    }

    private String teamBody(AppUser actor, AppUser to, AppUser scheduler, List<AppUser> interviewers, List<Application> apps,
            List<InterviewRequest> made, CreateRequest r, String baseUrl) {
        boolean isScheduler = scheduler != null && scheduler.getId().equals(to.getId()) && !interviewers.contains(to);
        StringBuilder b = new StringBuilder("Hi ").append(first(name(to))).append(",\n\n");
        if (StringUtils.hasText(r.message())) {
            b.append(r.message().strip()).append("\n\n");
        }
        b.append(apps.size() == 1 ? "The candidate:" : "The candidates:").append("\n\n");
        for (int i = 0; i < apps.size(); i++) {
            Application app = apps.get(i);
            b.append("• ").append(app.getCandidate().getName()).append(" — ").append(app.getJob().getTitle()).append('\n');
            ResumeInsight cv = resumes.readingOf(app.getId());
            if (cv != null && StringUtils.hasText(cv.currentRole() != null ? cv.currentRole() : cv.headline())) {
                b.append("  ").append(cv.currentRole() != null ? cv.currentRole() : cv.headline()).append('\n');
            }
            AssessmentInvite ai = latestInterview(app.getId());
            if (ai != null) {
                b.append("  AI interview").append(ai.getAiScore() == null ? "" : ": " + ai.getAiScore() + "/100");
                if (aiReviewAccess.of(to, ai) != AiReviewAccess.Level.NONE) {
                    b.append(" — ").append(baseUrl).append("ai-reviews/").append(ai.getId());
                }
                b.append('\n');
            }
        }
        b.append("\nInterviewers: ").append(String.join(", ", interviewers.stream().map(InterviewRequestService::name).toList()))
                .append(" · ").append(r.durationMinutes()).append(" minutes on Google Meet");
        if (scheduler != null) {
            b.append(" · scheduling: ").append(name(scheduler));
        }
        b.append("\n\nEach candidate has been asked for two or three time windows. Once they reply, ")
                .append(isScheduler ? "please pick a time that suits the interviewers" : "you or " + (scheduler == null ? "the team" : name(scheduler))
                        + " can pick a time")
                .append(" here, and the Google Meet invite goes to everyone:\n").append(baseUrl).append("interviews\n\n")
                .append("Once a time is booked, each interviewer is emailed one link with the Google Meet, the candidate's details (résumé, ")
                .append("AI interview review, coding pull request and its review) and the feedback form.\n\nThanks,\n")
                .append(name(actor));
        return b.toString();
    }

    private AssessmentInvite latestInterview(UUID applicationId) {
        return inviteRepository.findByApplicationIdOrderBySentAtDesc(applicationId).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW && i.getStatus() == AssessmentInvite.Status.SUBMITTED)
                .findFirst().orElse(null);
    }

    /** The requests the viewer can see: all for the hiring team; their own for interviewers and schedulers. */
    @Transactional(readOnly = true)
    public List<View> list(AppUser actor, UUID jobId, String baseUrl) {
        boolean team = accessPolicy.has(actor, Capability.MANAGE_JOBS);
        if (!team) {
            accessPolicy.require(actor, Capability.VIEW_INTERVIEWS);
        }
        return requestRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(r -> team || involved(actor, r))
                .map(r -> view(actor, r, baseUrl))
                .filter(v -> jobId == null || jobId.equals(v.jobId()))
                .toList();
    }

    /** An interviewer, the scheduler or the hiring team picks a time (inside a window unless hiring team) and sends the Meet. */
    @Transactional
    public View schedule(AppUser actor, UUID id, LocalDateTime startsAt, String baseUrl) {
        InterviewRequest r = requestRepository.findById(id).orElseThrow(() -> new NotFoundException("Request not found"));
        boolean team = accessPolicy.has(actor, Capability.MANAGE_JOBS);
        if (!team && !involved(actor, r)) {
            throw new AccessDeniedException("Only the interviewers, the scheduler or the hiring team schedule this");
        }
        if (InterviewRequest.SCHEDULED.equals(r.getStatus()) || InterviewRequest.CANCELLED.equals(r.getStatus())) {
            throw new IllegalArgumentException("This request is already closed");
        }
        List<Window> windows = windows(r);
        boolean inWindow = windows.stream().anyMatch(w -> w.date().equals(startsAt.toLocalDate()) && !startsAt.toLocalTime().isBefore(w.from())
                && !startsAt.toLocalTime().plusMinutes(r.getDurationMinutes()).isAfter(w.to()));
        if (!inWindow && !team) {
            throw new IllegalArgumentException("startsAt: pick a time inside one of the candidate's windows");
        }
        List<String> attendees = new ArrayList<>(List.of(r.getInterviewers().split(",")));
        if (r.getSchedulerEmail() != null && attendees.stream().noneMatch(e -> e.equalsIgnoreCase(r.getSchedulerEmail()))) {
            attendees.add(r.getSchedulerEmail());
        }
        Application app = applicationRepository.findById(r.getApplicationId()).orElseThrow();
        var interview = interviewService.scheduleAllowed(actor, app.getId(), new ScheduleInterviewRequest(
                // The subject was written to the interviewers too ("2 candidate profiles for…").
                (r.getRound() == null ? "Personal interview" : r.getRound().getLabel()) + " – " + app.getJob().getTitle(),
                startsAt.atZone(INDIA).toInstant(), r.getDurationMinutes(), INDIA.getId(), attendees,
                null, // the message was written to the interviewers; the candidate is on this invite too
                r.getRound()));
        r.setInterviewId(interview.getId());
        r.setStatus(InterviewRequest.SCHEDULED);
        requestRepository.saveAndFlush(r);
        // After the request points at the interview, so the scheduler, who is only on the invite, isn't sent the pack.
        return view(actor, r, baseUrl, briefings.booked(actor, interview, baseUrl));
    }

    @Transactional
    public View cancel(AppUser actor, UUID id, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        InterviewRequest r = requestRepository.findById(id).orElseThrow(() -> new NotFoundException("Request not found"));
        if (!InterviewRequest.SCHEDULED.equals(r.getStatus())) {
            r.setStatus(InterviewRequest.CANCELLED);
            requestRepository.saveAndFlush(r);
        }
        return view(actor, r, baseUrl);
    }

    /** Emails the candidate their link again (from the sender's Gmail). */
    @Transactional(readOnly = true)
    public String remind(AppUser actor, UUID id, String baseUrl) {
        boolean team = accessPolicy.has(actor, Capability.MANAGE_JOBS);
        InterviewRequest r = requestRepository.findById(id).orElseThrow(() -> new NotFoundException("Request not found"));
        if (!team && !involved(actor, r)) {
            throw new AccessDeniedException("Only the interviewers, the scheduler or the hiring team remind the candidate");
        }
        if (!InterviewRequest.WAITING.equals(r.getStatus())) {
            throw new IllegalArgumentException("The candidate has already answered");
        }
        Application app = applicationRepository.findById(r.getApplicationId()).orElseThrow();
        List<String> problems = new ArrayList<>();
        if (!send(app.getCandidate().getEmail(), "Reminder: your interview with CodeWalnut", candidateBody(app, r, baseUrl), problems)) {
            return "Your Google account isn't connected, so the reminder didn't go. Connect Google, then try again.";
        }
        return problems.isEmpty() ? "Reminded " + app.getCandidate().getName() + "." : "The reminder didn't go: " + problems.get(0);
    }

    // ---- the candidate (public, by token) ----

    @Transactional(readOnly = true)
    public PublicView page(String token) {
        return publicView(byToken(token));
    }

    @Transactional
    public PublicView giveWindows(String token, List<Window> given, String note) {
        InterviewRequest r = byToken(token);
        if (InterviewRequest.SCHEDULED.equals(r.getStatus())) {
            throw new IllegalArgumentException("Your interview is already scheduled; check your calendar invite.");
        }
        LocalDate today = LocalDate.now(INDIA);
        for (Window w : given) {
            if (w.date().isBefore(today)) {
                throw new IllegalArgumentException("windows: pick dates from today on");
            }
            if (!w.to().isAfter(w.from().plusMinutes(Math.min(r.getDurationMinutes(), 30)))) {
                throw new IllegalArgumentException("windows: each window must end after it starts, with room for the interview");
            }
        }
        r.setWindowsJson(write(given.stream().sorted(java.util.Comparator.comparing(Window::date).thenComparing(Window::from)).toList()));
        r.setCandidateNote(note == null || note.isBlank() ? null : note.strip());
        r.setWindowsAt(Instant.now());
        r.setStatus(InterviewRequest.WINDOWS_GIVEN);
        requestRepository.save(r);
        auditService.recordAnonymous("candidate", AuditAction.INTERVIEW_WINDOWS_GIVEN, Map.of("applicationId", r.getApplicationId()));
        return publicView(r);
    }

    /** CAND-14: asked once, before the call or after it is booked. Whoever opens the page later doesn't see what was answered. */
    @Transactional
    public PublicView answerJoining(String token, JoiningRequest answers) {
        InterviewRequest r = byToken(token);
        if (joining.answered(applicationRepository.findById(r.getApplicationId()).orElseThrow().getCandidate().getId())) {
            throw new IllegalArgumentException("We already have your answers. To change them, please reply to our email.");
        }
        r.setJoiningJson(write(JoiningService.complete(answers)));
        r.setJoiningAt(Instant.now());
        requestRepository.saveAndFlush(r);
        // That they answered, not what: pay stays out of the audit log.
        auditService.recordAnonymous("candidate", AuditAction.JOINING_FACTS_ANSWERED, Map.of("applicationId", r.getApplicationId()));
        return publicView(r);
    }

    private InterviewRequest byToken(String token) {
        if (token == null || token.length() > 64) {
            throw new NotFoundException("This link isn't valid.");
        }
        InterviewRequest r = requestRepository.findByToken(token).orElseThrow(() -> new NotFoundException("This link isn't valid."));
        Application app = applicationRepository.findById(r.getApplicationId()).orElseThrow(() -> new NotFoundException("This link isn't valid."));
        if (InterviewRequest.CANCELLED.equals(r.getStatus()) || EnumSet.of(Stage.REJECTED, Stage.WITHDRAWN).contains(app.getStage().current())) {
            throw new NotFoundException("This link has expired.");
        }
        return r;
    }

    private PublicView publicView(InterviewRequest r) {
        Application app = applicationRepository.findById(r.getApplicationId()).orElseThrow();
        Interview interview = r.getInterviewId() == null ? null : interviewRepository.findById(r.getInterviewId()).orElse(null);
        return new PublicView(first(app.getCandidate().getName()), app.getJob().getTitle(), r.getDurationMinutes(), r.getStatus(),
                windows(r), r.getCandidateNote(), interview == null ? null : interview.getStartAt(), interview == null ? null : interview.getMeetLink(),
                r.getRound(), !joining.answered(app.getCandidate().getId()));
    }

    // ---- helpers ----

    private View view(AppUser actor, InterviewRequest r, String baseUrl) {
        return view(actor, r, baseUrl, null);
    }

    private View view(AppUser actor, InterviewRequest r, String baseUrl, String notice) {
        Application app = applicationRepository.findById(r.getApplicationId()).orElseThrow();
        AssessmentInvite ai = latestInterview(app.getId());
        Interview interview = r.getInterviewId() == null ? null : interviewRepository.findById(r.getInterviewId()).orElse(null);
        boolean team = accessPolicy.has(actor, Capability.MANAGE_JOBS);
        return new View(r.getId(), app.getId(), app.getJob().getId(), app.getJob().getTitle(), app.getCandidate().getName(),
                app.getCandidate().getEmail(), ai == null ? null : ai.getAiScore(), ai == null ? null : ai.getId(), r.getStatus(), label(r.getStatus()),
                List.of(r.getInterviewers().split(",")).stream().map(this::person).toList(),
                r.getSchedulerEmail() == null ? null : person(r.getSchedulerEmail()), r.getDurationMinutes(), windows(r), r.getCandidateNote(),
                r.getWindowsAt(), interview == null ? null : interview.getStartAt(), interview == null ? null : interview.getMeetLink(),
                team ? baseUrl + "interview-window/" + r.getToken() : null, r.getCreatedAt(), r.getCreatedBy(),
                (team || involved(actor, r)) && (InterviewRequest.WAITING.equals(r.getStatus()) || InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus())),
                r.getRound(), interview == null ? null : interview.getId(), notice);
    }

    private static String label(String status) {
        return switch (status) {
            case InterviewRequest.WINDOWS_GIVEN -> "Candidate gave times · pick one";
            case InterviewRequest.SCHEDULED -> "Scheduled";
            case InterviewRequest.CANCELLED -> "Cancelled";
            default -> "Waiting for the candidate's times";
        };
    }

    private static boolean involved(AppUser actor, InterviewRequest r) {
        String me = actor.getEmail().toLowerCase(Locale.ROOT);
        return List.of(r.getInterviewers().toLowerCase(Locale.ROOT).split(",")).contains(me)
                || (r.getSchedulerEmail() != null && r.getSchedulerEmail().equalsIgnoreCase(me));
    }

    private Person person(String email) {
        return members.activeUsers().stream().filter(u -> u.getEmail().equalsIgnoreCase(email)).findFirst()
                .map(u -> new Person(name(u), u.getEmail())).orElse(new Person(email, email));
    }

    /** Someone on the team: an interviewer must be able to interview; the scheduler any staff member. */
    private AppUser staff(String email, boolean interviewer) {
        return members.activeUsers().stream()
                .filter(u -> u.isActive() && u.getEmail().equalsIgnoreCase(email.strip())
                        && (!interviewer || accessPolicy.has(u, Capability.VIEW_INTERVIEWS)))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException((interviewer ? "interviewerEmails: " : "schedulerEmail: ") + email
                        + (interviewer ? " isn't someone who interviews" : " isn't on the team")));
    }

    private List<Window> windows(InterviewRequest r) {
        if (r.getWindowsJson() == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(r.getWindowsJson(), new TypeReference<List<Window>>() {});
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    static String windowLabel(Window w) {
        return DAY.format(w.date()) + ", " + TIME.format(w.from()) + " – " + TIME.format(w.to());
    }

    private static String name(AppUser u) {
        return u.getName() == null || u.getName().isBlank() ? u.getEmail() : u.getName();
    }

    private static String first(String name) {
        return name == null || name.isBlank() ? "there" : name.strip().split("\\s+")[0];
    }
}
