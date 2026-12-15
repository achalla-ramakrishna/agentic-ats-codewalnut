package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.dto.AiReviewDtos.AssignRequest;
import com.codewalnut.ats.dto.AiReviewDtos.AssignResult;
import com.codewalnut.ats.dto.AiReviewDtos.Reviewer;
import com.codewalnut.ats.repository.AiInterviewVerdictRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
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
 * Named, non-overlapping review lists (AINT-39): the hiring team assigns completed AI interviews to a reviewer, who
 * then sees only theirs (and unassigned ones), and is emailed the list with links. Also the opening's must-haves and
 * nice-to-haves that reviewers judge answers against.
 */
@Service
@RequiredArgsConstructor
public class ReviewAssignmentService {

    private final AssessmentInviteRepository inviteRepository;
    private final AiInterviewVerdictRepository verdictRepository;
    private final JobOpeningRepository jobRepository;
    private final Members members;
    private final MailClient mailClient;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    /** Everyone who reviews AI interviews, with how many are on their list to review and how many they've reviewed. */
    @Transactional(readOnly = true)
    public List<Reviewer> reviewers(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        List<AssessmentInvite> assigned = interviews().stream().filter(i -> i.getAssignedReviewerEmail() != null).toList();
        Set<String> decided = decided(assigned);
        return members.activeUsers().stream()
                .filter(u -> u.isActive() && accessPolicy.has(u, Capability.REVIEW_AI_INTERVIEWS))
                .map(u -> {
                    List<AssessmentInvite> mine = assigned.stream()
                            .filter(i -> i.getAssignedReviewerEmail().equalsIgnoreCase(u.getEmail())).toList();
                    int reviewed = (int) mine.stream().filter(i -> decided.contains(key(i.getId(), u.getEmail()))).count();
                    return new Reviewer(name(u), u.getEmail(), mine.size() - reviewed, reviewed);
                })
                .sorted(Comparator.comparing(Reviewer::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Assigns (or, with no reviewer, unassigns) the ticked interviews, or the next {count} waiting, oldest first. */
    @Transactional
    public AssignResult assign(AppUser actor, AssignRequest request, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        AppUser reviewer = null;
        if (request.reviewerEmail() != null && !request.reviewerEmail().isBlank()) {
            reviewer = members.activeUsers().stream()
                    .filter(u -> u.isActive() && u.getEmail().equalsIgnoreCase(request.reviewerEmail().strip())
                            && accessPolicy.has(u, Capability.REVIEW_AI_INTERVIEWS))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "reviewerEmail: not someone who reviews AI interviews (give them the AI interview reviewer or Hiring manager role)"));
        }
        List<AssessmentInvite> chosen;
        if (request.inviteIds() != null && !request.inviteIds().isEmpty()) {
            Set<UUID> ids = new HashSet<>(request.inviteIds());
            chosen = interviews().stream().filter(i -> ids.contains(i.getId())).toList();
        } else if (request.count() != null) {
            Set<String> decided = decided(interviews());
            chosen = interviews().stream()
                    .filter(i -> i.getStatus() == AssessmentInvite.Status.SUBMITTED && i.getAssignedReviewerEmail() == null)
                    .filter(i -> request.jobId() == null || i.getApplication().getJob().getId().equals(request.jobId()))
                    .filter(i -> decided.stream().noneMatch(k -> k.startsWith(i.getId() + ":")))
                    .sorted(Comparator.comparing(AssessmentInvite::getSubmittedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                    .limit(request.count())
                    .toList();
        } else {
            throw new IllegalArgumentException("Tick interviews, or say how many to assign");
        }
        Instant now = Instant.now();
        for (AssessmentInvite i : chosen) {
            i.setAssignedReviewerEmail(reviewer == null ? null : reviewer.getEmail());
            i.setAssignedAt(reviewer == null ? null : now);
        }
        inviteRepository.saveAll(chosen);
        auditService.record(actor, AuditAction.AI_INTERVIEW_ASSIGNED, "AppUser", reviewer == null ? null : reviewer.getId(),
                Map.of("count", chosen.size(), "to", reviewer == null ? "nobody" : reviewer.getEmail()));
        String emailed = null;
        if (reviewer != null && request.email() && !chosen.isEmpty() && !reviewer.getEmail().equalsIgnoreCase(actor.getEmail())) {
            emailed = email(actor, reviewer, chosen, baseUrl);
        }
        return new AssignResult(chosen.size(), emailed);
    }

    private String email(AppUser actor, AppUser reviewer, List<AssessmentInvite> chosen, String baseUrl) {
        Map<String, List<AssessmentInvite>> byJob = new LinkedHashMap<>();
        chosen.stream().sorted(Comparator.comparing((AssessmentInvite i) -> i.getApplication().getJob().getTitle())
                        .thenComparing(i -> i.getApplication().getCandidate().getName()))
                .forEach(i -> byJob.computeIfAbsent(i.getApplication().getJob().getTitle(), k -> new ArrayList<>()).add(i));
        String first = name(reviewer).strip().split("\\s+")[0];
        StringBuilder b = new StringBuilder("Hi ").append(first).append(",\n\n")
                .append(chosen.size() == 1 ? "One AI interview is" : chosen.size() + " AI interviews are")
                .append(" on your review list in ATS Grove. Each page shows the role's must-haves and nice-to-haves and the ")
                .append("candidate's résumé (projects and experience) next to their answers, code and the AI's review.\n\n");
        byJob.forEach((job, list) -> {
            b.append(job).append(":\n");
            list.forEach(i -> b.append("  • ").append(i.getApplication().getCandidate().getName()).append(" — ")
                    .append(baseUrl).append("ai-reviews/").append(i.getId()).append('\n'));
            b.append('\n');
        });
        b.append("Your full list: ").append(baseUrl).append("ai-reviews\n\nFor each, choose Select for next round, Maybe or ")
                .append("Don't progress, with a line of feedback and any notes for the team.\n\nThanks,\n").append(name(actor));
        String subject = chosen.size() == 1 ? "1 AI interview to review" : chosen.size() + " AI interviews to review";
        try {
            mailClient.send(new MailClient.Email(reviewer.getEmail(), subject, b.toString()));
            return "Emailed " + name(reviewer) + " the list.";
        } catch (CalendarNotConnectedException e) {
            return "Assigned, but your Google account isn't connected, so " + name(reviewer) + " wasn't emailed. Connect Google, then assign again.";
        } catch (CalendarException e) {
            return "Assigned, but the email to " + name(reviewer) + " didn't go: " + e.getMessage();
        }
    }

    /** Sets the opening's must-haves and nice-to-haves (one per line); empty: read them from the description. */
    @Transactional
    public JobRequirements.Split saveRequirements(AppUser actor, UUID jobId, String mustHaves, String niceToHaves) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        JobOpening job = jobRepository.findById(jobId).orElseThrow(() -> new NotFoundException("Opening not found"));
        job.setMustHaves(String.join("\n", JobRequirements.lines(mustHaves)));
        job.setNiceToHaves(String.join("\n", JobRequirements.lines(niceToHaves)));
        if (job.getMustHaves().isEmpty()) {
            job.setMustHaves(null);
        }
        if (job.getNiceToHaves().isEmpty()) {
            job.setNiceToHaves(null);
        }
        jobRepository.save(job);
        auditService.record(actor, AuditAction.JOB_REQUIREMENTS_UPDATED, "JobOpening", jobId, Map.of());
        return JobRequirements.of(job);
    }

    /** The opening's must-haves and nice-to-haves, and what the description alone gives. */
    @Transactional(readOnly = true)
    public Map<String, JobRequirements.Split> requirements(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.VIEW_JOBS);
        JobOpening job = jobRepository.findById(jobId).orElseThrow(() -> new NotFoundException("Opening not found"));
        return Map.of("current", JobRequirements.of(job), "fromDescription", JobRequirements.fromDescription(job.getDescription()));
    }

    private List<AssessmentInvite> interviews() {
        return inviteRepository.findByAssessmentCategoryOrderBySentAtDesc(Assessment.Category.INTERVIEW).stream()
                .filter(i -> i.getStatus() != AssessmentInvite.Status.CANCELLED).toList();
    }

    private Set<String> decided(List<AssessmentInvite> invites) {
        if (invites.isEmpty()) {
            return Set.of();
        }
        return verdictRepository.findByInviteIdInOrderByCreatedAtAsc(invites.stream().map(AssessmentInvite::getId).toList()).stream()
                .map(v -> key(v.getInviteId(), v.getReviewerEmail())).collect(Collectors.toSet());
    }

    private static String key(UUID inviteId, String email) {
        return inviteId + ":" + email.toLowerCase(Locale.ROOT);
    }

    private static String name(AppUser u) {
        return u.getName() == null || u.getName().isBlank() ? u.getEmail() : u.getName();
    }
}
