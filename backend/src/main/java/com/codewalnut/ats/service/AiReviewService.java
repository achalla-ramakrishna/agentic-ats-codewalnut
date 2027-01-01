package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Message;
import com.codewalnut.ats.domain.MessageAuthorType;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.dto.AiReviewDtos.AnswerMark;
import com.codewalnut.ats.dto.AiReviewDtos.Queue;
import com.codewalnut.ats.dto.AiReviewDtos.QueueRow;
import com.codewalnut.ats.dto.AiReviewDtos.ReviewPage;
import com.codewalnut.ats.dto.AiReviewDtos.VerdictBrief;
import com.codewalnut.ats.dto.AiReviewDtos.VerdictRequest;
import com.codewalnut.ats.dto.AiReviewDtos.VerdictView;
import com.codewalnut.ats.dto.MatchDtos.Match;
import com.codewalnut.ats.repository.AiInterviewVerdictRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * People's verdicts on completed AI interviews (AINT-21). A reviewer watches the answers, checks the AI's
 * review, marks answers and says whether the candidate goes to the next round. The verdict is recorded
 * and posted as a team note; moving the candidate stays with the recruiter.
 */
@Service
@RequiredArgsConstructor
public class AiReviewService {

    private static final int MAX_FEEDBACK = 4000;

    private final AssessmentInviteRepository inviteRepository;
    private final AiInterviewVerdictRepository verdictRepository;
    private final MessageRepository messageRepository;
    private final AssessmentInviteService inviteService;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final com.codewalnut.ats.client.MailClient mailClient;
    private final com.codewalnut.ats.security.Members members;
    private final ResumeIntelligenceService resumes;
    private final com.codewalnut.ats.repository.CandidateDocumentRepository documentRepository;
    private final AiReviewAccess access;
    private final BestMatch bestMatch;

    /**
     * Who reviewers' verdicts are emailed to (AINT-37), internal only, never the candidate: a comma-separated list of
     * addresses and/or ADMINS and RECRUITERS (every active person with that role); "-address" leaves someone out.
     * Default: admins and recruiters.
     */
    @org.springframework.beans.factory.annotation.Value("${ats.ai-review.email-to:ADMINS,RECRUITERS}")
    private String emailTo = "ADMINS,RECRUITERS";

