package com.codewalnut.ats.service;

import com.codewalnut.ats.bank.TakeHomeTemplates;
import com.codewalnut.ats.client.InterviewAgent;
import com.codewalnut.ats.client.ResumeInsight;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.CandidateDocument;
import com.codewalnut.ats.domain.CandidateInsight;
import com.codewalnut.ats.domain.DocumentKind;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.CodeReviewDtos;
import com.codewalnut.ats.dto.InterviewPackDtos.AiInterview;
import com.codewalnut.ats.dto.InterviewPackDtos.Coding;
import com.codewalnut.ats.dto.InterviewPackDtos.EarlierInterview;
import com.codewalnut.ats.dto.InterviewPackDtos.Opinion;
import com.codewalnut.ats.dto.InterviewPackDtos.Pack;
import com.codewalnut.ats.dto.InterviewPackDtos.Readiness;
import com.codewalnut.ats.dto.InterviewPackDtos.RecordingRequest;
import com.codewalnut.ats.dto.InterviewPackDtos.Resume;
import com.codewalnut.ats.dto.InterviewPackDtos.Score;
import com.codewalnut.ats.dto.InterviewPackDtos.Verdict;
import com.codewalnut.ats.repository.AiInterviewVerdictRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.repository.CandidateInsightRepository;
import com.codewalnut.ats.repository.InterviewFeedbackRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * INT-46: the candidate pack for one interview: the résumé, the AI interviews and their reviews, the coding pull request
 * and its review, and earlier interviews with their recordings. Open to the people on that interview and to staff who
 * see candidates; for everyone else, the candidate included, it doesn't exist. The page never carries the candidate's phone,
 * email or salary (INT-08; the interviewers' email has the address, INT-58), so nothing is copied here from the team's notes,
 * which may hold them.
 */
@Service
@RequiredArgsConstructor
public class InterviewPackService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).withZone(ZoneId.of("Asia/Kolkata"));

    private final InterviewRepository interviewRepository;
    private final InterviewFeedbackRepository feedbackRepository;
    private final ApplicationRepository applicationRepository;
    private final AssessmentInviteRepository inviteRepository;
    private final AiInterviewVerdictRepository verdictRepository;
    private final TakeHomeRepository takeHomeRepository;
    private final CandidateDocumentRepository documentRepository;
    private final CandidateInsightRepository insightRepository;
    private final ResumeIntelligenceService resumes;
    private final InterviewReviews reviews;
    private final AiReviewAccess aiReviewAccess;
    private final InterviewPanels panels;
    private final InterviewVisibility visibility;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final CodeReviewService codeReviews;
    private final InterviewCopies copies;

    @Transactional(readOnly = true)
    public Pack pack(AppUser actor, UUID interviewId) {
        Interview i = visible(actor, interviewId);
        Application app = i.getApplication();
        return new Pack(i.getId(), app.getCandidate().getName(), app.getJob().getId(), app.getJob().getTitle(), i.getRound(), i.getStatus(),
                i.getStartAt(), i.getEndAt(), i.getMeetLink(), missing(app, i.getRound()), resume(app), aiInterviews(actor, app), coding(app),
                earlier(actor, i), i.getRecordingUrl(), i.getTranscript(), canEditRecording(actor, i));
    }

    /** The résumé file, for the people on the interview. Audited like any other download. */
    @Transactional(readOnly = true)
    public CandidateDocument resumeFile(AppUser actor, UUID interviewId) {
        Interview i = visible(actor, interviewId);
        var info = resumeInfo(i.getApplication().getCandidate().getId());
        CandidateDocument doc = info == null ? null : documentRepository.findById(info.getId()).orElse(null);
        if (doc == null) {
            throw new NotFoundException("No résumé on file for this candidate");
        }
        auditService.record(actor, AuditAction.DOCUMENT_DOWNLOADED, "Candidate", doc.getCandidateId(),
                Map.of("documentId", doc.getId(), "kind", doc.getKind(), "interview", interviewId));
        doc.getData();
        return doc;
    }

    /** INT-47: what's still missing for each candidate, shown before an interview is booked. */
    @Transactional(readOnly = true)
    public List<Readiness> readiness(AppUser actor, Collection<UUID> applicationIds, InterviewRound round) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        if (applicationIds.size() > 200) {
            throw new IllegalArgumentException("applicationIds: at most 200 at a time");
        }
        List<String> copied = copies.of(actor).stream().map(u -> StringUtils.hasText(u.getName()) ? u.getName() : u.getEmail()).toList();
        return applicationRepository.findAllById(applicationIds).stream()
                .map(a -> new Readiness(a.getId(), a.getCandidate().getName(), has(a), missing(a, round), copied)).toList();
    }

    /** INT-48: the recording link and transcript of an interview; anyone on it or the hiring team adds them. */
    @Transactional
    public Pack saveRecording(AppUser actor, UUID interviewId, RecordingRequest request) {
        Interview i = visible(actor, interviewId);
        if (!canEditRecording(actor, i)) {
            throw new AccessDeniedException("Only the interviewers or the hiring team add the recording");
        }
        String url = StringUtils.hasText(request.recordingUrl()) ? request.recordingUrl().strip() : null;
        if (url != null && !url.matches("(?i)https://[^\\s/]+\\.[^\\s]+")) {
            throw new IllegalArgumentException("recordingUrl: paste the recording's https:// share link");
        }
        i.setRecordingUrl(url);
        i.setTranscript(StringUtils.hasText(request.transcript()) ? request.transcript().strip() : null);
        interviewRepository.save(i);
        auditService.record(actor, AuditAction.INTERVIEW_RECORDING_SAVED, "Interview", interviewId,
                Map.of("link", url != null, "transcript", i.getTranscript() != null));
        return pack(actor, interviewId);
    }

    /** What the pack lacks, in words. The 15 minute call and interviews without a round only expect a résumé. */
    List<String> missing(Application app, InterviewRound round) {
        List<String> out = new ArrayList<>();
        if (!hasResume(app)) {
            out.add("Résumé");
        }
        if (round == null || round == InterviewRound.SCREENING) {
            return out;
        }
        if (submitted(app).isEmpty()) {
            out.add("AI interview");
        }
        TakeHome coding = latestCoding(app);
        if (coding == null || !StringUtils.hasText(coding.getPrUrl())) {
            out.add("Coding pull request");
        } else if (!TakeHome.REVIEWED.equals(coding.getStatus()) && codeReview(coding) == null) {
            out.add("Coding review");
        }
        if (round == InterviewRound.HR && !hasInPersonFeedback(app)) {
            out.add("In person interview feedback");
        }
        return out;
    }

    /** INT-57: what the interviewers' email carries, in words. */
    private List<String> has(Application app) {
        List<String> out = new ArrayList<>();
        if (hasResume(app)) {
            out.add("Résumé");
        }
        if (!submitted(app).isEmpty()) {
            out.add("AI interview");
        }
        TakeHome coding = latestCoding(app);
        if (coding != null && StringUtils.hasText(coding.getPrUrl())) {
            out.add("Coding pull request");
            if (codeReview(coding) != null) {
                out.add("AI code review");
            }
        }
        return out;
    }

    /** The AI's finished reading of the work; null when there is no score sheet yet. */
    private CodeReviewDtos.Summary codeReview(TakeHome h) {
        CodeReviewDtos.Summary s = codeReviews.summaries(List.of(h)).get(h.getId());
        return s == null || s.score() == null ? null : s;
    }

    /**
     * INT-57: what one interviewer is sent about the candidate: only what that person may also open on the interview's page.
     * file, work: null when there is none; codeReview: only when the score sheet is finished.
     */
    record Brief(CandidateDocument file, List<AiInterview> aiInterviews, Coding coding, TakeHome work, CodeReviewDtos.Summary codeReview) {}

    /** The caller made sure that this person is on the interview. */
    Brief brief(AppUser interviewer, Interview i) {
        Application app = i.getApplication();
        var info = resumeInfo(app.getCandidate().getId());
        TakeHome work = latestCoding(app);
        return new Brief(info == null ? null : documentRepository.findById(info.getId()).orElse(null), aiInterviews(interviewer, app), coding(app), work,
                work == null ? null : codeReview(work));
    }

    boolean hasResume(Application app) {
        return resumeInfo(app.getCandidate().getId()) != null;
    }

    // ---- the parts ----

    private Resume resume(Application app) {
        var file = resumeInfo(app.getCandidate().getId());
        ResumeInsight r = resumes.readingOf(app.getId());
        Integer fit = insightRepository.findByApplicationId(app.getId()).map(CandidateInsight::getFitPercent).orElse(null);
        if (file == null && r == null && fit == null) {
            return null;
        }
        return new Resume(file == null ? null : file.getFileName(), fit, r == null ? null : r.headline(), r == null ? null : r.currentRole(),
                r == null ? null : r.education(), r == null || r.skills() == null ? List.of() : r.skills());
    }

    private CandidateDocumentRepository.Info resumeInfo(UUID candidateId) {
        return documentRepository.findByCandidateIdOrderByUploadedAtDesc(candidateId).stream()
                .filter(d -> d.getKind() == DocumentKind.ORIGINAL_RESUME).findFirst().orElse(null);
    }

    private List<AssessmentInvite> submitted(Application app) {
        return inviteRepository.findByApplicationIdOrderBySentAtDesc(app.getId()).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW && i.getStatus() == AssessmentInvite.Status.SUBMITTED)
                .toList();
    }

    private List<AiInterview> aiInterviews(AppUser actor, Application app) {
        return submitted(app).stream().map(i -> {
            InterviewReviews.Stored stored = reviews.read(i);
            InterviewAgent.Review review = stored == null ? null : stored.review();
            List<Verdict> verdicts = verdictRepository.findByInviteIdOrderByCreatedAtAsc(i.getId()).stream()
                    .map(v -> new Verdict(StringUtils.hasText(v.getReviewerName()) ? v.getReviewerName() : v.getReviewerEmail(),
                            v.getDecision().label(), SalaryMentions.strip(v.getFeedback()))).toList();
            return new AiInterview(i.getId(), i.getAssessment().getTitle(), i.getAiScore(), review == null ? null : SalaryMentions.strip(review.summary()),
                    review == null ? List.of() : SalaryMentions.strip(review.strengths()),
                    review == null ? List.of() : SalaryMentions.strip(review.toCheck()), i.getSubmittedAt(), verdicts,
                    aiReviewAccess.of(actor, i) != AiReviewAccess.Level.NONE);
        }).toList();
    }

    /** ASMT-58: the coding work of the candidate of an interview the viewer may open; null when there is none. */
    @Transactional(readOnly = true)
    public TakeHome codingWork(AppUser actor, UUID interviewId) {
        return latestCoding(visible(actor, interviewId).getApplication());
    }

    private TakeHome latestCoding(Application app) {
        return TakeHome.current(takeHomeRepository.findByApplicationIdIn(List.of(app.getId())));
    }

    private Coding coding(Application app) {
        TakeHome h = latestCoding(app);
        if (h == null) {
            return emailed(app);
        }
        boolean reviewed = TakeHome.REVIEWED.equals(h.getStatus());
        JsonNode written = json(h.getReviewDetailJson());
        List<Score> scores = new ArrayList<>();
        JsonNode s = json(h.getScoresJson());
        if (s != null) {
            s.properties().forEach(e -> scores.add(new Score(e.getKey(), e.getValue().asInt(),
                    written == null ? null : written.path("comments").path(e.getKey()).asText(null))));
        }
        return new Coding(TakeHomeTemplates.of(h.getTemplate()).title(),
                reviewed ? "Reviewed" : h.getSubmittedAt() != null ? "Handed in, not reviewed yet" : "Sent, not handed in yet", h.getPrUrl(), h.verdictLabel(),
                scores, written == null ? h.getReviewNotes() : null, h.getReviewedBy(), h.getSubmittedAt(), h.getCandidateNotes(),
                text(written, "reason"), text(written, "good"), text(written, "improve"), text(written, "ask"),
                codeReviews.summaries(List.of(h)).get(h.getId()));
    }

    /** ASMT-56: sent from someone's own mailbox and not answered yet. That isn't "not sent", but there is nothing to open or score. */
    private Coding emailed(Application app) {
        return takeHomeRepository.findByApplicationIdIn(List.of(app.getId())).stream()
                .filter(h -> h.isUnanswered() && !TakeHome.CANCELLED.equals(h.getStatus())).max(Comparator.comparing(TakeHome::getSentAt))
                .map(h -> new Coding(TakeHomeTemplates.of(h.getTemplate()).title(), "Sent by email on " + DAY.format(h.getSentAt()) + ", nothing handed in yet",
                        null, null, List.of(), null, null, null, null, null, null, null, null, null))
                .orElse(null);
    }

    private static String text(JsonNode node, String field) {
        return node == null || !node.hasNonNull(field) ? null : node.get(field).asText();
    }

    private List<EarlierInterview> earlier(AppUser actor, Interview current) {
        String me = actor.getEmail().toLowerCase(Locale.ROOT);
        boolean forHr = accessPolicy.has(actor, Capability.VIEW_CANDIDATES) || accessPolicy.has(actor, Capability.RUN_HR_ROUNDS);
        boolean seesPay = accessPolicy.has(actor, Capability.VIEW_CANDIDATES) || current.getRound() == InterviewRound.HR;
        return interviewRepository.findByApplicationIdOrderByStartAtDesc(current.getApplication().getId()).stream()
                .filter(i -> !i.getId().equals(current.getId()) && i.getStatus() != InterviewStatus.CANCELLED
                        && i.getStartAt().isBefore(current.getStartAt()))
                .map(i -> {
                    List<InterviewFeedback> given = feedbackRepository.findByInterviewIdOrderBySubmittedAtAsc(i.getId()).stream()
                            .filter(f -> !f.isDraft()).toList();
                    // Opinions stay independent: someone who still owes feedback on that interview doesn't read the others' here (INT-26).
                    boolean hide = panels.reviewers(i).contains(me) && given.stream().noneMatch(f -> f.getAuthorEmail().equals(me));
                    return new EarlierInterview(i.getId(), i.getTitle(), i.getRound(), i.getStartAt(),
                            hide ? List.of() : given.stream().map(f -> opinion(f, forHr)).toList(), hide ? given.size() : 0,
                            seesPay || i.getRound() != InterviewRound.HR ? i.getRecordingUrl() : null, // HR talks about salary (INT-08)
                            seesPay || i.getRound() != InterviewRound.HR ? i.getTranscript() : null);
                })
                .filter(e -> !e.feedback().isEmpty() || e.hidden() > 0 || e.recordingUrl() != null || e.transcript() != null)
                .toList();
    }

    private Opinion opinion(InterviewFeedback f, boolean forHr) {
        JsonNode extra = json(f.getDetailJson());
        return new Opinion(StringUtils.hasText(f.getAuthorName()) ? f.getAuthorName() : f.getAuthorEmail(),
                f.getRecommendation() == null ? null : f.getRecommendation().label(), SalaryMentions.strip(f.getStrengths()),
                SalaryMentions.strip(f.getConcerns()), f.getQuestionsAsked(), SalaryMentions.strip(f.getNotes()),
                SalaryMentions.strip(f.getDecisionReason()), forHr && extra != null ? text(extra.path("detail"), "forHr") : null);
    }

    private boolean hasInPersonFeedback(Application app) {
        return interviewRepository.findByApplicationIdOrderByStartAtDesc(app.getId()).stream()
                .filter(i -> i.getRound() == InterviewRound.IN_PERSON && i.getStatus() != InterviewStatus.CANCELLED)
                .anyMatch(i -> feedbackRepository.findByInterviewIdOrderBySubmittedAtAsc(i.getId()).stream()
                        .anyMatch(f -> !f.isDraft() && f.getRecommendation() != null));
    }

    // ---- rules ----

    /** Staff who see candidates, or someone on this interview while it stands. Everyone else gets "not found". */
    private Interview visible(AppUser actor, UUID interviewId) {
        accessPolicy.require(actor, Capability.VIEW_INTERVIEWS);
        Interview i = interviewRepository.findById(interviewId).orElseThrow(() -> new NotFoundException("Interview not found"));
        if (!accessPolicy.has(actor, Capability.VIEW_CANDIDATES)) {
            if (!visibility.sees(actor, i)) {
                throw new NotFoundException("Interview not found");
            }
            if (i.getStatus() == InterviewStatus.CANCELLED) {
                throw new NotFoundException("This interview was cancelled");
            }
        }
        return i;
    }

    private boolean canEditRecording(AppUser actor, Interview i) {
        return accessPolicy.has(actor, Capability.MANAGE_JOBS)
                || InterviewFeedbackService.onPanel(i, actor.getEmail().toLowerCase(Locale.ROOT))
                || visibility.runsHrRound(actor, i.getRound());
    }

    private JsonNode json(String s) {
        if (s == null) {
            return null;
        }
        try {
            return objectMapper.readTree(s);
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
