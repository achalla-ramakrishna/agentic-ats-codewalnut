package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.HandsOnTemplate;
import com.codewalnut.ats.client.InterviewAgent;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.HandsOnAssignment;
import com.codewalnut.ats.domain.HandsOnSession;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.domain.Message;
import com.codewalnut.ats.domain.MessageAuthorType;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.dto.HandsOnDtos.AskRequest;
import com.codewalnut.ats.dto.HandsOnDtos.Person;
import com.codewalnut.ats.dto.HandsOnDtos.PublicView;
import com.codewalnut.ats.dto.HandsOnDtos.Result;
import com.codewalnut.ats.dto.HandsOnDtos.Review;
import com.codewalnut.ats.dto.HandsOnDtos.SaveRequest;
import com.codewalnut.ats.dto.HandsOnDtos.ScoreRequest;
import com.codewalnut.ats.dto.HandsOnDtos.Session;
import com.codewalnut.ats.dto.HandsOnDtos.View;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.HandsOnAssignmentRepository;
import com.codewalnut.ats.repository.HandsOnSessionRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ASMT-50: the hands-on coding assignment. The hiring team drafts it from the JD (AI or template) and edits it; the
 * interviewers are emailed to approve it or ask for changes; on a call, an interviewer creates a candidate's private
 * link, the candidate shares their screen and works (AI tools allowed) and hands in their repo; the interviewer scores
 * the rubric, which becomes a team note. Advisory: nobody is moved by it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HandsOnService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final HandsOnAssignmentRepository assignmentRepository;
    private final HandsOnSessionRepository sessionRepository;
    private final JobOpeningRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final MessageRepository messageRepository;
    private final InterviewAgent agent;
    private final MailClient mailClient;
    private final Members members;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    // ------------------------------------------------------------------ staff

    /** The opening's assignment, or null when none has been drafted yet. */
    @Transactional(readOnly = true)
    public View forJob(AppUser actor, UUID jobId, String baseUrl) {
        requireSee(actor);
        return assignmentRepository.findByJobId(jobId).map(a -> view(actor, a, baseUrl)).orElse(null);
    }

    @Transactional(readOnly = true)
    public View get(AppUser actor, UUID id, String baseUrl) {
        requireSee(actor);
        return view(actor, find(id), baseUrl);
    }

    /** Drafts (or redrafts) the opening's assignment from its JD: by the AI when set up, else the role's template. */
    @Transactional
    public View draft(AppUser actor, UUID jobId, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        JobOpening job = jobRepository.findById(jobId).orElseThrow(() -> new NotFoundException("Opening not found"));
        JobRequirements.Split req = JobRequirements.of(job);
        InterviewAgent.Job j = new InterviewAgent.Job(job.getTitle(), job.getDescription());
        InterviewAgent.HandsOnDraft d;
        boolean ai = agent.usesAi();
        try {
            // The Imagineer (IIT MTech) exercise is hand-written; no AI call needed.
            d = HandsOnTemplate.imagineer(j) ? HandsOnTemplate.draft(j, req.mustHaves()) : agent.handsOn(j, req.mustHaves(), req.niceToHaves());
            ai = ai && !HandsOnTemplate.imagineer(j);
        } catch (RuntimeException e) {
            log.warn("Hands-on draft for {} fell back to the template: {}", jobId, e.getMessage());
            d = HandsOnTemplate.draft(j, req.mustHaves());
            ai = false;
        }
        HandsOnAssignment a = assignmentRepository.findByJobId(jobId).orElseGet(() -> HandsOnAssignment.builder()
                .jobId(jobId).createdBy(actor.getEmail()).build());
        a.setTitle(cut(d.title(), 200));
        a.setBrief(d.brief());
        a.setRequirements(lines(d.requirements()));
        a.setOpenQuestions(lines(d.openQuestions()));
        a.setDeliverables(lines(d.deliverables()));
        a.setRubric(lines(d.rubric() == null || d.rubric().isEmpty() ? HandsOnTemplate.RUBRIC : d.rubric()));
        a.setWalkthrough(lines(d.walkthrough() == null || d.walkthrough().isEmpty() ? HandsOnTemplate.WALKTHROUGH : d.walkthrough()));
        a.setMinutes(Math.max(30, Math.min(480, d.minutes() <= 0 ? 90 : d.minutes())));
        a.setDraftedByAi(ai);
        a.setStatus(HandsOnAssignment.DRAFT);
        a.setReviewsJson(null);
        assignmentRepository.saveAndFlush(a);
        auditService.record(actor, AuditAction.HANDS_ON_DRAFTED, "JobOpening", jobId, Map.of("ai", ai));
        return view(actor, a, baseUrl);
    }

    /** Edits it; once changed, the interviewers' earlier answers no longer apply, so it goes back to a draft. */
    @Transactional
    public View save(AppUser actor, UUID id, SaveRequest r, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        HandsOnAssignment a = find(id);
        a.setTitle(r.title().strip());
        a.setBrief(r.brief().strip());
        a.setRequirements(clean(r.requirements()));
        a.setOpenQuestions(clean(r.openQuestions()));
        a.setDeliverables(clean(r.deliverables()));
        a.setRubric(clean(r.rubric()) == null ? lines(HandsOnTemplate.RUBRIC) : clean(r.rubric()));
        a.setWalkthrough(clean(r.walkthrough()));
        a.setMinutes(r.minutes());
        a.setStatus(HandsOnAssignment.DRAFT);
        a.setReviewsJson(null);
        assignmentRepository.saveAndFlush(a);
        auditService.record(actor, AuditAction.HANDS_ON_UPDATED, "JobOpening", a.getJobId(), Map.of());
        return view(actor, a, baseUrl);
    }

    /** Everyone who can interview (to ask to approve, or run a session). */
    @Transactional(readOnly = true)
    public List<Person> interviewers(AppUser actor) {
        requireSee(actor);
        return members.activeUsers().stream()
                .filter(u -> u.isActive() && accessPolicy.has(u, Capability.VIEW_INTERVIEWS))
                .map(u -> new Person(name(u), u.getEmail()))
                .sorted(java.util.Comparator.comparing(Person::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Emails the interviewers (from the sender's Gmail) to check the assignment and approve it or ask for changes. */
    @Transactional
    public Result ask(AppUser actor, UUID id, AskRequest r, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        HandsOnAssignment a = find(id);
        JobOpening job = jobRepository.findById(a.getJobId()).orElseThrow();
        List<AppUser> people = new ArrayList<>();
        for (String email : r.emails()) {
            AppUser u = members.activeUsers().stream().filter(x -> x.isActive() && x.getEmail().equalsIgnoreCase(email.strip())
                            && accessPolicy.has(x, Capability.VIEW_INTERVIEWS)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("emails: " + email + " isn't someone who interviews"));
            if (people.stream().noneMatch(p -> p.getId().equals(u.getId()))) {
                people.add(u);
            }
        }
        a.setAsked(String.join(",", people.stream().map(AppUser::getEmail).toList()));
        a.setStatus(HandsOnAssignment.IN_REVIEW);
        assignmentRepository.saveAndFlush(a);
        auditService.record(actor, AuditAction.HANDS_ON_SENT_FOR_APPROVAL, "JobOpening", a.getJobId(),
                Map.of("to", people.stream().map(AppUser::getEmail).toList()));
        List<String> sent = new ArrayList<>();
        List<String> notSent = new ArrayList<>();
        for (AppUser u : people) {
            if (u.getEmail().equalsIgnoreCase(actor.getEmail())) {
                continue;
            }
            try {
                mailClient.send(new MailClient.Email(u.getEmail(), "Please check the hands-on assignment for " + job.getTitle(),
                        askBody(actor, u, a, job, baseUrl)));
                sent.add(name(u));
            } catch (CalendarNotConnectedException e) {
                return new Result(view(actor, a, baseUrl), "Saved, but your Google account isn't connected, so the email didn't go. "
                        + "Connect Google, then ask again.");
            } catch (CalendarException e) {
                notSent.add(name(u) + " (" + e.getMessage() + ")");
            }
        }
        String message = (sent.isEmpty() ? "Sent for approval." : "Emailed " + String.join(" and ", sent) + " to approve it.")
                + (notSent.isEmpty() ? "" : " Not emailed: " + String.join("; ", notSent) + ".");
        return new Result(view(actor, a, baseUrl), message);
    }

    private String askBody(AppUser actor, AppUser to, HandsOnAssignment a, JobOpening job, String baseUrl) {
        StringBuilder b = new StringBuilder("Hi ").append(first(to)).append(",\n\n")
                .append("Every hire for ").append(job.getTitle()).append(" now does a hands-on coding assignment, live with you: ")
                .append("the candidate shares their screen and may use Claude or any AI tool. We judge how well they deliver ")
                .append("quality with AI, not whether they can code without it. Here is the draft; could you check it and ")
                .append("approve it, or say what to change?\n\n")
                .append(a.getTitle()).append(" (").append(a.getMinutes()).append(" minutes)\n\n")
                .append(a.getBrief()).append("\n");
        section(b, "Requirements", a.getRequirements());
        section(b, "Open questions for the candidate", a.getOpenQuestions());
        section(b, "What they hand in", a.getDeliverables());
        section(b, "How you score it (1-5 each)", a.getRubric());
        b.append("\nApprove or ask for changes (you can edit the problem with the team there too): ").append(baseUrl)
                .append("hands-on/").append(a.getId()).append("\n\nOn the call you create the candidate's private link in Grove, ")
                .append("share it, and score the rubric afterwards.\n\nThanks,\n").append(name(actor));
        return b.toString();
    }

    /** An interviewer approves it or asks for changes; the person who asked hears back. */
    @Transactional
    public Result review(AppUser actor, UUID id, String decision, String comment, String baseUrl) {
        accessPolicy.require(actor, Capability.VIEW_INTERVIEWS);
        HandsOnAssignment a = find(id);
        if (asked(a).stream().noneMatch(e -> e.equalsIgnoreCase(actor.getEmail()))) {
            throw new AccessDeniedException("Only the interviewers asked to approve it can approve it");
        }
        List<Review> reviews = new ArrayList<>(reviews(a).stream().filter(x -> !x.email().equalsIgnoreCase(actor.getEmail())).toList());
        String note = comment == null || comment.isBlank() ? null : comment.strip();
        if ("CHANGES".equals(decision) && note == null) {
            throw new IllegalArgumentException("comment: say what to change");
        }
        reviews.add(new Review(actor.getEmail(), name(actor), decision, note, Instant.now()));
        a.setReviewsJson(write(reviews));
        List<String> asked = asked(a);
        boolean changes = reviews.stream().anyMatch(x -> "CHANGES".equals(x.decision()));
        boolean allApproved = !asked.isEmpty() && asked.stream().allMatch(e -> reviews.stream()
                .anyMatch(x -> x.email().equalsIgnoreCase(e) && "APPROVED".equals(x.decision())));
        a.setStatus(changes ? HandsOnAssignment.CHANGES_REQUESTED : allApproved ? HandsOnAssignment.APPROVED : HandsOnAssignment.IN_REVIEW);
        assignmentRepository.saveAndFlush(a);
        auditService.record(actor, AuditAction.HANDS_ON_REVIEWED, "JobOpening", a.getJobId(), Map.of("decision", decision));
        String message = "APPROVED".equals(decision) ? "Thanks, you approved it." : "Thanks, the team will make the changes.";
        String to = a.getCreatedBy();
        if (to != null && !to.equalsIgnoreCase(actor.getEmail())) {
            JobOpening job = jobRepository.findById(a.getJobId()).orElseThrow();
            try {
                mailClient.send(new MailClient.Email(to, ("APPROVED".equals(decision) ? "Approved: " : "Changes asked: ")
                                + "hands-on assignment for " + job.getTitle(),
                        name(actor) + ("APPROVED".equals(decision) ? " approved the hands-on assignment" : " asked for changes to the hands-on assignment")
                                + " for " + job.getTitle() + (note == null ? "." : ":\n\n" + note) + "\n\n" + baseUrl + "hands-on/" + a.getId()));
            } catch (CalendarException e) {
                log.info("Hands-on review email not sent: {}", e.getMessage());
            }
        }
        return new Result(view(actor, a, baseUrl), message);
    }

    /** The candidate's private link for a live session (made once per candidate, then reused). */
    @Transactional
    public Result session(AppUser actor, UUID id, UUID applicationId, String baseUrl) {
        requireRun(actor);
        HandsOnAssignment a = find(id);
        Application app = applicationRepository.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found"));
        if (!app.getJob().getId().equals(a.getJobId())) {
            throw new IllegalArgumentException("applicationId: not a candidate for this opening");
        }
        HandsOnSession s = sessionRepository.findByAssignmentIdAndApplicationId(id, applicationId).orElse(null);
        if (s == null) {
            byte[] bytes = new byte[24];
            RANDOM.nextBytes(bytes);
            s = sessionRepository.saveAndFlush(HandsOnSession.builder()
                    .token(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes))
                    .assignmentId(id).applicationId(applicationId).createdBy(actor.getEmail()).build());
            auditService.record(actor, AuditAction.HANDS_ON_SESSION_CREATED, "Application", applicationId, Map.of("assignmentId", id));
        }
        String message = "Link ready for " + app.getCandidate().getName() + ". Share it on the call and ask them to share their screen."
                + (HandsOnAssignment.APPROVED.equals(a.getStatus()) ? "" : " (The interviewers haven't approved this assignment yet.)");
        return new Result(view(actor, a, baseUrl), message);
    }

    /** The interviewer's scores (1-5 per rubric line), notes and verdict; posted as a team note. */
    @Transactional
    public Result score(AppUser actor, String token, ScoreRequest r, String baseUrl) {
        requireRun(actor);
        HandsOnSession s = sessionRepository.findById(token).orElseThrow(() -> new NotFoundException("Session not found"));
        HandsOnAssignment a = find(s.getAssignmentId());
        List<String> rubric = JobRequirements.lines(a.getRubric());
        Map<String, Integer> scores = new LinkedHashMap<>();
        for (String criterion : rubric) {
            Integer v = r.scores().get(criterion);
            if (v != null) {
                scores.put(criterion, v);
            }
        }
        s.setScoresJson(scores.isEmpty() ? null : write(scores));
        s.setInterviewerNotes(r.notes() == null || r.notes().isBlank() ? null : r.notes().strip());
        s.setVerdict(r.verdict());
        s.setScoredBy(actor.getEmail());
        s.setScoredAt(Instant.now());
        sessionRepository.saveAndFlush(s);
        Application app = applicationRepository.findById(s.getApplicationId()).orElseThrow();
        StringBuilder note = new StringBuilder("💻 ").append(name(actor)).append(" scored the hands-on assignment (")
                .append(a.getTitle()).append(")");
        if (r.verdict() != null) {
            note.append(": ").append(switch (r.verdict()) {
                case "HIRE" -> "Hire";
                case "MAYBE" -> "Maybe";
                default -> "No hire";
            });
        }
        note.append('.');
        if (!scores.isEmpty()) {
            note.append("\n\n");
            scores.forEach((k, v) -> note.append("• ").append(k.split(":")[0]).append(": ").append(v).append("/5\n"));
            note.append("Average: ").append(String.format(Locale.ROOT, "%.1f", scores.values().stream().mapToInt(Integer::intValue).average().orElse(0)))
                    .append("/5");
        }
        if (s.getRepoUrl() != null) {
            note.append("\n\nRepo: ").append(s.getRepoUrl());
        }
        if (s.getInterviewerNotes() != null) {
            note.append("\n\n").append(s.getInterviewerNotes());
        }
        messageRepository.save(Message.builder().application(app).channel(MessageChannel.TEAM).authorType(MessageAuthorType.STAFF)
                .authorEmail(actor.getEmail()).authorName(name(actor)).body(note.toString()).emailed(false).build());
        auditService.record(actor, AuditAction.HANDS_ON_SCORED, "Application", app.getId(), Map.of("verdict", String.valueOf(r.verdict())));
        return new Result(view(actor, a, baseUrl), "Saved. It's in " + app.getCandidate().getName() + "'s team notes.");
    }

    // ------------------------------------------------------------------ the candidate (public, by token)

    @Transactional
    public PublicView open(String token) {
        HandsOnSession s = session(token);
        if (s.getOpenedAt() == null) {
            s.setOpenedAt(Instant.now());
            sessionRepository.save(s);
        }
        return publicView(s);
    }

    @Transactional
    public PublicView submit(String token, String repoUrl, String notes) {
        HandsOnSession s = session(token);
        String url = repoUrl.strip();
        if (!url.matches("(?i)https://[^\\s]+")) {
            throw new IllegalArgumentException("repoUrl: paste the https:// link to your repository");
        }
        s.setRepoUrl(url);
        s.setCandidateNotes(notes == null || notes.isBlank() ? null : notes.strip());
        s.setSubmittedAt(Instant.now());
        sessionRepository.save(s);
        auditService.recordAnonymous("candidate", AuditAction.HANDS_ON_SUBMITTED, Map.of("applicationId", s.getApplicationId()));
        return publicView(s);
    }

    private HandsOnSession session(String token) {
        if (token == null || token.length() > 64) {
            throw new NotFoundException("This link isn't valid.");
        }
        HandsOnSession s = sessionRepository.findById(token).orElseThrow(() -> new NotFoundException("This link isn't valid."));
        Application app = applicationRepository.findById(s.getApplicationId()).orElseThrow(() -> new NotFoundException("This link isn't valid."));
        if (EnumSet.of(Stage.REJECTED, Stage.WITHDRAWN).contains(app.getStage().current())) {
            throw new NotFoundException("This link has expired.");
        }
        return s;
    }

    private PublicView publicView(HandsOnSession s) {
        HandsOnAssignment a = find(s.getAssignmentId());
        Application app = applicationRepository.findById(s.getApplicationId()).orElseThrow();
        String name = app.getCandidate().getName();
        return new PublicView(name == null || name.isBlank() ? "" : name.strip().split("\\s+")[0], app.getJob().getTitle(),
                a.getTitle(), a.getBrief(), JobRequirements.lines(a.getRequirements()), JobRequirements.lines(a.getOpenQuestions()),
                JobRequirements.lines(a.getDeliverables()), a.getMinutes(), s.getSubmittedAt() != null, s.getRepoUrl(), s.getCandidateNotes());
    }

    // ------------------------------------------------------------------ helpers

    private View view(AppUser actor, HandsOnAssignment a, String baseUrl) {
        JobOpening job = jobRepository.findById(a.getJobId()).orElseThrow();
        Map<String, AppUser> byEmail = new LinkedHashMap<>();
        members.activeUsers().forEach(u -> byEmail.put(u.getEmail().toLowerCase(Locale.ROOT), u));
        List<Person> asked = asked(a).stream().map(e -> {
            AppUser u = byEmail.get(e.toLowerCase(Locale.ROOT));
            return new Person(u == null ? e : name(u), e);
        }).toList();
        boolean run = accessPolicy.has(actor, Capability.VIEW_INTERVIEWS) || accessPolicy.has(actor, Capability.MANAGE_JOBS);
        List<Session> sessions = run ? sessionRepository.findByAssignmentIdOrderByCreatedAtDesc(a.getId()).stream().map(s -> {
            Application app = applicationRepository.findById(s.getApplicationId()).orElse(null);
            return new Session(s.getToken(), s.getApplicationId(), app == null ? "?" : app.getCandidate().getName(),
                    baseUrl + "hands-on/do/" + s.getToken(), s.getCreatedAt(), s.getOpenedAt(), s.getSubmittedAt(), s.getRepoUrl(),
                    s.getCandidateNotes(), scores(s.getScoresJson()), s.getInterviewerNotes(), s.getVerdict(), s.getScoredBy(), s.getScoredAt());
        }).toList() : List.of();
        return new View(a.getId(), a.getJobId(), job.getTitle(), a.getTitle(), a.getBrief(), JobRequirements.lines(a.getRequirements()),
                JobRequirements.lines(a.getOpenQuestions()), JobRequirements.lines(a.getDeliverables()), a.getMinutes(),
                JobRequirements.lines(a.getRubric()), JobRequirements.lines(a.getWalkthrough()), a.getStatus(), label(a.getStatus()),
                a.isDraftedByAi(), asked, reviews(a), sessions, accessPolicy.has(actor, Capability.MANAGE_JOBS), run,
                accessPolicy.has(actor, Capability.VIEW_INTERVIEWS) && asked(a).stream().anyMatch(e -> e.equalsIgnoreCase(actor.getEmail())),
                a.getUpdatedAt());
    }

    private static String label(String status) {
        return switch (status) {
            case HandsOnAssignment.IN_REVIEW -> "Waiting for the interviewers";
            case HandsOnAssignment.APPROVED -> "Approved by the interviewers";
            case HandsOnAssignment.CHANGES_REQUESTED -> "Changes asked";
            default -> "Draft";
        };
    }

    private HandsOnAssignment find(UUID id) {
        return assignmentRepository.findById(id).orElseThrow(() -> new NotFoundException("Assignment not found"));
    }

    private void requireSee(AppUser actor) {
        if (!accessPolicy.has(actor, Capability.VIEW_INTERVIEWS)) {
            accessPolicy.require(actor, Capability.MANAGE_JOBS);
        }
    }

    private void requireRun(AppUser actor) {
        if (!accessPolicy.has(actor, Capability.VIEW_INTERVIEWS) && !accessPolicy.has(actor, Capability.MANAGE_JOBS)) {
            throw new AccessDeniedException("Only interviewers and the hiring team run hands-on sessions");
        }
    }

    private static List<String> asked(HandsOnAssignment a) {
        return a.getAsked() == null || a.getAsked().isBlank() ? List.of() : List.of(a.getAsked().split(","));
    }

    private List<Review> reviews(HandsOnAssignment a) {
        if (a.getReviewsJson() == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(a.getReviewsJson(), new TypeReference<List<Review>>() {});
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private Map<String, Integer> scores(String json) {
        if (json == null) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Integer>>() {});
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void section(StringBuilder b, String heading, String lines) {
        List<String> items = JobRequirements.lines(lines);
        if (items.isEmpty()) {
            return;
        }
        b.append('\n').append(heading).append(":\n");
        items.forEach(i -> b.append("  • ").append(i).append('\n'));
    }

    private static String lines(List<String> items) {
        return items == null ? null : String.join("\n", items.stream().filter(s -> s != null && !s.isBlank()).map(String::strip).toList());
    }

    private static String clean(String text) {
        List<String> l = JobRequirements.lines(text);
        return l.isEmpty() ? null : String.join("\n", l);
    }

    private static String cut(String s, int max) {
        return s == null ? "Hands-on assignment" : s.length() > max ? s.substring(0, max) : s;
    }

    private static String name(AppUser u) {
        return u.getName() == null || u.getName().isBlank() ? u.getEmail() : u.getName();
    }

    private static String first(AppUser u) {
        return name(u).strip().split("\\s+")[0];
    }
}
