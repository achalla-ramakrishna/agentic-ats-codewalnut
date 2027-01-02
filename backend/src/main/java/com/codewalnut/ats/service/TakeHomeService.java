package com.codewalnut.ats.service;

import com.codewalnut.ats.bank.TakeHomeTemplates;
import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Message;
import com.codewalnut.ats.domain.MessageAuthorType;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.MatchDtos.Match;
import com.codewalnut.ats.dto.TakeHomeDtos.PublicView;
import com.codewalnut.ats.dto.TakeHomeDtos.JobText;
import com.codewalnut.ats.dto.TakeHomeDtos.RecordRequest;
import com.codewalnut.ats.dto.TakeHomeDtos.RecordResult;
import com.codewalnut.ats.dto.TakeHomeDtos.Recorded;
import com.codewalnut.ats.dto.TakeHomeDtos.ReviewDetail;
import com.codewalnut.ats.dto.TakeHomeDtos.ReviewRequest;
import com.codewalnut.ats.dto.TakeHomeDtos.SendRequest;
import com.codewalnut.ats.dto.TakeHomeDtos.SendResult;
import com.codewalnut.ats.dto.TakeHomeDtos.TemplateView;
import com.codewalnut.ats.dto.TakeHomeDtos.View;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * ASMT-52: take-home coding assignments. The hiring team sends candidates a starter repository (Greenfield or Repair)
 * with an effort cap and a deadline; each candidate gets a private link (no sign-in), works in their own private
 * repository and hands in a pull-request link; the reviewer scores a rubric, which goes into the team notes. Tracked
 * Sent → Opened → Submitted → Reviewed, separately from the hiring stage.
 */