    /** Every submitted AI interview: the ones the signed-in person hasn't decided on first, the best match first (ASMT-60). */
    @Transactional(readOnly = true)
    public Queue queue(AppUser actor) {
        accessPolicy.require(actor, Capability.REVIEW_AI_INTERVIEWS);
        // Named lists (AINT-39): an interview assigned to someone else isn't on yours.
        List<AssessmentInvite> done = inviteRepository.findByStatus(AssessmentInvite.Status.SUBMITTED).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW)
                .filter(i -> i.getAssignedReviewerEmail() == null || i.getAssignedReviewerEmail().equalsIgnoreCase(actor.getEmail()))
                .toList();
        Map<UUID, List<AiInterviewVerdict>> verdicts = byInvite(done.stream().map(AssessmentInvite::getId).toList());
        Map<UUID, Match> matches = bestMatch.of(done.stream().map(AssessmentInvite::getApplication).toList());
        String me = actor.getEmail();
        List<QueueRow> rows = done.stream().map(i -> {
            List<AiInterviewVerdict> vs = verdicts.getOrDefault(i.getId(), List.of());
            AiInterviewVerdict.Decision mine = vs.stream().filter(v -> v.getReviewerEmail().equalsIgnoreCase(me))
                    .map(AiInterviewVerdict::getDecision).findFirst().orElse(null);
            var app = i.getApplication();
            boolean assignedToMe = i.getAssignedReviewerEmail() != null;
            return new QueueRow(i.getId(), app.getCandidate().getName(), app.getJob().getId(), app.getJob().getTitle(), app.getStage(),
                    i.getSubmittedAt(), i.getAiScore(), i.getEvaluation(), mine, briefs(vs),
                    assignedToMe ? displayName(i.getAssignedReviewerEmail()) : null, assignedToMe, matches.get(app.getId()));
        }).sorted(Comparator.comparing((QueueRow r) -> r.mine() != null)
                .thenComparing((QueueRow r) -> !r.assignedToMe())
                .thenComparing(QueueRow::match, BestMatch.order())
                .thenComparing(QueueRow::submittedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return new Queue(rows, (int) rows.stream().filter(r -> r.mine() == null).count());
    }

    /** One interview to review: answers with videos, the AI review and the verdicts so far. */
    @Transactional
    public ReviewPage page(AppUser actor, UUID inviteId) {
        return page(actor, inviteId, null);
    }

    private ReviewPage page(AppUser actor, UUID inviteId, String emailResult) {
        // Reviewers, and the hiring team who see candidates (a shared link, AINT-28); only reviewers give verdicts. The
        // candidate's interviewers read it too, without salary (INT-49).
        boolean forInterviewer = requireMayOpen(actor, inviteId) == AiReviewAccess.Level.INTERVIEWER;
        AssessmentInvite invite = submittedInterview(inviteId);
        var app = invite.getApplication();
        List<String> to = !forInterviewer && accessPolicy.has(actor, Capability.REVIEW_AI_INTERVIEWS) ? recipients(actor) : List.of();
        List<VerdictView> verdicts = views(actor, verdictRepository.findByInviteIdOrderByCreatedAtAsc(inviteId));
        com.codewalnut.ats.dto.AssessmentDtos.InviteDetail detail = inviteService.detailOf(invite);
        JobRequirements.Split req = JobRequirements.of(app.getJob());
        return new ReviewPage(invite.getId(), app.getCandidate().getName(), app.getJob().getId(), app.getJob().getTitle(),
                app.getStage(), forInterviewer ? SalaryMentions.strip(detail) : detail,
                forInterviewer ? verdicts.stream().map(AiReviewService::withoutSalary).toList() : verdicts,
                to.isEmpty() ? null : String.join(", ", to), emailResult,
                new com.codewalnut.ats.dto.AiReviewDtos.JobBrief(app.getJob().getTitle(), app.getJob().getDescription(),
                        req.mustHaves(), req.niceToHaves(), req.fromDescription()),
                resumeBrief(app), invite.getAssignedReviewerEmail() == null ? null : displayName(invite.getAssignedReviewerEmail()),
                forInterviewer);
    }

    /**
     * Named lists (AINT-39): a reviewer who only reviews (doesn't see candidates otherwise) can't open or decide on an
     * interview assigned to someone else. The hiring team can still open it, and so can the candidate's interviewer.
     */
    private AiReviewAccess.Level requireMayOpen(AppUser actor, UUID inviteId) {
        if (!accessPolicy.has(actor, Capability.REVIEW_AI_INTERVIEWS) && !accessPolicy.has(actor, Capability.VIEW_INTERVIEWS)) {
            accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        }
        AssessmentInvite invite = inviteService.invite(inviteId);
        AiReviewAccess.Level level = access.of(actor, invite);
        if (level == AiReviewAccess.Level.NONE) {
            if (accessPolicy.has(actor, Capability.REVIEW_AI_INTERVIEWS)) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "This interview is assigned to " + displayName(invite.getAssignedReviewerEmail()));
            }
            accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        }
        return level;
    }

    /** The team's notes may hold what the candidate asked for, so an interviewer gets the feedback only. */
    private static VerdictView withoutSalary(VerdictView v) {
        return new VerdictView(v.reviewerName(), v.reviewerEmail(), v.decision(), v.decisionLabel(), SalaryMentions.strip(v.feedback()),
                v.marks().stream().map(m -> new AnswerMark(m.position(), m.mark(), SalaryMentions.strip(m.note()))).toList(), v.updatedAt(),
                v.mine(), null);
    }

    private String displayName(String email) {
        return members.activeUsers().stream().filter(u -> u.getEmail().equalsIgnoreCase(email)).findFirst()
                .map(u -> u.getName() == null || u.getName().isBlank() ? u.getEmail() : u.getName()).orElse(email);
    }

    /** The candidate's résumé beside their answers (AINT-39): what the AI read from it, and whether the file is there. */
    private com.codewalnut.ats.dto.AiReviewDtos.ResumeBrief resumeBrief(com.codewalnut.ats.domain.Application app) {
        var file = resumeFile(app.getCandidate().getId());
        com.codewalnut.ats.client.ResumeInsight r = resumes.readingOf(app.getId());
        if (file == null && r == null) {
            return null;
        }
        return new com.codewalnut.ats.dto.AiReviewDtos.ResumeBrief(file == null ? null : file.getFileName(),
                r == null ? null : r.headline(), r == null ? null : r.currentRole(), r == null ? null : r.education(),
                r == null || r.skills() == null ? List.of() : r.skills(),
                r == null || r.experience() == null ? List.of() : r.experience(),
                r == null || r.projects() == null ? List.of() : r.projects());
    }

    private com.codewalnut.ats.repository.CandidateDocumentRepository.Info resumeFile(UUID candidateId) {
        return documentRepository.findByCandidateIdOrderByUploadedAtDesc(candidateId).stream()
                .filter(d -> d.getKind() == com.codewalnut.ats.domain.DocumentKind.ORIGINAL_RESUME).findFirst().orElse(null);
    }

    /** The candidate's résumé file, for the reviewer looking at their AI interview (AINT-39). Audited. */
    @Transactional(readOnly = true)
    public com.codewalnut.ats.domain.CandidateDocument resume(AppUser actor, UUID inviteId) {
        requireMayOpen(actor, inviteId);
        AssessmentInvite invite = submittedInterview(inviteId);
        var info = resumeFile(invite.getApplication().getCandidate().getId());
        if (info == null) {
            throw new NotFoundException("No résumé on file for this candidate");
        }
        com.codewalnut.ats.domain.CandidateDocument doc = documentRepository.findById(info.getId())
                .orElseThrow(() -> new NotFoundException("No résumé on file for this candidate"));
        auditService.record(actor, AuditAction.DOCUMENT_DOWNLOADED, "Candidate", doc.getCandidateId(),
                Map.of("documentId", doc.getId(), "kind", doc.getKind(), "aiReview", inviteId));
        doc.getData();
        return doc;
    }

    /** The addresses a verdict is emailed to (ats.ai-review.email-to), without the reviewer's own. */
    private List<String> recipients(AppUser actor) {
        String setting = emailTo == null || emailTo.isBlank() ? "ADMINS,RECRUITERS" : emailTo;
        java.util.Set<com.codewalnut.ats.domain.Role> roles = java.util.EnumSet.noneOf(com.codewalnut.ats.domain.Role.class);
        List<String> addresses = new java.util.ArrayList<>();
        java.util.Set<String> without = new java.util.HashSet<>();
        for (String part : setting.split(",")) {
            String p = part.strip();
            if (p.startsWith("-") && p.contains("@")) {
                without.add(p.substring(1).strip().toLowerCase(java.util.Locale.ROOT));
            } else if (p.equalsIgnoreCase("ADMINS")) {
                roles.add(com.codewalnut.ats.domain.Role.ADMIN);
            } else if (p.equalsIgnoreCase("RECRUITERS")) {
                roles.add(com.codewalnut.ats.domain.Role.RECRUITER);
            } else if (p.contains("@")) {
                addresses.add(p);
            }
        }
        if (!roles.isEmpty()) {
            members.activeUsers().stream()
                    .filter(u -> u.isActive() && u.rolesView().stream().anyMatch(roles::contains))
                    .map(AppUser::getEmail)
                    .forEach(addresses::add);
        }
        return addresses.stream().map(e -> e.toLowerCase(java.util.Locale.ROOT)).distinct()
                .filter(e -> !without.contains(e) && !e.equalsIgnoreCase(actor.getEmail())).toList();
    }

    /** Emails the verdict, feedback, notes and marked answers from the reviewer's Gmail; says what happened. */
    private String emailVerdict(AppUser actor, AssessmentInvite invite, AiInterviewVerdict v, List<AnswerMark> marks) {
        List<String> to = recipients(actor);
        if (to.isEmpty()) {
            return null;
        }
        var app = invite.getApplication();
        String who = actor.getName() == null || actor.getName().isBlank() ? actor.getEmail() : actor.getName();
        StringBuilder b = new StringBuilder("Hi,\n\n").append(who).append(" reviewed ").append(app.getCandidate().getName()).append("'s ")
                .append(invite.getAssessment().getTitle()).append(" for ").append(app.getJob().getTitle()).append(".\n\n")
                .append("Verdict: ").append(v.getDecision().label()).append('\n');
        if (invite.getAiScore() != null) {
            b.append("AI score: ").append(invite.getAiScore()).append('\n');
        }
        if (v.getFeedback() != null) {
            b.append("\nFeedback:\n").append(v.getFeedback()).append('\n');
        }
        if (v.getNotes() != null) {
            b.append("\nNotes for the team (what ").append(who.split("\\s+")[0]).append(" wants next):\n").append(v.getNotes()).append('\n');
        }
        List<AnswerMark> marked = marks.stream().filter(m -> m.mark() != null || m.note() != null).toList();
        if (!marked.isEmpty()) {
            b.append("\nAnswers marked:\n");
            for (AnswerMark m : marked) {
                b.append("  • Question ").append(m.position());
                if (m.mark() != null) {
                    b.append(": ").append(switch (m.mark()) {
                        case "GOOD" -> "Good";
                        case "OK" -> "Okay";
                        default -> "Weak";
                    });
                }
                if (m.note() != null) {
                    b.append(" — ").append(m.note());
                }
                b.append('\n');
            }
        }
        b.append("\nWatch the answers and the full review: ").append(baseUrl()).append("ai-reviews/").append(invite.getId())
                .append("\n\n").append(who);
        b.append("\n\n(Internal: for the hiring team only, not for the candidate.)");
        String subject = "AI interview review: " + app.getCandidate().getName() + " — " + v.getDecision().label();
        List<String> sent = new java.util.ArrayList<>();
        List<String> failed = new java.util.ArrayList<>();
        for (String address : to) {
            try {
                mailClient.send(new com.codewalnut.ats.client.MailClient.Email(address, subject, b.toString()));
                sent.add(address);
            } catch (com.codewalnut.ats.client.CalendarNotConnectedException e) {
                return "Your verdict is saved, but your Google account isn't connected, so the email didn't go. "
                        + "Connect Google, then save again.";
            } catch (com.codewalnut.ats.client.CalendarException e) {
                failed.add(address + " (" + e.getMessage() + ")");
            }
        }
        if (!sent.isEmpty()) {
            auditService.record(actor, AuditAction.AI_INTERVIEW_VERDICT_EMAILED, "AssessmentInvite", invite.getId(),
                    Map.of("to", sent));
        }
        return (sent.isEmpty() ? "Your verdict is saved." : "Emailed your review to " + String.join(", ", sent) + ".")
                + (failed.isEmpty() ? "" : " Not emailed: " + String.join("; ", failed) + ".");
    }

    private static String baseUrl() {
        try {
            return org.springframework.web.servlet.support.ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString();
        } catch (IllegalStateException e) {
            return "/";
        }
    }

    /** Saves the signed-in person's verdict (saving again changes it) and tells the team. */
    @Transactional
    public ReviewPage decide(AppUser actor, UUID inviteId, VerdictRequest request) {
        accessPolicy.require(actor, Capability.REVIEW_AI_INTERVIEWS);
        AssessmentInvite invite = submittedInterview(inviteId);
        String assigned = invite.getAssignedReviewerEmail();
        if (assigned != null && !assigned.equalsIgnoreCase(actor.getEmail())) {
            throw new org.springframework.security.access.AccessDeniedException("This interview is assigned to " + displayName(assigned));
        }
        String feedback = request.feedback() == null ? null : request.feedback().strip();
        if (feedback != null && feedback.length() > MAX_FEEDBACK) {
            throw new IllegalArgumentException("feedback: keep it under " + MAX_FEEDBACK + " characters");
        }
        if (request.decision() != AiInterviewVerdict.Decision.SELECT && (feedback == null || feedback.isEmpty())) {
            throw new IllegalArgumentException("feedback: say briefly why, so the recruiter can tell the candidate's story");
        }
        List<AnswerMark> marks = request.marks() == null ? List.of() : request.marks().stream()
                .filter(m -> m.mark() != null || (m.note() != null && !m.note().isBlank()))
                .map(m -> new AnswerMark(m.position(), m.mark(), m.note() == null || m.note().isBlank() ? null : m.note().strip()))
                .toList();
        AiInterviewVerdict v = verdictRepository.findByInviteIdAndReviewerEmail(inviteId, actor.getEmail()).orElse(null);
        AiInterviewVerdict.Decision before = v == null ? null : v.getDecision();
        if (v == null) {
            v = AiInterviewVerdict.builder().inviteId(inviteId).reviewerEmail(actor.getEmail()).build();
        }
        v.setReviewerName(actor.getName());
        v.setDecision(request.decision());
        v.setFeedback(feedback == null || feedback.isEmpty() ? null : feedback);
        v.setMarksJson(marks.isEmpty() ? null : write(marks));
        String notes = request.notes() == null || request.notes().isBlank() ? null : request.notes().strip();
        v.setNotes(notes);
        verdictRepository.save(v);
        if (before != request.decision()) {
            teamNote(invite, actor, request.decision(), before, feedback, notes);
        }
        String emailed = Boolean.FALSE.equals(request.emailTeam()) ? null : emailVerdict(actor, invite, v, marks);
        auditService.record(actor, AuditAction.AI_INTERVIEW_VERDICT, "AssessmentInvite", inviteId,
                Map.of("decision", request.decision().name(), "changed", before != null));
        return page(actor, inviteId, emailed);
    }

    /** Verdicts per interview, for the opening's ranking. */
    public Map<UUID, List<VerdictBrief>> briefsFor(Collection<UUID> inviteIds) {
        return byInvite(inviteIds).entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> briefs(e.getValue())));
    }

    // ---- helpers ----

    private AssessmentInvite submittedInterview(UUID inviteId) {
        AssessmentInvite invite = inviteService.invite(inviteId);
        if (invite.getAssessment().getCategory() != Assessment.Category.INTERVIEW) {
            throw new NotFoundException("AI interview not found");
        }
        inviteService.finalise(invite);
        if (invite.getStatus() != AssessmentInvite.Status.SUBMITTED) {
            throw new IllegalArgumentException("The candidate hasn't finished this AI interview yet");
        }
        return invite;
    }

    private Map<UUID, List<AiInterviewVerdict>> byInvite(Collection<UUID> inviteIds) {
        if (inviteIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<AiInterviewVerdict>> out = new HashMap<>();
        for (AiInterviewVerdict v : verdictRepository.findByInviteIdInOrderByCreatedAtAsc(inviteIds)) {
            out.computeIfAbsent(v.getInviteId(), k -> new java.util.ArrayList<>()).add(v);
        }
        return out;
    }

    private static List<VerdictBrief> briefs(List<AiInterviewVerdict> vs) {
        return vs.stream().map(v -> new VerdictBrief(name(v), v.getDecision())).toList();
    }

    private List<VerdictView> views(AppUser actor, List<AiInterviewVerdict> vs) {
        return vs.stream().map(v -> new VerdictView(name(v), v.getReviewerEmail(), v.getDecision(), v.getDecision().label(),
                v.getFeedback(), marks(v.getMarksJson()), v.getUpdatedAt(), v.getReviewerEmail().equalsIgnoreCase(actor.getEmail()),
                v.getNotes()))
                .toList();
    }

    private static String name(AiInterviewVerdict v) {
        return v.getReviewerName() == null || v.getReviewerName().isBlank() ? v.getReviewerEmail() : v.getReviewerName();
    }

    private void teamNote(AssessmentInvite invite, AppUser actor, AiInterviewVerdict.Decision decision,
            AiInterviewVerdict.Decision before, String feedback, String notes) {
        String who = actor.getName() == null || actor.getName().isBlank() ? actor.getEmail() : actor.getName();
        String icon = switch (decision) {
            case SELECT -> "✅";
            case HOLD -> "🤔";
            case REJECT -> "❌";
        };
        StringBuilder body = new StringBuilder(icon + " " + who + " reviewed the AI interview: " + decision.label());
        if (before != null) {
            body.append(" (was: ").append(before.label()).append(")");
        }
        body.append('.');
        if (feedback != null && !feedback.isEmpty()) {
            body.append("\n\n").append(feedback);
        }
        if (notes != null) {
            body.append("\n\nNotes for the team: ").append(notes);
        }
        messageRepository.save(Message.builder()
                .application(invite.getApplication())
                .channel(MessageChannel.TEAM)
                .authorType(MessageAuthorType.STAFF)
                .authorEmail(actor.getEmail())
                .authorName(who)
                .body(body.toString())
                .emailed(false)
                .build());
    }

    private List<AnswerMark> marks(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<AnswerMark>>() {});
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
}