@Service
@RequiredArgsConstructor
public class TakeHomeService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    /** What our own emails asked for: hand in within 48 hours. */
    private static final java.time.Duration OUTSIDE_TIME = java.time.Duration.ofHours(48);
    private static final DateTimeFormatter DUE = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);

    private final TakeHomeRepository repository;
    private final ApplicationRepository applicationRepository;
    private final MessageRepository messageRepository;
    private final MailClient mailClient;
    private final Members members;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final CodeReviewService codeReviews;
    private final BestMatch bestMatch;

    public List<TemplateView> templates(AppUser actor) {
        requireReviewer(actor);
        return TakeHomeTemplates.ALL.stream().map(t -> new TemplateView(t.key(), t.title(), t.repoUrl(), t.summary(), t.rubric(), t.stack(), t.timebox(),
                t.handIn(), t.defaultHours())).toList();
    }

    @Transactional
    public SendResult send(AppUser actor, SendRequest r, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        TakeHomeTemplates.Template t = TakeHomeTemplates.of(r.template());
        String reviewer = null;
        if (StringUtils.hasText(r.reviewerEmail())) {
            reviewer = members.activeUsers().stream().filter(u -> u.getEmail().equalsIgnoreCase(r.reviewerEmail().strip())
                            && mayReview(u)).map(AppUser::getEmail).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("reviewerEmail: choose someone who can review interviews"));
        }
        String revision = StringUtils.hasText(r.revision()) ? r.revision().strip() : "main";
        if (!revision.matches("[A-Za-z0-9._/-]{1,100}")) {
            throw new IllegalArgumentException("revision: a branch, tag or commit, e.g. main or v1.0");
        }
        String github = StringUtils.hasText(r.reviewerGithub()) ? r.reviewerGithub().strip() : null;
        LocalDate dueDay = LocalDate.now(INDIA).plusDays(r.dueDays());
        Instant due = dueDay.atTime(23, 59).atZone(INDIA).toInstant();
        List<String> skipped = new ArrayList<>();
        List<TakeHome> made = new ArrayList<>();
        for (UUID id : new LinkedHashSet<>(r.applicationIds())) {
            Application app = applicationRepository.findById(id).orElseThrow(() -> new NotFoundException("Candidate not found"));
            String name = app.getCandidate().getName();
            if (r.email() && !StringUtils.hasText(app.getCandidate().getEmail())) {
                skipped.add(name + ": no email on file");
                continue;
            }
            TakeHome had = TakeHome.current(repository.findByApplicationIdIn(List.of(id)));
            if (had != null && !TakeHome.REVIEWED.equals(had.getStatus())) {
                skipped.add(name + (had.getSubmittedAt() == null ? ": already has a coding assignment in progress"
                        : ": already handed in a coding assignment on " + DUE.format(had.getSubmittedAt().atZone(INDIA)) + "; review it first"));
                continue;
            }
            TakeHome h = repository.save(TakeHome.builder()
                    .applicationId(id)
                    .token(token())
                    .template(t.key())
                    .repoUrl(t.repoUrl())
                    .revision(revision)
                    .effortHours(r.effortHours())
                    .dueAt(due)
                    // ASMT-54: unless someone was picked, the opening's own code reviewer.
                    .reviewerEmail(reviewer != null ? reviewer : app.getJob().getCodeReviewerEmail())
                    .reviewerGithub(github)
                    .status(TakeHome.SENT)
                    .sentBy(actor.getEmail())
                    .sentAt(Instant.now())
                    .build());
            made.add(h);
            auditService.record(actor, AuditAction.TAKE_HOME_SENT, "Application", id, Map.of("template", t.key()));
            note(actor, app, "💻 " + name(actor) + " sent the coding assignment \"" + t.title() + "\" (up to " + r.effortHours()
                    + " hours, due " + DUE.format(due.atZone(INDIA)) + ").");
        }
        repository.flush();
        if (made.isEmpty()) {
            return new SendResult(0, skipped, "Nothing sent." + (skipped.isEmpty() ? "" : " " + String.join("; ", skipped) + "."));
        }
        int emailed = 0;
        List<String> problems = new ArrayList<>();
        if (r.email()) {
            for (TakeHome h : made) {
                Application app = applicationRepository.findById(h.getApplicationId()).orElseThrow();
                try {
                    mailClient.send(new MailClient.Email(app.getCandidate().getEmail(), "Coding assignment from CodeWalnut: " + app.getJob().getTitle(),
                            candidateBody(app, h, t, baseUrl)));
                    emailed++;
                } catch (CalendarNotConnectedException e) {
                    return result(made.size(), skipped, "Saved, but your Google account isn't connected, so no emails went. Connect Google, "
                            + "then use Copy link to send each candidate their link.");
                } catch (CalendarException e) {
                    problems.add(app.getCandidate().getName() + " (" + e.getMessage() + ")");
                }
            }
        }
        String message = "Sent \"" + t.title() + "\" to " + made.size() + " candidate" + (made.size() == 1 ? "" : "s")
                + (r.email() ? " (" + emailed + " emailed)" : "; copy each link from the list to send it") + "."
                + (problems.isEmpty() ? "" : " Not emailed: " + String.join("; ", problems) + ".");
        return result(made.size(), skipped, message);
    }

    /**
     * ASMT-56: assignments sent outside the app, with their own dates. Nobody is emailed. Recording someone again only adds
     * what came back since.
     */
    @Transactional
    public RecordResult record(AppUser actor, RecordRequest r) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        TakeHomeTemplates.Template t = TakeHomeTemplates.of(r.template());
        List<UUID> ids = r.assignments().stream().map(Recorded::applicationId).distinct().toList();
        if (ids.size() < r.assignments().size()) {
            throw new IllegalArgumentException("assignments: list each candidate once");
        }
        Map<UUID, Application> apps = applicationRepository.findAllById(ids).stream()
                .collect(java.util.stream.Collectors.toMap(Application::getId, a -> a));
        Map<UUID, TakeHome> before = repository.findByApplicationIdIn(ids).stream().filter(TakeHome::isOutside)
                .collect(java.util.stream.Collectors.toMap(TakeHome::getApplicationId, h -> h, (a, b) -> a));
        int recorded = 0;
        int handedIn = 0;
        List<String> skipped = new ArrayList<>();
        for (Recorded x : r.assignments()) {
            Application app = apps.get(x.applicationId());
            if (app == null) {
                throw new NotFoundException("Candidate not found");
            }
            check(x);
            boolean back = x.handedInAt() != null;
            TakeHome h = before.get(app.getId());
            if (h != null && (!back || h.getSubmittedAt() != null)) {
                skipped.add(app.getCandidate().getName() + ": recorded already");
                continue;
            }
            if (h == null) {
                h = TakeHome.builder().applicationId(app.getId()).token(token()).template(t.key()).repoUrl(t.repoUrl()).revision("main")
                        .effortHours(t.defaultHours()).sentAt(x.sentAt()).dueAt(x.sentAt().plus(OUTSIDE_TIME)).status(TakeHome.SENT)
                        .sentBy(actor.getEmail()).outside(true).build();
            }
            if (back) {
                h.setPrUrl(x.url().strip());
                h.setSubmittedAt(x.handedInAt());
                h.setStatus(TakeHome.SUBMITTED);
                h.setReviewerEmail(app.getJob().getCodeReviewerEmail()); // ASMT-54
                handedIn++;
            }
            repository.save(h);
            recorded++;
            auditService.record(actor, back ? AuditAction.TAKE_HOME_SUBMITTED : AuditAction.TAKE_HOME_SENT, "Application", app.getId(),
                    Map.of("recorded", true));
        }
        return new RecordResult(recorded, handedIn, skipped);
    }

    /**
     * ASMT-57: an assignment found among the connected account's sent emails. False when this candidate has one already, whichever
     * opening it is for.
     */
    @Transactional
    boolean sentByEmail(AppUser actor, Application app, List<Application> theirs, String template, Instant at) {
        if (current(theirs).findAny().isPresent()) {
            return false;
        }
        record(actor, new RecordRequest(template, List.of(new Recorded(app.getId(), at, null, null))));
        return true;
    }

    /**
     * ASMT-57: work a candidate handed in by email, for the assignment they have open (one the app sent counts too). While it waits
     * for its review a later link replaces it, but never a pull request by a repository. The application it is for; null: nothing new.
     */
    @Transactional
    Application handedInByEmail(AppUser actor, List<Application> theirs, String url, Instant at) {
        TakeHome open = current(theirs).filter(h -> h.getSubmittedAt() == null && !h.getSentAt().isAfter(at))
                .max(java.util.Comparator.comparing(TakeHome::getSentAt)).orElse(null);
        boolean pull = url.contains("/pull/");
        TakeHome h = open != null ? open : current(theirs)
                .filter(x -> TakeHome.SUBMITTED.equals(x.getStatus()) && !url.equalsIgnoreCase(x.getPrUrl()) && at.isAfter(x.getSubmittedAt())
                        && (pull || "Repository".equals(x.workLabel())))
                .max(java.util.Comparator.comparing(TakeHome::getSubmittedAt)).orElse(null);
        if (h == null) {
            return null;
        }
        Application app = theirs.stream().filter(a -> a.getId().equals(h.getApplicationId())).findFirst().orElseThrow();
        h.setPrUrl(url);
        if (open != null) {
            h.setSubmittedAt(at);
            h.setStatus(TakeHome.SUBMITTED);
            if (h.getReviewerEmail() == null) {
                h.setReviewerEmail(app.getJob().getCodeReviewerEmail()); // ASMT-54
            }
            auditService.record(actor, AuditAction.TAKE_HOME_SUBMITTED, "Application", app.getId(), Map.of("recorded", true));
        }
        repository.save(h);
        codeReviews.handedIn(h);
        note(actor, app, "💻 " + app.getCandidate().getName() + (open != null ? " handed in the coding assignment by email on " : " emailed a new link to their work on ")
                + DUE.format(at.atZone(INDIA)) + ": " + url);
        return app;
    }

    private java.util.stream.Stream<TakeHome> current(List<Application> theirs) {
        return repository.findByApplicationIdIn(theirs.stream().map(Application::getId).toList()).stream()
                .filter(h -> !TakeHome.CANCELLED.equals(h.getStatus()));
    }

    private static void check(Recorded x) {
        Instant now = Instant.now();
        if (x.sentAt().isAfter(now)) {
            throw new IllegalArgumentException("sentAt: can't be in the future");
        }
        if ((x.handedInAt() == null) == StringUtils.hasText(x.url())) {
            throw new IllegalArgumentException("url: give the link together with the day it was handed in");
        }
        if (x.handedInAt() != null && (x.handedInAt().isAfter(now) || x.handedInAt().isBefore(x.sentAt()))) {
            throw new IllegalArgumentException("handedInAt: between the day it was sent and today");
        }
        if (x.handedInAt() != null && !x.url().strip().matches("(?i)https://(www\\.)?github\\.com/[\\w.-]+/[\\w.-]+(/pull/\\d+)?/?")) {
            throw new IllegalArgumentException("url: a pull request or repository on GitHub, e.g. https://github.com/them/repo/pull/1");
        }
    }

    private static String token() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static SendResult result(int sent, List<String> skipped, String message) {
        return new SendResult(sent, skipped, message + (skipped.isEmpty() ? "" : " Skipped: " + String.join("; ", skipped) + "."));
    }

    /**
     * INT-65: an assignment nobody handed in yet may be handed in until then. One sent from somebody's own mailbox (ASMT-56) is from now on
     * like any other: the candidate gets its page and its date, so it counts for where they are. The link to it; nothing is sent here.
     */
    @Transactional
    String openAgain(AppUser actor, UUID id, Instant due, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        TakeHome h = repository.findById(id).orElseThrow(() -> new NotFoundException("Assignment not found"));
        if (h.getSubmittedAt() != null || TakeHome.CANCELLED.equals(h.getStatus())) {
            throw new IllegalArgumentException("This assignment was handed in or cancelled");
        }
        if (due.isAfter(h.getDueAt())) {
            h.setDueAt(due);
        }
        h.setOutside(false);
        repository.save(h);
        auditService.record(actor, AuditAction.TAKE_HOME_EXTENDED, "TakeHome", id, Map.of("due", h.getDueAt().toString()));
        return baseUrl + "assignment/" + h.getToken();
    }

    private String candidateBody(Application app, TakeHome h, TakeHomeTemplates.Template t, String baseUrl) {
        return "Hi " + first(app.getCandidate().getName()) + ",\n\n"
                + "Thank you for your time so far on the " + app.getJob().getTitle() + " role at CodeWalnut. The next step is a "
                + "coding assignment: " + t.title() + ".\n\n"
                + t.summary() + "\n\n"
                + "Please spend no more than " + h.getEffortHours() + " hours on it, and hand in your pull request by "
                + DUE.format(h.getDueAt().atZone(INDIA)) + " (India time). You may use Claude or any AI tool.\n\n"
                + "Everything you need, and where to hand it in:\n" + baseUrl + "assignment/" + h.getToken() + "\n\n"
                + "Best regards,\nThe CodeWalnut hiring team";
    }

    /** ASMT-54: everyone who can review a coding assignment, to choose from. */
    @Transactional(readOnly = true)
    public List<com.codewalnut.ats.dto.HandsOnDtos.Person> reviewers(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        return members.activeUsers().stream().filter(this::mayReview)
                .map(u -> new com.codewalnut.ats.dto.HandsOnDtos.Person(StringUtils.hasText(u.getName()) ? u.getName() : u.getEmail(), u.getEmail()))
                .sorted(java.util.Comparator.comparing(com.codewalnut.ats.dto.HandsOnDtos.Person::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** The assignments the viewer can see: all for the hiring team; their own for reviewers. */
    @Transactional(readOnly = true)
    public List<View> list(AppUser actor, UUID jobId, String baseUrl) {
        boolean team = accessPolicy.has(actor, Capability.MANAGE_JOBS);
        if (!team) {
            requireReviewer(actor);
        }
        List<TakeHome> all = repository.findAllByOrderBySentAtDesc().stream()
                .filter(h -> !h.isUnanswered())
                .filter(h -> team || actor.getEmail().equalsIgnoreCase(h.getReviewerEmail())).toList();
        Map<UUID, com.codewalnut.ats.dto.CodeReviewDtos.Summary> read = codeReviews.summaries(all);
        Map<UUID, Match> matches = bestMatch.of(applicationRepository.findAllById(all.stream().map(TakeHome::getApplicationId).distinct().toList()));
        return all.stream()
                .map(h -> view(actor, h, baseUrl, read.get(h.getId()), matches.get(h.getApplicationId())))
                .filter(v -> jobId == null || jobId.equals(v.jobId()))
                .toList();
    }

    /** PIPE-56: pull requests handed in to this person, oldest first. */
    @Transactional(readOnly = true)
    public List<com.codewalnut.ats.dto.HomeDtos.Todo> waitingFor(AppUser actor) {
        List<TakeHome> mine = repository.findAllByOrderBySentAtDesc().stream()
                .filter(h -> TakeHome.SUBMITTED.equals(h.getStatus()) && actor.getEmail().equalsIgnoreCase(h.getReviewerEmail()))
                .sorted(java.util.Comparator.comparing(TakeHome::getSubmittedAt)).toList();
        Map<UUID, Application> apps = applicationRepository.findAllById(mine.stream().map(TakeHome::getApplicationId).toList()).stream()
                .collect(java.util.stream.Collectors.toMap(Application::getId, a -> a));
        String page = accessPolicy.has(actor, Capability.REVIEW_AI_INTERVIEWS) ? "/reviews?show=coding" : "/coding-assignments";
        return mine.stream().filter(h -> apps.containsKey(h.getApplicationId())).map(h -> {
            Application a = apps.get(h.getApplicationId());
            return new com.codewalnut.ats.dto.HomeDtos.Todo(a.getCandidate().getName(), a.getJob().getTitle(), page, "Review");
        }).toList();
    }

    @Transactional
    public View review(AppUser actor, UUID id, ReviewRequest r, String baseUrl) {
        TakeHome h = repository.findById(id).orElseThrow(() -> new NotFoundException("Assignment not found"));
        if (!canReview(actor, h)) {
            throw new AccessDeniedException("Only the reviewer or the hiring team review this");
        }
        if (h.getSubmittedAt() == null) {
            throw new IllegalArgumentException("The candidate hasn't handed in a pull request yet");
        }
        if (r.verdict() != null && !Set.of("HIRE", "MAYBE", "NO_HIRE").contains(r.verdict())) {
            throw new IllegalArgumentException("verdict: HIRE, MAYBE or NO_HIRE");
        }
        if (Boolean.TRUE.equals(r.draft())) {
            if (TakeHome.REVIEWED.equals(h.getStatus())) {
                throw new ConflictException("This review is already saved; update it instead");
            }
            if (!actor.getEmail().equalsIgnoreCase(h.getReviewerEmail())) {
                throw new AccessDeniedException("Only its reviewer keeps an unfinished review");
            }
            h.setReviewDraftJson(write(r));
            repository.saveAndFlush(h);
            return view(actor, h, baseUrl);
        }
        if (r.verdict() == null) {
            throw new IllegalArgumentException("verdict: choose Accepted, Maybe or Rejected");
        }
        if (!StringUtils.hasText(r.reason())) {
            throw new IllegalArgumentException("reason: write the reason for your decision");
        }
        TakeHomeTemplates.Template t = TakeHomeTemplates.of(h.getTemplate());
        Map<String, Integer> scores = new LinkedHashMap<>();
        for (String c : t.rubric()) {
            Integer v = r.scores() == null ? null : r.scores().get(c);
            if (v != null) {
                if (v < 1 || v > 5) {
                    throw new IllegalArgumentException("scores: 1 to 5");
                }
                scores.put(c, v);
            }
        }
        Map<String, String> comments = new LinkedHashMap<>();
        for (String c : t.rubric()) {
            String v = r.comments() == null ? null : r.comments().get(c);
            if (StringUtils.hasText(v)) {
                comments.put(c, v.strip());
            }
        }
        ReviewDetail detail = new ReviewDetail(comments, text(r.good()), text(r.improve()), text(r.ask()), r.reason().strip());
        h.setScoresJson(scores.isEmpty() ? null : write(scores));
        h.setReviewDetailJson(write(detail));
        h.setReviewNotes(inOneText(detail, text(r.notes())));
        h.setReviewDraftJson(null);
        h.setVerdict(r.verdict());
        h.setReviewedBy(actor.getEmail());
        h.setReviewedAt(Instant.now());
        h.setStatus(TakeHome.REVIEWED);
        repository.saveAndFlush(h);
        Application app = applicationRepository.findById(h.getApplicationId()).orElseThrow();
        StringBuilder n = new StringBuilder("💻 ").append(name(actor)).append(" reviewed the coding assignment (").append(t.title()).append(")");
        n.append(": ").append(h.verdictLabel()).append('.');
        if (!scores.isEmpty()) {
            n.append("\n\n");
            scores.forEach((k, v) -> n.append("• ").append(k.split(":")[0]).append(": ").append(v).append("/5")
                    .append(comments.containsKey(k) ? ", " + comments.get(k) : "").append('\n'));
            n.append("Average: ").append(String.format(Locale.ROOT, "%.1f", scores.values().stream().mapToInt(Integer::intValue).average().orElse(0)))
                    .append("/5");
        }
        n.append("\n\n").append(h.workLabel()).append(": ").append(h.getPrUrl());
        if (h.getReviewNotes() != null) {
            n.append("\n\n").append(h.getReviewNotes());
        }
        note(actor, app, n.toString());
        auditService.record(actor, AuditAction.TAKE_HOME_REVIEWED, "Application", app.getId(), Map.of("verdict", String.valueOf(r.verdict())));
        return view(actor, h, baseUrl);
    }

    /** Everything written in the review, one line each, for places that show a single text (team notes, the evaluation sheet). */
    private static String inOneText(ReviewDetail d, String notes) {
        StringBuilder b = new StringBuilder("Reason: ").append(d.reason());
        if (d.good() != null) {
            b.append("\nWhat was good: ").append(d.good());
        }
        if (d.improve() != null) {
            b.append("\nWhat needs improving: ").append(d.improve());
        }
        if (d.ask() != null) {
            b.append("\nAsk in the interview: ").append(d.ask());
        }
        if (notes != null) {
            b.append("\nNotes: ").append(notes);
        }
        return b.toString();
    }

    @Transactional(readOnly = true)
    public JobText job(AppUser actor, UUID id) {
        TakeHome h = repository.findById(id).orElseThrow(() -> new NotFoundException("Assignment not found"));
        if (!canReview(actor, h)) {
            throw new NotFoundException("Assignment not found");
        }
        var job = applicationRepository.findById(h.getApplicationId()).orElseThrow().getJob();
        return new JobText(job.getTitle(), job.getDescription());
    }

    @Transactional
    public View cancel(AppUser actor, UUID id, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        TakeHome h = repository.findById(id).orElseThrow(() -> new NotFoundException("Assignment not found"));
        if (!TakeHome.REVIEWED.equals(h.getStatus())) {
            h.setStatus(TakeHome.CANCELLED);
            repository.saveAndFlush(h);
        }
        return view(actor, h, baseUrl);
    }

    // ---- the candidate (public, by token) ----

    @Transactional
    public PublicView open(String token) {
        TakeHome h = byToken(token);
        if (h.getOpenedAt() == null) {
            h.setOpenedAt(Instant.now());
            if (TakeHome.SENT.equals(h.getStatus())) {
                h.setStatus(TakeHome.OPENED);
            }
            repository.save(h);
        }
        return publicView(h);
    }

    @Transactional
    public PublicView submit(String token, String prUrl, String notes) {
        TakeHome h = byToken(token);
        if (TakeHome.REVIEWED.equals(h.getStatus())) {
            throw new IllegalArgumentException("Your assignment has already been reviewed.");
        }
        String url = prUrl.strip();
        if (!url.matches("(?i)https://(www\\.)?github\\.com/[^\\s/]+/[^\\s/]+/pull/\\d+/?")) {
            throw new IllegalArgumentException("prUrl: paste the link to your pull request, e.g. https://github.com/you/repo/pull/1");
        }
        h.setPrUrl(url);
        h.setCandidateNotes(StringUtils.hasText(notes) ? notes.strip() : null);
        h.setSubmittedAt(Instant.now());
        if (h.getOpenedAt() == null) {
            h.setOpenedAt(h.getSubmittedAt());
        }
        h.setStatus(TakeHome.SUBMITTED);
        repository.save(h);
        codeReviews.handedIn(h);
        auditService.recordAnonymous("candidate", AuditAction.TAKE_HOME_SUBMITTED, Map.of("applicationId", h.getApplicationId()));
        return publicView(h);
    }

    private TakeHome byToken(String token) {
        if (token == null || token.length() > 64) {
            throw new NotFoundException("This link isn't valid.");
        }
        TakeHome h = repository.findByToken(token).orElseThrow(() -> new NotFoundException("This link isn't valid."));
        Application app = applicationRepository.findById(h.getApplicationId()).orElseThrow(() -> new NotFoundException("This link isn't valid."));
        if (TakeHome.CANCELLED.equals(h.getStatus()) || EnumSet.of(Stage.REJECTED, Stage.WITHDRAWN).contains(app.getStage().current())) {
            throw new NotFoundException("This link has expired.");
        }
        return h;
    }

    private PublicView publicView(TakeHome h) {
        Application app = applicationRepository.findById(h.getApplicationId()).orElseThrow();
        TakeHomeTemplates.Template t = TakeHomeTemplates.of(h.getTemplate());
        return new PublicView(first(app.getCandidate().getName()), app.getJob().getTitle(), t.title(), t.brief(), h.getRepoUrl(),
                h.getRevision(), h.getEffortHours(), h.getDueAt(), h.getReviewerGithub(), h.getStatus(), h.getPrUrl(), h.getCandidateNotes(),
                h.getSubmittedAt() != null && h.getSubmittedAt().isAfter(h.getDueAt()));
    }

    // ---- helpers ----

    /** Interviewers and reviewers can be given an assignment to review (ASMT-54). */
    private boolean mayReview(AppUser user) {
        return accessPolicy.has(user, Capability.VIEW_INTERVIEWS) || accessPolicy.has(user, Capability.REVIEW_AI_INTERVIEWS);
    }

    private void requireReviewer(AppUser user) {
        if (!mayReview(user)) {
            accessPolicy.require(user, Capability.VIEW_INTERVIEWS);
        }
    }

    private boolean canReview(AppUser actor, TakeHome h) {
        return accessPolicy.has(actor, Capability.MANAGE_JOBS) || actor.getEmail().equalsIgnoreCase(h.getReviewerEmail());
    }

    private View view(AppUser actor, TakeHome h, String baseUrl) {
        return view(actor, h, baseUrl, codeReviews.summaries(List.of(h)).get(h.getId()), null);
    }

    private View view(AppUser actor, TakeHome h, String baseUrl, com.codewalnut.ats.dto.CodeReviewDtos.Summary read, Match match) {
        Application app = applicationRepository.findById(h.getApplicationId()).orElseThrow();
        TakeHomeTemplates.Template t = TakeHomeTemplates.of(h.getTemplate());
        boolean team = accessPolicy.has(actor, Capability.MANAGE_JOBS);
        String reviewerName = h.getReviewerEmail() == null ? null : members.activeUsers().stream()
                .filter(u -> u.getEmail().equalsIgnoreCase(h.getReviewerEmail())).map(TakeHomeService::name).findFirst().orElse(h.getReviewerEmail());
        boolean late = h.getSubmittedAt() == null && Instant.now().isAfter(h.getDueAt())
                && !TakeHome.CANCELLED.equals(h.getStatus());
        return new View(h.getId(), app.getId(), app.getJob().getId(), app.getJob().getTitle(), app.getCandidate().getName(), t.key(), t.title(),
                h.getRepoUrl(), h.getRevision(), h.getEffortHours(), h.getDueAt(), reviewerName, h.getReviewerEmail(), h.getStatus(),
                late ? "Past the deadline" : label(h), h.getSentAt(), h.getOpenedAt(), h.getSubmittedAt(), h.getPrUrl(),
                h.getCandidateNotes(), t.rubric(), read(h.getScoresJson()), h.getReviewNotes(), h.getVerdict(), h.getReviewedBy(),
                h.getReviewedAt(), team && !h.isOutside() ? baseUrl + "assignment/" + h.getToken() : null,
                canReview(actor, h) && h.getSubmittedAt() != null && !TakeHome.CANCELLED.equals(h.getStatus()),
                read(h.getReviewDetailJson(), ReviewDetail.class),
                actor.getEmail().equalsIgnoreCase(h.getReviewerEmail()) ? read(h.getReviewDraftJson(), ReviewRequest.class) : null, h.isOutside(),
                read, match);
    }

    private static String label(TakeHome h) {
        return switch (h.getStatus()) {
            case TakeHome.OPENED -> "Opened";
            case TakeHome.SUBMITTED -> h.workLabel() + " handed in · to review";
            case TakeHome.REVIEWED -> "Reviewed";
            case TakeHome.CANCELLED -> "Cancelled";
            default -> "Sent";
        };
    }

    private void note(AppUser actor, Application app, String body) {
        messageRepository.save(Message.builder().application(app).channel(MessageChannel.TEAM).authorType(MessageAuthorType.STAFF)
                .authorEmail(actor.getEmail()).authorName(name(actor)).body(body).emailed(false).build());
    }

    private <T> T read(String json, Class<T> type) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static String text(String s) {
        return StringUtils.hasText(s) ? s.strip() : null;
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<String, Integer> read(String json) {
        if (json == null) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Integer>>() {});
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }

    private static String name(AppUser u) {
        return u.getName() == null || u.getName().isBlank() ? u.getEmail() : u.getName();
    }

    private static String first(String name) {
        return name == null || name.isBlank() ? "there" : name.strip().split("\\s+")[0];
    }

    /** Which of these applications have been sent a coding assignment. */
    @Transactional(readOnly = true)
    public java.util.Set<UUID> sentTo(java.util.Collection<UUID> applicationIds) {
        return applicationIds.isEmpty() ? java.util.Set.of() : repository.findByApplicationIdIn(applicationIds).stream()
                .filter(h -> !TakeHome.CANCELLED.equals(h.getStatus()) && !h.isUnanswered()).map(TakeHome::getApplicationId)
                .collect(java.util.stream.Collectors.toSet());
    }

    /** For the hiring brief: (sent, submitted, waiting for review) for these applications. */
    @Transactional(readOnly = true)
    public int[] counts(java.util.Collection<UUID> applicationIds) {
        if (applicationIds.isEmpty()) {
            return new int[] {0, 0, 0};
        }
        List<TakeHome> all = repository.findByApplicationIdIn(applicationIds).stream()
                .filter(h -> !TakeHome.CANCELLED.equals(h.getStatus())).toList();
        return new int[] {all.size(), (int) all.stream().filter(h -> h.getSubmittedAt() != null).count(),
                (int) all.stream().filter(h -> TakeHome.SUBMITTED.equals(h.getStatus())).count()};
    }

}
