package com.codewalnut.ats.service;

import com.codewalnut.ats.client.BuiltInInterviewAgent;
import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.InterviewAgent;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AssessmentQuestion;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.BankQuestion;
import com.codewalnut.ats.domain.CandidateAccount;
import com.codewalnut.ats.domain.InterviewPhase;
import com.codewalnut.ats.domain.InterviewVideo;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.domain.Message;
import com.codewalnut.ats.domain.MessageAuthorType;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.dto.AiInterviewDtos.CreateInterviewRequest;
import com.codewalnut.ats.dto.AiInterviewDtos.CreateInterviewResult;
import com.codewalnut.ats.dto.AiInterviewDtos.AllInterviews;
import com.codewalnut.ats.dto.AiInterviewDtos.JobInterviews;
import com.codewalnut.ats.dto.AiInterviewDtos.NotTaken;
import com.codewalnut.ats.dto.AiInterviewDtos.OverviewRow;
import com.codewalnut.ats.dto.AiInterviewDtos.RankedCandidate;
import com.codewalnut.ats.dto.AiInterviewDtos.VideoSaved;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.AssessmentQuestionRepository;
import com.codewalnut.ats.repository.AssessmentRepository;
import com.codewalnut.ats.repository.BankQuestionRepository;
import com.codewalnut.ats.repository.InterviewVideoRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * AI interviews (ADR-0030): a test of kind INTERVIEW whose questions run in phases and may be
 * answered on video. This builds one for an opening, stores the videos, prepares and records the
 * agent's review, and ranks an opening's candidates. Everything here is advisory: it ranks and
 * explains; people shortlist.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiInterviewService {

    static final long MAX_VIDEO_BYTES = 60L * 1024 * 1024;
    static final int MAX_REVIEW_ATTEMPTS = 10;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TECH_MCQS = 6;
    private static final int DESIGN_MCQS = 3;

    private final AssessmentRepository assessmentRepository;
    private final AssessmentQuestionRepository questionRepository;
    private final AssessmentInviteRepository inviteRepository;
    private final InterviewVideoRepository videoRepository;
    private final ApplicationRepository applicationRepository;
    private final JobOpeningRepository jobRepository;
    private final BankQuestionRepository bankRepository;
    private final MessageRepository messageRepository;
    private final AssessmentService assessmentService;
    private final AssessmentInviteService inviteService;
    private final InterviewReviews reviews;
    private final VideoStorage storage;
    private final InterviewAgent agent;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher events;
    private final AiReviewService verdicts;
    private final com.codewalnut.ats.repository.AiInterviewVerdictRepository verdictRepository;
    private final InterviewAnswerChecks answerChecks;
    private final com.codewalnut.ats.repository.InterviewCallTurnRepository callTurns;
    private final AiReviewAccess access;

    // ---- building an interview for an opening ----

    /** Drafts a full interview for the opening as a draft test, for a person to check, edit and mark ready. */
    @Transactional
    public CreateInterviewResult create(AppUser actor, CreateInterviewRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        JobOpening job = jobRepository.findById(request.jobId()).orElseThrow(() -> new NotFoundException("Opening not found"));
        InterviewAgent.Job forAgent = new InterviewAgent.Job(job.getTitle(), job.getDescription());
        List<String> notes = new ArrayList<>();
        String text = (job.getTitle() + " " + job.getDescription()).toLowerCase(Locale.ROOT);
        Assessment.Category area = stack(text);
        BankQuestion.Section band = text.matches("(?s).*\\b(senior|lead|architect|principal|staff)\\b.*")
                ? BankQuestion.Section.ADVANCED : BankQuestion.Section.PRACTICAL;
        // A hand-written set (marked answers checked by hand) beats a drafted one where it fits.
        com.codewalnut.ats.bank.InterviewSets.Track track = com.codewalnut.ats.bank.InterviewSets.Track.forOpening(text,
                area == Assessment.Category.JAVA && band == BankQuestion.Section.ADVANCED);
        boolean handWritten = track != null;
        int set = request.questionSet() == null ? 1 : request.questionSet();
        InterviewAgent.Draft draft;
        boolean drafted = !handWritten && agent.usesAi();
        if (handWritten) {
            draft = new InterviewAgent.Draft(track.questions(set));
            notes.add("Used hand-written " + track.label() + " question Set " + com.codewalnut.ats.bank.InterviewSets.setLetter(set)
                    + " (" + track.covers() + "), with what a good answer covers for the reviewers. Edit anything you like.");
        } else {
            try {
                draft = agent.draft(forAgent);
            } catch (CalendarException e) {
                notes.add(e.getMessage() + " The standard question set was used instead — edit it to fit the opening.");
                draft = new BuiltInInterviewAgent().draft(forAgent);
                drafted = false;
            }
        }
        String title = "AI interview — " + job.getTitle() + (handWritten || request.questionSet() != null
                ? " — Set " + com.codewalnut.ats.bank.InterviewSets.setLetter(set) : "");
        Assessment a = assessmentRepository.save(Assessment.builder()
                .title(title.length() > 200 ? title.substring(0, 200) : title)
                .category(Assessment.Category.INTERVIEW)
                .description("A recorded interview for the " + job.getTitle() + " role, in phases: introduction, work experience, "
                        + "skills, projects, architecture, a technical round, soft skills and readiness to join. Most questions are "
                        + "answered on camera (use Chrome or Edge, with a working camera and microphone, in a quiet place); a few are "
                        + "multiple choice or fill in the blank. Each spoken question appears when you start it, with a short time to think before recording starts; answer in your own words.")
                .durationMinutes(request.durationMinutes() != null ? request.durationMinutes() : handWritten ? track.minutes() : 75)
                .passPercent(0)
                .jobId(job.getId())
                .status(Assessment.Status.DRAFT)
                .createdBy(actor.getEmail())
                .build());
        Map<InterviewPhase, List<AssessmentQuestion>> byPhase = new LinkedHashMap<>();
        for (InterviewPhase p : InterviewPhase.values()) {
            byPhase.put(p, new ArrayList<>());
        }
        int dropped = 0;
        for (InterviewAgent.DraftQuestion d : draft.questions() == null ? List.<InterviewAgent.DraftQuestion>of() : draft.questions()) {
            AssessmentQuestion q = fromDraft(a.getId(), d, drafted, handWritten);
            if (q == null) {
                dropped++;
                continue;
            }
            byPhase.get(InterviewPhase.of(q.getSection())).add(q);
        }
        if (dropped > 0) {
            notes.add(dropped + " drafted question(s) were incomplete and left out.");
        }
        if (handWritten) {
            // its own multiple choice
        } else if (area != null) {
            byPhase.get(InterviewPhase.TECHNICAL).addAll(0, fromBank(a.getId(), area, band, TECH_MCQS, InterviewPhase.TECHNICAL));
        } else {
            notes.add("No question bank matches this opening's stack, so the technical round has no multiple-choice questions. Add some if you like.");
        }
        if (!handWritten) {
            byPhase.get(InterviewPhase.ARCHITECTURE).addAll(fromBank(a.getId(), Assessment.Category.SYSTEM_DESIGN, band, DESIGN_MCQS,
                    InterviewPhase.ARCHITECTURE));
        }
        int position = 0;
        for (List<AssessmentQuestion> list : byPhase.values()) {
            for (AssessmentQuestion q : list) {
                q.setPosition(++position);
                questionRepository.save(q);
            }
        }
        auditService.record(actor, AuditAction.ASSESSMENT_CREATED, "Assessment", a.getId(),
                Map.of("interview", true, "jobId", job.getId(), "questions", position, "ai", drafted));
        return new CreateInterviewResult(assessmentService.detail(a), notes);
    }

    /**
     * A 15-minute live AI call for the opening (AINT-29): no fixed questions; the AI asks them one at a time, out loud,
     * with follow-ups. Ready to send at once. Reviewed, ranked and shared like an AI interview.
     */
    @Transactional
    public com.codewalnut.ats.dto.AssessmentDtos.AssessmentDetail createCall(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        JobOpening job = jobRepository.findById(jobId).orElseThrow(() -> new NotFoundException("Opening not found"));
        String title = "AI Coffee Chat (15 min) — " + job.getTitle();
        Assessment a = assessmentRepository.save(Assessment.builder()
                .title(title.length() > 200 ? title.substring(0, 200) : title)
                .category(Assessment.Category.INTERVIEW)
                .format(Assessment.Format.CALL)
                .description("A relaxed 15-minute chat with CodeWalnut's AI interviewer about the " + job.getTitle() + " role. It asks its "
                        + "questions out loud and listens to your answers, with follow-up questions, like a phone screen: your work, "
                        + "a project, a few technical questions, and when you can join. Use Chrome or Edge on a "
                        + "laptop with a camera and microphone, in a quiet place, and answer in your own words. Each question is shown "
                        + "on screen and read aloud; your answers are recorded on video.")
                .durationMinutes(15)
                .passPercent(0)
                .jobId(job.getId())
                .status(Assessment.Status.READY)
                .createdBy(actor.getEmail())
                .build());
        auditService.record(actor, AuditAction.ASSESSMENT_CREATED, "Assessment", a.getId(),
                Map.of("interview", true, "call", true, "jobId", job.getId()));
        return assessmentService.detail(a);
    }

    /** The opening's AI Coffee Chat (AINT-34), made the first time someone is sent one from the AI interviews page. */
    @Transactional
    public UUID coffeeChatFor(AppUser actor, UUID applicationId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        JobOpening job = applicationRepository.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found")).getJob();
        List<Assessment> made = assessmentRepository.findByJobIdAndFormatAndStatusOrderByCreatedAtDesc(job.getId(),
                Assessment.Format.CALL, Assessment.Status.READY);
        return made.isEmpty() ? createCall(actor, job.getId()).summary().id() : made.get(0).getId();
    }

    /**
     * The opening's candidates who haven't taken any AI interview or AI Coffee Chat yet (AINT-34), still in the
     * running (not rejected, withdrawn or on hold), and without a Coffee Chat already waiting for them.
     */
    @Transactional
    public List<NotTaken> notTaken(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        List<Application> apps = applicationRepository.findByJobIdOrderByCandidateNameAsc(jobId).stream()
                .filter(a -> !a.getStage().isExit()).toList();
        if (apps.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<AssessmentInvite>> invites = new HashMap<>();
        for (AssessmentInvite i : inviteRepository.findByApplicationIdInOrderBySentAtDesc(apps.stream().map(Application::getId).toList())) {
            if (i.getAssessment().getCategory() == Assessment.Category.INTERVIEW && i.getStatus() != AssessmentInvite.Status.CANCELLED) {
                inviteService.finalise(i);
                invites.computeIfAbsent(i.getApplication().getId(), k -> new ArrayList<>()).add(i);
            }
        }
        List<NotTaken> out = new ArrayList<>();
        for (Application a : apps) {
            List<AssessmentInvite> mine = invites.getOrDefault(a.getId(), List.of());
            if (mine.stream().anyMatch(i -> i.getStatus() == AssessmentInvite.Status.SUBMITTED)) {
                continue;
            }
            boolean chatWaiting = mine.stream().anyMatch(i -> i.getAssessment().getFormat() == Assessment.Format.CALL
                    && (i.getStatus() == AssessmentInvite.Status.SENT || i.getStatus() == AssessmentInvite.Status.STARTED));
            if (chatWaiting) {
                continue;
            }
            String note = mine.isEmpty() ? "Never sent an AI interview"
                    : mine.get(0).getStatus() == AssessmentInvite.Status.EXPIRED ? "AI interview expired without being taken"
                    : "AI interview sent, not taken yet";
            String email = a.getCandidate().getEmail();
            out.add(new NotTaken(a.getId(), a.getCandidate().getName(), a.getStage(), email != null && !email.isBlank(), note));
        }
        return out;
    }

    /**
     * The opening's AI Tech Interview (AINT-33), made the first time someone is sent one: a 25-minute technical voice
     * call for candidates who did well in the Coffee Chat. Returns its id.
     */
    @Transactional
    public UUID techCallFor(AppUser actor, UUID applicationId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        JobOpening job = applicationRepository.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found")).getJob();
        List<Assessment> made = assessmentRepository.findByJobIdAndFormatAndStatusOrderByCreatedAtDesc(job.getId(),
                Assessment.Format.TECH_CALL, Assessment.Status.READY);
        if (!made.isEmpty()) {
            return made.get(0).getId();
        }
        String title = "AI Tech Interview (25 min) — " + job.getTitle();
        Assessment a = assessmentRepository.save(Assessment.builder()
                .title(title.length() > 200 ? title.substring(0, 200) : title)
                .category(Assessment.Category.INTERVIEW)
                .format(Assessment.Format.TECH_CALL)
                .description("A 25-minute technical voice interview with CodeWalnut's AI interviewer about the " + job.getTitle()
                        + " role, the next step after the AI Coffee Chat. It asks technical questions out loud, one at a time, and "
                        + "follows up on your answers: a project you built, the main technologies of the role, a small design "
                        + "problem and debugging. Think out loud; it's fine to take a moment. Use Chrome or Edge on a laptop with a "
                        + "camera and microphone, in a quiet place. Each question is shown on screen and read aloud; your answers "
                        + "are recorded on video.")
                .durationMinutes(25)
                .passPercent(0)
                .jobId(job.getId())
                .status(Assessment.Status.READY)
                .createdBy(actor.getEmail())
                .build());
        auditService.record(actor, AuditAction.ASSESSMENT_CREATED, "Assessment", a.getId(),
                Map.of("interview", true, "techCall", true, "jobId", job.getId()));
        return a.getId();
    }

    /** trusted: a hand-written set, whose multiple choice may be used as is (drafted multiple choice never is). */
    /** Staff: the questions of hand-written set 1–4 (A–D), with answers and reviewer notes, before creating it. */
    public com.codewalnut.ats.dto.AiInterviewDtos.QuestionSetPreview previewSet(AppUser actor, int set) {
        return previewSet(actor, set, null);
    }

    /** The opening's hand-written set (senior Java when no opening is given or it has none of its own). */
    public com.codewalnut.ats.dto.AiInterviewDtos.QuestionSetPreview previewSet(AppUser actor, int set, UUID jobId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        if (set < 1 || set > com.codewalnut.ats.bank.InterviewSets.SENIOR_JAVA_SETS) {
            throw new IllegalArgumentException("set: choose 1 to " + com.codewalnut.ats.bank.InterviewSets.SENIOR_JAVA_SETS);
        }
        com.codewalnut.ats.bank.InterviewSets.Track track = jobId == null ? null : trackFor(
                jobRepository.findById(jobId).orElseThrow(() -> new NotFoundException("Opening not found")));
        if (track == null) {
            track = com.codewalnut.ats.bank.InterviewSets.Track.SENIOR_JAVA;
        }
        List<com.codewalnut.ats.dto.AiInterviewDtos.SetQuestion> questions = track.questions(set)
                .stream()
                .sorted(Comparator.comparingInt(d -> InterviewPhase.of(d.phase()).ordinal())) // same order as when created
                .map(d -> new com.codewalnut.ats.dto.AiInterviewDtos.SetQuestion(d.phase(), InterviewPhase.of(d.phase()).getLabel(),
                        d.kind(), d.prompt(), d.code() == null || d.code().isBlank() ? null : d.code(),
                        d.options() == null ? List.of() : d.options(), d.correctOption() < 0 ? null : d.correctOption(),
                        d.acceptedAnswers() == null ? List.of() : d.acceptedAnswers(), d.maxSeconds() > 0 ? d.maxSeconds() : null,
                        d.goodAnswer() == null || d.goodAnswer().isBlank() ? null : d.goodAnswer()))
                .toList();
        return new com.codewalnut.ats.dto.AiInterviewDtos.QuestionSetPreview(set, com.codewalnut.ats.bank.InterviewSets.setLetter(set),
                questions, track.minutes(), track.label());
    }

    /** Which hand-written sets an opening gets, or null when its questions are drafted from the description. */
    com.codewalnut.ats.bank.InterviewSets.Track trackFor(JobOpening job) {
        String text = (job.getTitle() + " " + job.getDescription()).toLowerCase(Locale.ROOT);
        Assessment.Category area = stack(text);
        boolean senior = text.matches("(?s).*\\b(senior|lead|architect|principal|staff)\\b.*");
        return com.codewalnut.ats.bank.InterviewSets.Track.forOpening(text, area == Assessment.Category.JAVA && senior);
    }

    private AssessmentQuestion fromDraft(UUID assessmentId, InterviewAgent.DraftQuestion d, boolean aiDrafted, boolean trusted) {
        InterviewPhase phase = d == null ? null : InterviewPhase.of(d.phase() == null ? null : d.phase().strip().toUpperCase(Locale.ROOT));
        String prompt = d == null || d.prompt() == null ? "" : d.prompt().strip();
        if (phase == null || prompt.isEmpty() || prompt.length() > 2000) {
            return null;
        }
        String code = d.code() == null || d.code().isBlank() || d.code().length() > 5000 ? null : d.code().strip();
        String good = d.goodAnswer() == null || d.goodAnswer().isBlank() ? null : d.goodAnswer().strip();
        AssessmentQuestion.AssessmentQuestionBuilder q = AssessmentQuestion.builder().assessmentId(assessmentId).prompt(prompt)
                .code(code).explanation(good == null || good.length() > 2000 ? null : good)
                .section(phase.name()).aiDrafted(aiDrafted);
        String kind = d.kind() == null ? "" : d.kind().strip().toUpperCase(Locale.ROOT);
        switch (kind) {
            case "VIDEO" -> q.kind(AssessmentQuestion.Kind.VIDEO).points(0).answerJson("[]")
                    .maxSeconds(Math.max(60, Math.min(180, d.maxSeconds() <= 0 ? 120 : d.maxSeconds())));
            case "WRITTEN" -> q.kind(AssessmentQuestion.Kind.WRITTEN).points(0).answerJson("[]");
            case "FILL_BLANK" -> {
                List<String> accepted = d.acceptedAnswers() == null ? List.of() : d.acceptedAnswers().stream()
                        .filter(s -> s != null && !s.isBlank() && s.length() <= 100).map(String::strip).distinct().limit(3).toList();
                if (accepted.isEmpty() || !prompt.contains("___")) {
                    return null;
                }
                q.kind(AssessmentQuestion.Kind.SHORT_ANSWER).points(1).answerJson(assessmentService.write(accepted));
            }
            case "MULTIPLE_CHOICE" -> {
                List<String> options = d.options() == null ? List.of() : d.options().stream().filter(o -> o != null && !o.isBlank()).toList();
                if (!trusted || options.size() < 2 || options.size() > 8 || d.correctOption() < 0 || d.correctOption() >= options.size()) {
                    return null;
                }
                q.kind(AssessmentQuestion.Kind.SINGLE_CHOICE).points(2).optionsJson(assessmentService.write(options))
                        .answerJson(assessmentService.write(List.of(d.correctOption())));
            }
            default -> {
                return null;
            }
        }
        return q.build();
    }

    /** Hand-written multiple-choice questions from the bank (answers checked), least used first. */
    private List<AssessmentQuestion> fromBank(UUID assessmentId, Assessment.Category area, BankQuestion.Section band, int n, InterviewPhase phase) {
        List<BankQuestion> pool = new ArrayList<>();
        for (BankQuestion.Difficulty d : List.of(BankQuestion.Difficulty.MEDIUM, BankQuestion.Difficulty.HARD)) {
            pool.addAll(bankRepository.findByAreaAndSectionAndDifficultyAndStatus(area, band, d, BankQuestion.Status.ACTIVE));
        }
        pool.removeIf(b -> b.getKind() != AssessmentQuestion.Kind.SINGLE_CHOICE || b.getOptionFiguresJson() != null);
        Collections.shuffle(pool, RANDOM);
        pool.sort(Comparator.comparingInt(BankQuestion::getTimesUsed));
        List<AssessmentQuestion> out = new ArrayList<>();
        for (BankQuestion b : pool.subList(0, Math.min(n, pool.size()))) {
            b.setTimesUsed(b.getTimesUsed() + 1);
            out.add(AssessmentQuestion.builder().assessmentId(assessmentId).kind(b.getKind()).prompt(b.getPrompt()).code(b.getCode())
                    .optionsJson(b.getOptionsJson()).answerJson(b.getAnswerJson()).points(b.getPoints()).explanation(b.getExplanation())
                    .figure(b.getFigure()).section(phase.name()).topic(b.getTopic()).difficulty(b.getDifficulty().name())
                    .bankQuestionId(b.getId()).aiDrafted(false).build());
        }
        return out;
    }

    /** The question bank that fits the opening, or null. */
    static Assessment.Category stack(String text) {
        if (text.matches("(?s).*\\bjava\\b.*") || text.contains("spring boot")) {
            return Assessment.Category.JAVA;
        }
        if (text.contains("python") || text.contains("django")) {
            return Assessment.Category.PYTHON;
        }
        if (text.contains("node")) {
            return Assessment.Category.NODEJS;
        }
        if (text.contains("react")) {
            return Assessment.Category.REACT;
        }
        if (text.contains("angular")) {
            return Assessment.Category.ANGULAR;
        }
        if (text.contains("javascript") || text.contains("typescript")) {
            return Assessment.Category.JAVASCRIPT;
        }
        return null;
    }

    // ---- video answers ----

    /** The candidate's recording for one question; recording again replaces it. */
    @Transactional
    public VideoSaved upload(CandidateAccount account, UUID inviteId, UUID questionId, MultipartFile file, String transcript, int seconds)
            throws IOException {
        return upload(account, inviteId, questionId, file, transcript, seconds, 0);
    }

    /** focusLosses: times the candidate left the window or tab while recording (AINT-24). */
    @Transactional
    public VideoSaved upload(CandidateAccount account, UUID inviteId, UUID questionId, MultipartFile file, String transcript, int seconds,
            int focusLosses) throws IOException {
        AssessmentInvite invite = inviteService.ownInvite(account, inviteId);
        if (inviteService.finalise(invite) != AssessmentInvite.Status.STARTED) {
            throw new IllegalArgumentException("This interview isn't open any more.");
        }
        AssessmentQuestion q = questionRepository.findById(questionId)
                .filter(x -> x.getAssessmentId().equals(invite.getAssessment().getId()) && x.getKind() == AssessmentQuestion.Kind.VIDEO)
                .orElseThrow(() -> new NotFoundException("Question not found"));
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file: the recording is empty — record again");
        }
        com.codewalnut.ats.domain.InterviewAnswerCheck check = invite.getAssessment().getCategory() == Assessment.Category.INTERVIEW
                ? answerChecks.beforeUpload(invite, questionId, videoRepository.findByInviteIdAndQuestionId(inviteId, questionId).isPresent())
                : null;
        if (file.getSize() > MAX_VIDEO_BYTES) {
            throw new IllegalArgumentException("file: the recording is too large — keep the answer shorter");
        }
        int limit = q.getMaxSeconds() == null ? 180 : q.getMaxSeconds();
        int length = Math.max(1, Math.min(seconds, limit));
        InterviewVideo video = storeVideo(inviteId, questionId, file, length);
        long size = video.getSizeBytes();
        Map<UUID, List<String>> answers = new LinkedHashMap<>(inviteService.answers(invite));
        String text = transcript == null ? "" : transcript.strip();
        answers.put(questionId, List.of(video.getId().toString(),
                text.length() > AssessmentInviteService.MAX_OPEN_ANSWER ? text.substring(0, AssessmentInviteService.MAX_OPEN_ANSWER) : text));
        invite.setAnswersJson(write(answers));
        if (check != null) {
            answerChecks.afterUpload(check, length, focusLosses, text);
        }
        auditService.recordAnonymous(account.getEmail(), AuditAction.INTERVIEW_VIDEO_UPLOADED,
                Map.of("inviteId", inviteId, "questionId", questionId, "seconds", length));
        return new VideoSaved(video.getId(), length, size);
    }

    /** Saves a recording (WebM or MP4, checked by its first bytes) for one answer; recording again replaces it. */
    InterviewVideo storeVideo(UUID inviteId, UUID questionId, MultipartFile file, int length) throws IOException {
        if (file.getSize() > MAX_VIDEO_BYTES) {
            throw new IllegalArgumentException("file: the recording is too large — keep the answer shorter");
        }
        String extension;
        String contentType;
        String key;
        long size;
        try (InputStream in = new BufferedInputStream(file.getInputStream())) {
            in.mark(16);
            byte[] head = in.readNBytes(12);
            in.reset();
            extension = videoType(head);
            if (extension == null) {
                throw new IllegalArgumentException("file: only WebM or MP4 recordings are accepted");
            }
            contentType = "webm".equals(extension) ? "video/webm" : "video/mp4";
            key = "interviews/" + inviteId + "/" + questionId + "-" + Long.toHexString(RANDOM.nextLong()) + "." + extension;
            size = storage.save(key, in);
        }
        InterviewVideo video = videoRepository.findByInviteIdAndQuestionId(inviteId, questionId).orElse(null);
        String old = video == null ? null : video.getStorageKey();
        if (video == null) {
            video = InterviewVideo.builder().inviteId(inviteId).questionId(questionId).build();
        }
        video.setStorageKey(key);
        video.setContentType(contentType);
        video.setSizeBytes(size);
        video.setDurationSeconds(length);
        video = videoRepository.save(video);
        if (old != null) {
            storage.delete(old);
        }
        return video;
    }

    /** "webm" / "mp4" from the file's first bytes, or null. */
    static String videoType(byte[] head) {
        if (head.length >= 4 && (head[0] & 0xFF) == 0x1A && (head[1] & 0xFF) == 0x45 && (head[2] & 0xFF) == 0xDF && (head[3] & 0xFF) == 0xA3) {
            return "webm";
        }
        if (head.length >= 8 && head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p') {
            return "mp4";
        }
        return null;
    }

    public record VideoFile(Resource resource, String contentType) {}

    /** Staff: a recorded answer's details (who may see it is checked here), before the player fetches the file. */
    @Transactional(readOnly = true)
    public InterviewVideo videoRecord(AppUser actor, UUID inviteId, UUID videoId) {
        requireMayWatch(actor, inviteId, videoId);
        return videoRepository.findById(videoId).filter(x -> x.getInviteId().equals(inviteId))
                .orElseThrow(() -> new NotFoundException("Video not found"));
    }

    /**
     * An MP4 copy of a recording for iPhones and Safari, which can't play Chrome's WebM (made on first request, outside
     * any database transaction since it can take a while). The original when it is already MP4.
     */
    public VideoFile mp4(InterviewVideo v) {
        String type = v.getContentType() == null ? "video/webm" : v.getContentType();
        if (type.contains("mp4")) {
            Resource r = storage.load(v.getStorageKey());
            if (r == null) {
                throw new NotFoundException("The video file is missing (was ATS_MEDIA_DIR on a volume?)");
            }
            return new VideoFile(r, type);
        }
        boolean audio = type.startsWith("audio/");
        Resource copy = storage.loadMp4(v.getStorageKey(), audio);
        if (copy == null) {
            throw new NotFoundException("No MP4 copy of this recording could be made");
        }
        return new VideoFile(copy, audio ? "audio/mp4" : "video/mp4");
    }

    /** Reviewers and hiring staff; the candidate's interviewer only for answers they are shown, so never the salary one (INT-49). */
    private void requireMayWatch(AppUser actor, UUID inviteId, UUID videoId) {
        if (accessPolicy.has(actor, Capability.REVIEW_AI_INTERVIEWS) || accessPolicy.has(actor, Capability.VIEW_CANDIDATES)) {
            return;
        }
        accessPolicy.require(actor, Capability.VIEW_INTERVIEWS);
        AssessmentInvite invite = inviteService.invite(inviteId);
        if (access.of(actor, invite) == AiReviewAccess.Level.NONE || SalaryMentions.strip(inviteService.detailOf(invite)).answers().stream()
                .noneMatch(a -> a.given().contains(videoId.toString()))) {
            throw new NotFoundException("Video not found");
        }
    }

    /** Staff: a recorded answer, for the player. */
    @Transactional(readOnly = true)
    public VideoFile video(AppUser actor, UUID inviteId, UUID videoId) {
        requireMayWatch(actor, inviteId, videoId);
        InterviewVideo v = videoRepository.findById(videoId).filter(x -> x.getInviteId().equals(inviteId))
                .orElseThrow(() -> new NotFoundException("Video not found"));
        Resource r = storage.load(v.getStorageKey());
        if (r == null) {
            throw new NotFoundException("The video file is missing (was ATS_MEDIA_DIR on a volume?)");
        }
        return new VideoFile(r, v.getContentType());
    }

    // ---- AINT-41: server transcription (Google Speech-to-Text) ----

    /** A recording still carrying the browser's transcript, with words to bias recognition. */
    public record ToTranscribe(UUID videoId, String storageKey, List<String> phrases, String question, String browserText) {}

    private static final List<String> TECH_PHRASES = List.of("Java", "Java 8", "Java 11", "Java 17", "Java 21", "Spring", "Spring Boot",
            "Spring MVC", "Spring Security", "Hibernate", "JPA", "JDBC", "JSP", "JSF", "Facelets", "Servlet", "Jakarta", "JBoss", "WildFly",
            "Tomcat", "Maven", "Gradle", "Ant", "Kafka", "RabbitMQ", "Redis", "MongoDB", "MySQL", "PostgreSQL", "Oracle", "SQL", "NoSQL",
            "Elasticsearch", "REST", "REST API", "GraphQL", "gRPC", "microservices", "monolith", "Docker", "Kubernetes", "Jenkins",
            "CI/CD", "GitHub Actions", "Git", "AWS", "Azure", "GCP", "Lambda", "S3", "EC2", "React", "Angular", "Vue", "TypeScript",
            "JavaScript", "Node.js", "Next.js", "Redux", "HTML", "CSS", "JUnit", "Mockito", "Selenium", "Postman", "JWT", "OAuth",
            "SonarQube", "Jira", "Agile", "Scrum", "serialization", "deserialization", "multithreading", "concurrency", "HashMap",
            "ConcurrentHashMap", "garbage collection", "JVM", "heap", "thread pool", "CompletableFuture", "stream API", "lambda",
            "dependency injection", "transaction", "idempotent", "Python", "LangChain", "LangGraph", "LLM", "RAG", "embedding",
            "Pydantic", "FastAPI", "Django", "Flask", "pandas", "NumPy", "TensorFlow", "PyTorch", "Claude", "ChatGPT", "Copilot");

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<ToTranscribe> toTranscribe(UUID inviteId) {
        AssessmentInvite invite = inviteRepository.findById(inviteId).orElse(null);
        if (invite == null || invite.getAssessment().getCategory() != Assessment.Category.INTERVIEW) {
            return List.of();
        }
        JobOpening job = invite.getApplication().getJob();
        java.util.LinkedHashSet<String> base = new java.util.LinkedHashSet<>(TECH_PHRASES);
        base.addAll(terms(job.getTitle() + " " + job.getDescription()));
        Map<UUID, String> questionText = new HashMap<>();
        if (invite.getAssessment().liveCall()) {
            callTurns.findByInviteIdOrderByPositionAsc(inviteId).forEach(t -> questionText.put(t.getId(), t.getQuestion()));
        } else {
            questionRepository.findByAssessmentIdOrderByPositionAsc(invite.getAssessment().getId())
                    .forEach(q -> questionText.put(q.getId(), q.getPrompt() + " " + (q.getCode() == null ? "" : q.getCode())));
        }
        Map<UUID, String> said = new HashMap<>();
        if (invite.getAssessment().liveCall()) {
            callTurns.findByInviteIdOrderByPositionAsc(inviteId).forEach(t -> said.put(t.getId(), t.getAnswer() == null ? "" : t.getAnswer()));
        } else {
            inviteService.answers(invite).forEach((q, g) -> said.put(q, g != null && g.size() > 1 ? g.get(1) : ""));
        }
        List<ToTranscribe> out = new ArrayList<>();
        for (InterviewVideo v : videoRepository.findByInviteId(inviteId)) {
            if (v.getTranscriptSource() != null) {
                continue;
            }
            java.util.LinkedHashSet<String> phrases = new java.util.LinkedHashSet<>(terms(questionText.getOrDefault(v.getQuestionId(), "")));
            phrases.addAll(base);
            out.add(new ToTranscribe(v.getId(), v.getStorageKey(), phrases.stream().filter(p -> p.length() <= 100).limit(400).toList(),
                    questionText.getOrDefault(v.getQuestionId(), ""), said.getOrDefault(v.getQuestionId(), "")));
        }
        return out;
    }

    /** Technical-looking words from a text: names with capitals, digits or dots (Spring, Node.js, Java 17, JBoss). */
    public static List<String> terms(String text) {
        if (text == null) {
            return List.of();
        }
        java.util.LinkedHashSet<String> found = new java.util.LinkedHashSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b[A-Za-z][A-Za-z0-9.+#/-]*[A-Za-z0-9+#]\\b").matcher(text);
        while (m.find() && found.size() < 150) {
            String w = m.group();
            boolean techy = w.length() <= 30 && (w.chars().skip(1).anyMatch(Character::isUpperCase) || w.matches(".*[0-9.+#/].*")
                    || (Character.isUpperCase(w.charAt(0)) && w.length() >= 3));
            if (techy) {
                found.add(w);
            }
        }
        return List.copyOf(found);
    }

    /** Replaces the browser's transcript with the server one (blank text keeps the browser's) and marks it done. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveTranscript(UUID videoId, String text, String source) {
        saveTranscript(videoId, text, source, null, null);
    }

    /**
     * AINT-42: as above, plus Google's confidence and, when the AI corrected misheard terms, the transcript as
     * recognised (kept so reviewers can compare).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void saveTranscript(UUID videoId, String text, String source, Double confidence, String original) {
        InterviewVideo v = videoRepository.findById(videoId).orElse(null);
        if (v == null) {
            return;
        }
        v.setTranscriptSource(source);
        v.setTranscriptConfidence(confidence);
        v.setTranscriptOriginal(original == null ? null : original.length() > AssessmentInviteService.MAX_OPEN_ANSWER
                ? original.substring(0, AssessmentInviteService.MAX_OPEN_ANSWER) : original);
        videoRepository.save(v);
        String t = text == null ? "" : text.strip();
        if (t.isEmpty()) {
            return;
        }
        if (t.length() > AssessmentInviteService.MAX_OPEN_ANSWER) {
            t = t.substring(0, AssessmentInviteService.MAX_OPEN_ANSWER);
        }
        AssessmentInvite invite = inviteRepository.findById(v.getInviteId()).orElseThrow();
        if (invite.getAssessment().liveCall()) {
            String said = t;
            callTurns.findById(v.getQuestionId()).ifPresent(turn -> {
                turn.setAnswer(said);
                callTurns.save(turn);
            });
            return;
        }
        Map<UUID, List<String>> answers = new LinkedHashMap<>(inviteService.answers(invite));
        List<String> g = answers.get(v.getQuestionId());
        if (g != null && !g.isEmpty() && g.get(0).equals(v.getId().toString())) {
            answers.put(v.getQuestionId(), List.of(g.get(0), t));
            invite.setAnswersJson(write(answers));
            inviteRepository.save(invite);
        }
    }

    /**
     * Transcribes the opening's submitted AI interviews again with Google Speech-to-Text and re-runs their AI review
     * with the better transcripts (in the background). Returns how many were queued.
     */
    @Transactional
    public int transcribeAgain(AppUser actor, UUID jobId, boolean speechEnabled) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        if (!speechEnabled) {
            throw new IllegalArgumentException("Google Speech-to-Text isn't set up (no GOOGLE_SPEECH_API_KEY), so there's nothing better to transcribe with.");
        }
        List<UUID> apps = applicationRepository.findByJobIdOrderByCandidateNameAsc(jobId).stream().map(Application::getId).toList();
        if (apps.isEmpty()) {
            return 0;
        }
        List<AssessmentInvite> submitted = inviteRepository.findByApplicationIdInOrderBySentAtDesc(apps).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW && i.getStatus() == AssessmentInvite.Status.SUBMITTED)
                .toList();
        Map<UUID, List<InterviewVideo>> videos = submitted.isEmpty() ? Map.of() : videoRepository.findByInviteIdIn(
                submitted.stream().map(AssessmentInvite::getId).toList()).stream().collect(Collectors.groupingBy(InterviewVideo::getInviteId));
        int queued = 0;
        for (AssessmentInvite i : submitted) {
            // AINT-42: answers left with the browser's transcript (Google wasn't set up then) are done again too.
            List<InterviewVideo> todo = videos.getOrDefault(i.getId(), List.of()).stream()
                    .filter(v -> v.getTranscriptSource() == null || "browser".equals(v.getTranscriptSource())).toList();
            if (todo.isEmpty()) {
                continue;
            }
            todo.forEach(v -> {
                v.setTranscriptSource(null);
                videoRepository.save(v);
            });
            i.setEvaluation(AssessmentInvite.Evaluation.PENDING);
            i.setEvaluationAttempts(0);
            events.publishEvent(new InterviewReviewRequested(i.getId()));
            queued++;
        }
        auditService.record(actor, AuditAction.INTERVIEW_REVIEWED_AGAIN, "JobOpening", jobId, Map.of("transcribed", queued));
        return queued;
    }

    // ---- the review (runs after submit, AiInterviewReviewer) ----

    public record ReviewWork(InterviewAgent.Job job, List<InterviewAgent.Answer> answers) {}

    /** Everything the agent needs, or null when the interview isn't waiting for a review. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public ReviewWork reviewWork(UUID inviteId) {
        AssessmentInvite invite = inviteRepository.findById(inviteId).orElse(null);
        if (invite == null || invite.getEvaluation() != AssessmentInvite.Evaluation.PENDING) {
            return null;
        }
        if (invite.getAssessment().liveCall()) {
            // A live AI call (AINT-29): the questions the AI asked and what the candidate said.
            List<InterviewAgent.Answer> said = callTurns.findByInviteIdOrderByPositionAsc(inviteId).stream()
                    .filter(t -> t.getAnsweredAt() != null)
                    .map(t -> new InterviewAgent.Answer(t.getPhase(), "VIDEO", t.getQuestion(),
                            t.getAnswer() == null || t.getAnswer().isBlank() ? "(nothing was heard)" : t.getAnswer(), t.getSeconds(), null))
                    .toList();
            JobOpening callJob = invite.getApplication().getJob();
            return new ReviewWork(new InterviewAgent.Job(callJob.getTitle(), callJob.getDescription()), said);
        }
        Map<UUID, List<String>> given = inviteService.answers(invite);
        Map<UUID, InterviewVideo> videos = videoRepository.findByInviteId(inviteId).stream()
                .collect(Collectors.toMap(InterviewVideo::getQuestionId, v -> v, (x, y) -> x));
        Map<UUID, Integer> seconds = new HashMap<>();
        videos.forEach((q, v) -> seconds.put(q, v.getDurationSeconds()));
        Map<UUID, com.codewalnut.ats.domain.InterviewAnswerCheck> checks =
                answerChecks.forInvites(List.of(inviteId)).getOrDefault(inviteId, Map.of());
        List<InterviewAgent.Answer> answers = new ArrayList<>();
        for (AssessmentQuestion q : questionRepository.findByAssessmentIdOrderByPositionAsc(invite.getAssessment().getId())) {
            List<String> g = given.getOrDefault(q.getId(), List.of());
            String phase = q.getSection() == null ? "OTHER" : q.getSection();
            String asked = q.getCode() == null ? q.getPrompt() : q.getPrompt() + "\nCode shown:\n" + q.getCode();
            switch (q.getKind()) {
                case VIDEO -> {
                    boolean recorded = !g.isEmpty() && (!g.get(0).isBlank() || (g.size() > 1 && !g.get(1).isBlank()));
                    String transcript = g.size() > 1 ? g.get(1) : "";
                    answers.add(new InterviewAgent.Answer(phase, "VIDEO", asked,
                            !recorded ? "" : transcript.isBlank() ? "(answered on video; no transcript available)" : transcript,
                            seconds.get(q.getId()), null, q.getExplanation(), heard(signals(checks.get(q.getId())), videos.get(q.getId()))));
                }
                case WRITTEN -> answers.add(new InterviewAgent.Answer(phase, "WRITTEN", asked, g.isEmpty() ? "" : g.get(0), null, null,
                        q.getExplanation()));
                case SHORT_ANSWER -> answers.add(new InterviewAgent.Answer(phase, "FILL_BLANK", q.getPrompt(), g.isEmpty() ? "" : g.get(0), null,
                        assessmentService.earned(q, g) > 0));
                case SINGLE_CHOICE, MULTI_CHOICE -> {
                    List<String> options = assessmentService.options(q);
                    String picked = g.stream().map(s -> {
                        try {
                            int i = Integer.parseInt(s.strip());
                            return i >= 0 && i < options.size() ? options.get(i) : "";
                        } catch (NumberFormatException e) {
                            return "";
                        }
                    }).filter(s -> !s.isEmpty()).collect(Collectors.joining("; "));
                    answers.add(new InterviewAgent.Answer(phase, "MULTIPLE_CHOICE", asked, picked, null, assessmentService.earned(q, g) > 0));
                }
                default -> {
                    // coding answers are graded by the sandbox, not reviewed here
                }
            }
        }
        JobOpening job = invite.getApplication().getJob();
        return new ReviewWork(new InterviewAgent.Job(job.getTitle(), job.getDescription()), answers);
    }

    /**
     * AINT-43: how well the words were caught, for the review prompt: heard="low" when Google was unsure (below 75%) or only the browser
     * transcribed it, so odd wording isn't held against the candidate.
     */
    static String heard(String signals, InterviewVideo v) {
        boolean low = v != null && ("browser".equals(v.getTranscriptSource())
                || (v.getTranscriptConfidence() != null && v.getTranscriptConfidence() < 0.75));
        if (!low) {
            return signals;
        }
        return (signals == null ? "" : signals + " ") + "heard=\"low\"";
    }

    /** The reading signals of one spoken answer as attributes for the review prompt, or null. */
    static String signals(com.codewalnut.ats.domain.InterviewAnswerCheck c) {
        if (c == null) {
            return null;
        }
        StringBuilder b = new StringBuilder();
        if (c.getThinkSeconds() != null) {
            b.append("think=\"").append(c.getThinkSeconds()).append("\" ");
        }
        b.append("takes=\"").append(c.getTakes()).append("\" left=\"").append(c.getFocusLosses()).append('"');
        if (c.getReading() == com.codewalnut.ats.domain.InterviewAnswerCheck.Reading.LIKELY
                || c.getReading() == com.codewalnut.ats.domain.InterviewAnswerCheck.Reading.POSSIBLE
                || c.getReading() == com.codewalnut.ats.domain.InterviewAnswerCheck.Reading.UNLIKELY) {
            b.append(" reading=\"").append(c.getReading().name()).append('"');
        }
        return b.toString();
    }

    /**
     * Staff: end a running AI interview now (AINT-24), e.g. after watching answers that were read out. It is
     * submitted with what was answered and reviewed as usual; the candidate can't continue. A person's call,
     * never the AI's.
     */
    @Transactional
    public void end(AppUser actor, UUID inviteId, String reason) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        AssessmentInvite invite = inviteRepository.findById(inviteId).orElseThrow(() -> new NotFoundException("Interview not found"));
        if (invite.getAssessment().getCategory() != Assessment.Category.INTERVIEW
                || inviteService.finalise(invite) != AssessmentInvite.Status.STARTED) {
            throw new IllegalArgumentException("Only an AI interview in progress can be ended");
        }
        String why = reason == null || reason.isBlank() ? null : reason.strip();
        inviteService.endNow(invite);
        auditService.record(actor, AuditAction.INTERVIEW_ENDED, "AssessmentInvite", inviteId,
                why == null ? Map.of() : Map.of("reason", why));
        teamNote(invite, actor.getEmail() + " ended " + invite.getApplication().getCandidate().getName() + "'s AI interview early"
                + (why == null ? "." : ": " + why) + " It was submitted with the answers so far.");
    }

    /** Records the review and the app's score, if still pending, and notes it in the team chat. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void completeReview(UUID inviteId, boolean usesAi, String model, InterviewAgent.Review review) {
        AssessmentInvite invite = inviteRepository.findById(inviteId).orElse(null);
        if (invite == null || invite.getEvaluation() != AssessmentInvite.Evaluation.PENDING) {
            return;
        }
        Integer marked = invite.getMaxScore() == null || invite.getMaxScore() == 0 ? null : invite.getPercent();
        Integer score = InterviewReviews.score(review, marked);
        invite.setEvaluationJson(reviews.write(new InterviewReviews.Stored(usesAi, model, review)));
        invite.setAiScore(score);
        invite.setEvaluation(AssessmentInvite.Evaluation.DONE);
        invite.setEvaluatedAt(Instant.now());
        log.info("Interview {} reviewed ({}): score {}", inviteId, usesAi ? "AI" : "rules", score);
        teamNote(invite, (usesAi ? "AI review" : "Basic review (rules, not AI)") + " of "
                + invite.getApplication().getCandidate().getName() + "'s interview: " + (score == null ? "no score" : score + "/100")
                + ". " + (review.summary() == null ? "" : review.summary().strip()) + " Advisory only — watch the answers before deciding.");
    }

    /** The agent couldn't review now: try again later, or give up after many attempts and tell the team. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void reviewFailed(UUID inviteId, String reason) {
        AssessmentInvite invite = inviteRepository.findById(inviteId).orElse(null);
        if (invite == null || invite.getEvaluation() != AssessmentInvite.Evaluation.PENDING) {
            return;
        }
        invite.setEvaluationAttempts(invite.getEvaluationAttempts() + 1);
        if (invite.getEvaluationAttempts() >= MAX_REVIEW_ATTEMPTS) {
            invite.setEvaluation(AssessmentInvite.Evaluation.FAILED);
            teamNote(invite, "The AI couldn't review " + invite.getApplication().getCandidate().getName() + "'s interview (" + reason
                    + "). Open it under the opening's AI interview and click Review again.");
        }
    }

    @Transactional(readOnly = true)
    public List<UUID> pendingReviews() {
        return inviteRepository.findByEvaluation(AssessmentInvite.Evaluation.PENDING).stream().map(AssessmentInvite::getId).toList();
    }

    /** Staff: run the review again (after the AI was down, or for a fresh look). */
    /**
     * AINT-42: transcribe a submitted AI interview again (e.g. after Google Speech-to-Text was set up), then review it
     * again so the scores use the new transcripts.
     */
    @Transactional
    public void transcribeAgain(AppUser actor, UUID inviteId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        AssessmentInvite invite = inviteRepository.findById(inviteId).orElseThrow(() -> new NotFoundException("Interview not found"));
        if (invite.getAssessment().getCategory() != Assessment.Category.INTERVIEW || invite.getStatus() != AssessmentInvite.Status.SUBMITTED) {
            throw new IllegalArgumentException("Only a submitted AI interview can be transcribed again");
        }
        for (InterviewVideo v : videoRepository.findByInviteId(inviteId)) {
            v.setTranscriptSource(null);
            v.setTranscriptConfidence(null);
            videoRepository.save(v);
        }
        reviewAgain(actor, inviteId);
    }

    @Transactional
    public void reviewAgain(AppUser actor, UUID inviteId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        AssessmentInvite invite = inviteRepository.findById(inviteId).orElseThrow(() -> new NotFoundException("Interview not found"));
        if (invite.getAssessment().getCategory() != Assessment.Category.INTERVIEW || invite.getStatus() != AssessmentInvite.Status.SUBMITTED) {
            throw new IllegalArgumentException("Only a submitted AI interview can be reviewed again");
        }
        invite.setEvaluation(AssessmentInvite.Evaluation.PENDING);
        invite.setEvaluationAttempts(0);
        auditService.record(actor, AuditAction.INTERVIEW_REVIEWED_AGAIN, "AssessmentInvite", inviteId, Map.of());
        events.publishEvent(new InterviewReviewRequested(inviteId));
    }

    /**
     * Reviews again every submitted AI interview in the opening that the AI hasn't reviewed (AINT-25): ones that
     * failed (e.g. while the AI account had no credit) or got the basic rules review. Needs the AI to be set up.
     */
    @Transactional
    public int reviewAllAgain(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        if (!agent.usesAi()) {
            throw new IllegalArgumentException("The AI isn't set up (no ANTHROPIC_API_KEY), so there's nothing better to review with.");
        }
        List<UUID> apps = applicationRepository.findByJobIdOrderByCandidateNameAsc(jobId).stream().map(Application::getId).toList();
        if (apps.isEmpty()) {
            return 0;
        }
        List<UUID> queued = new ArrayList<>();
        for (AssessmentInvite i : inviteRepository.findByApplicationIdInOrderBySentAtDesc(apps)) {
            if (i.getAssessment().getCategory() != Assessment.Category.INTERVIEW || i.getStatus() != AssessmentInvite.Status.SUBMITTED) {
                continue;
            }
            InterviewReviews.Stored stored = reviews.read(i);
            boolean byAi = i.getEvaluation() == AssessmentInvite.Evaluation.DONE && stored != null && stored.usesAi();
            if (byAi || i.getEvaluation() == AssessmentInvite.Evaluation.PENDING) {
                continue;
            }
            i.setEvaluation(AssessmentInvite.Evaluation.PENDING);
            i.setEvaluationAttempts(0);
            queued.add(i.getId());
        }
        if (!queued.isEmpty()) {
            auditService.record(actor, AuditAction.INTERVIEW_REVIEWED_AGAIN, "JobOpening", jobId, Map.of("interviews", queued.size()));
            queued.forEach(id -> events.publishEvent(new InterviewReviewRequested(id)));
        }
        return queued.size();
    }

    /**
     * Staff: let a candidate finish a submitted AI interview (e.g. some recordings failed to upload). It opens
     * again for the given minutes with everything saved so far kept; the review runs again on the next submit.
     */
    @Transactional
    public void reopen(AppUser actor, UUID inviteId, int minutes) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        AssessmentInvite invite = inviteRepository.findById(inviteId).orElseThrow(() -> new NotFoundException("Interview not found"));
        inviteService.finalise(invite);
        if (invite.getAssessment().getCategory() != Assessment.Category.INTERVIEW || invite.getStatus() != AssessmentInvite.Status.SUBMITTED) {
            throw new IllegalArgumentException("Only a submitted AI interview can be reopened");
        }
        if (minutes < 10 || minutes > 240) {
            throw new IllegalArgumentException("minutes: give them between 10 and 240 minutes");
        }
        Instant now = Instant.now();
        invite.setStatus(AssessmentInvite.Status.STARTED);
        invite.setDeadlineAt(now.plus(java.time.Duration.ofMinutes(minutes)));
        if (invite.getDueAt().isBefore(invite.getDeadlineAt())) {
            invite.setDueAt(invite.getDeadlineAt());
        }
        invite.setSubmittedAt(null);
        invite.setScore(null);
        invite.setMaxScore(null);
        invite.setPercent(null);
        invite.setEvaluation(null);
        invite.setEvaluationJson(null);
        invite.setAiScore(null);
        invite.setEvaluatedAt(null);
        invite.setReviewedAt(null);
        invite.setReviewedBy(null);
        auditService.record(actor, AuditAction.INTERVIEW_REOPENED, "AssessmentInvite", inviteId, Map.of("minutes", minutes));
        teamNote(invite, actor.getEmail() + " reopened " + invite.getApplication().getCandidate().getName() + "'s AI interview for "
                + minutes + " minutes so they can finish it. Their saved answers are kept; send them the same link (Copy link).");
    }

    // ---- space for videos ----

    /** Until a few interviews are in, assume this much per interview (about 30 minutes of answers). */
    static final long DEFAULT_PER_INTERVIEW = 60L * 1024 * 1024;
    static final long LOW_SPACE = 1024L * 1024 * 1024;

    /** How much room is left for interview videos, so the team hears before candidates hit upload errors. */
    @Transactional(readOnly = true)
    public com.codewalnut.ats.dto.AiInterviewDtos.Storage storage(AppUser actor) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        VideoStorage.Space space = storage.space();
        long used = videoRepository.totalBytes();
        int interviews = (int) videoRepository.interviewCount();
        long per = interviews >= 3 ? Math.max(1, used / interviews) : DEFAULT_PER_INTERVIEW;
        long room = space.freeBytes() < 0 ? -1 : space.freeBytes() / per;
        String warning = space.temporary()
                ? "Videos are being saved to a temporary folder and will be lost on the next deploy. Mount a volume and set ATS_MEDIA_DIR."
                : space.freeBytes() >= 0 && space.freeBytes() < LOW_SPACE
                        ? "Less than 1 GB left for interview videos — make the volume bigger or delete videos you no longer need, "
                                + "or candidates won't be able to save their answers."
                        : null;
        return new com.codewalnut.ats.dto.AiInterviewDtos.Storage(used, space.freeBytes(), space.totalBytes(), interviews, per, room,
                space.temporary(), warning);
    }

    /** Interviews of an opening's rejected or withdrawn candidates that still have videos. */
    private List<AssessmentInvite> closedInterviews(UUID jobId) {
        List<UUID> closed = applicationRepository.findByJobIdOrderByCandidateNameAsc(jobId).stream()
                .filter(a -> a.getStage() == com.codewalnut.ats.domain.Stage.REJECTED || a.getStage() == com.codewalnut.ats.domain.Stage.WITHDRAWN)
                .map(Application::getId).toList();
        if (closed.isEmpty()) {
            return List.of();
        }
        return inviteRepository.findByApplicationIdInOrderBySentAtDesc(closed).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW)
                .toList();
    }

    /** What deleting the rejected and withdrawn candidates' videos would free, before doing it. */
    @Transactional(readOnly = true)
    public com.codewalnut.ats.dto.AiInterviewDtos.Cleanup cleanupPreview(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        List<AssessmentInvite> invites = closedInterviews(jobId);
        List<InterviewVideo> videos = videoRepository.findByInviteIdIn(invites.stream().map(AssessmentInvite::getId).toList());
        return new com.codewalnut.ats.dto.AiInterviewDtos.Cleanup(
                (int) videos.stream().map(InterviewVideo::getInviteId).distinct().count(), videos.size(),
                videos.stream().mapToLong(InterviewVideo::getSizeBytes).sum());
    }

    /**
     * Deletes the video files of an opening's rejected and withdrawn candidates. Transcripts, written answers,
     * scores and the review stay; the answers show the video was deleted to free space.
     */
    @Transactional
    public com.codewalnut.ats.dto.AiInterviewDtos.Cleanup deleteClosedVideos(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        com.codewalnut.ats.dto.AiInterviewDtos.Cleanup done = deleteVideos(closedInterviews(jobId));
        auditService.record(actor, AuditAction.INTERVIEW_VIDEOS_DELETED, "JobOpening", jobId,
                Map.of("candidates", done.candidates(), "videos", done.videos(), "bytes", done.bytes()));
        return done;
    }

    /** Stages where people may still want to watch the videos: kept unless asked otherwise (AINT-27). */
    static final java.util.Set<com.codewalnut.ats.domain.Stage> MOVING_FORWARD = java.util.EnumSet.of(
            com.codewalnut.ats.domain.Stage.SHORTLISTED, com.codewalnut.ats.domain.Stage.SUBMITTED_TO_CLIENT,
            com.codewalnut.ats.domain.Stage.CLIENT_INTERVIEW, com.codewalnut.ats.domain.Stage.SELECTED,
            com.codewalnut.ats.domain.Stage.OFFER_SENT, com.codewalnut.ats.domain.Stage.OFFER_ACCEPTED,
            com.codewalnut.ats.domain.Stage.JOINED);

    /** Finished AI interviews (all openings) submitted more than {@code days} ago that still have videos. */
    private List<AssessmentInvite> oldInterviews(int days, boolean includeShortlisted) {
        if (days < 1 || days > 365) {
            throw new IllegalArgumentException("days: between 1 and 365");
        }
        java.time.Instant before = java.time.Instant.now().minus(java.time.Duration.ofDays(days));
        return inviteRepository.findByStatus(AssessmentInvite.Status.SUBMITTED).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW)
                .filter(i -> i.getSubmittedAt() != null && i.getSubmittedAt().isBefore(before))
                .filter(i -> includeShortlisted || !MOVING_FORWARD.contains(i.getApplication().getStage()))
                .toList();
    }

    /** What deleting old interview videos would free, before doing it. */
    @Transactional(readOnly = true)
    public com.codewalnut.ats.dto.AiInterviewDtos.Cleanup oldVideosPreview(AppUser actor, int days, boolean includeShortlisted) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        List<InterviewVideo> videos = videoRepository.findByInviteIdIn(
                oldInterviews(days, includeShortlisted).stream().map(AssessmentInvite::getId).toList());
        return new com.codewalnut.ats.dto.AiInterviewDtos.Cleanup(
                (int) videos.stream().map(InterviewVideo::getInviteId).distinct().count(), videos.size(),
                videos.stream().mapToLong(InterviewVideo::getSizeBytes).sum());
    }

    /**
     * Frees space for new AI interviews (AINT-27): deletes the video files of interviews finished more than
     * {@code days} ago, in every opening, keeping shortlisted (and later) candidates' videos unless asked. Transcripts,
     * written answers, scores, reviews and verdicts stay. No AI is used.
     */
    @Transactional
    public com.codewalnut.ats.dto.AiInterviewDtos.Cleanup deleteOldVideos(AppUser actor, int days, boolean includeShortlisted) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        com.codewalnut.ats.dto.AiInterviewDtos.Cleanup done = deleteVideos(oldInterviews(days, includeShortlisted));
        auditService.record(actor, AuditAction.INTERVIEW_VIDEOS_DELETED, "AiInterviews", null,
                Map.of("olderThanDays", days, "includeShortlisted", includeShortlisted, "candidates", done.candidates(),
                        "videos", done.videos(), "bytes", done.bytes()));
        return done;
    }

    /** Deletes these interviews' video files and rows; each answer keeps its transcript with an empty video id. */
    private com.codewalnut.ats.dto.AiInterviewDtos.Cleanup deleteVideos(List<AssessmentInvite> invites) {
        int candidates = 0;
        int count = 0;
        long bytes = 0;
        for (AssessmentInvite invite : invites) {
            List<InterviewVideo> videos = videoRepository.findByInviteId(invite.getId());
            if (videos.isEmpty()) {
                continue;
            }
            candidates++;
            Map<UUID, List<String>> answers = new LinkedHashMap<>(inviteService.answers(invite));
            for (InterviewVideo v : videos) {
                storage.delete(v.getStorageKey());
                bytes += v.getSizeBytes();
                count++;
                List<String> given = answers.get(v.getQuestionId());
                if (given != null && !given.isEmpty()) {
                    // Keep the transcript; an empty video id means the recording is gone.
                    answers.put(v.getQuestionId(), List.of("", given.size() > 1 ? given.get(1) : ""));
                }
                videoRepository.delete(v);
            }
            invite.setAnswersJson(write(answers));
        }
        return new com.codewalnut.ats.dto.AiInterviewDtos.Cleanup(candidates, count, bytes);
    }

    /**
     * Deletes candidates' AI interviews for good (AINT-23): answers, videos (files too), the AI review and reviewers'
     * verdicts. The candidates stay in the opening and can be sent a new one. Only AI interviews; audited per candidate.
     */
    @Transactional
    public com.codewalnut.ats.dto.AiInterviewDtos.Deleted deleteInterviews(AppUser actor, List<UUID> inviteIds) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        List<AssessmentInvite> invites = inviteRepository.findAllById(inviteIds);
        if (invites.size() != new java.util.HashSet<>(inviteIds).size()) {
            throw new NotFoundException("AI interview not found");
        }
        if (invites.stream().anyMatch(i -> i.getAssessment().getCategory() != Assessment.Category.INTERVIEW)) {
            throw new IllegalArgumentException("inviteIds: only AI interviews can be deleted here");
        }
        int videos = 0;
        long bytes = 0;
        for (AssessmentInvite invite : invites) {
            List<InterviewVideo> recorded = videoRepository.findByInviteId(invite.getId());
            for (InterviewVideo v : recorded) {
                storage.delete(v.getStorageKey());
                bytes += v.getSizeBytes();
            }
            videos += recorded.size();
            videoRepository.deleteAll(recorded);
            verdictRepository.deleteByInviteId(invite.getId());
            auditService.record(actor, AuditAction.AI_INTERVIEW_DELETED, "AssessmentInvite", invite.getId(),
                    Map.of("candidate", invite.getApplication().getCandidate().getName(), "status", invite.getStatus().name(),
                            "videos", recorded.size()));
            inviteRepository.delete(invite);
        }
        return new com.codewalnut.ats.dto.AiInterviewDtos.Deleted(invites.size(), videos, bytes);
    }

    // ---- the ranking ----

    /** The opening's AI interviews, best first: reviewed by score, then waiting for review, then not yet taken. */
    @Transactional
    public JobInterviews ranking(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        List<Application> apps = applicationRepository.findByJobIdOrderByCandidateNameAsc(jobId);
        if (apps.isEmpty()) {
            return new JobInterviews(List.of(), 0, 0, 0, 0);
        }
        Map<UUID, AssessmentInvite> latest = new HashMap<>();
        for (AssessmentInvite i : inviteRepository.findByApplicationIdInOrderBySentAtDesc(apps.stream().map(Application::getId).toList())) {
            if (i.getAssessment().getCategory() == Assessment.Category.INTERVIEW && i.getStatus() != AssessmentInvite.Status.CANCELLED) {
                inviteService.finalise(i);
                latest.putIfAbsent(i.getApplication().getId(), i);
            }
        }
        List<RankedCandidate> rows = rows(latest.values());
        int started = (int) rows.stream().filter(r -> r.status() == AssessmentInvite.Status.STARTED).count();
        int submitted = (int) rows.stream().filter(r -> r.status() == AssessmentInvite.Status.SUBMITTED).count();
        int reviewed = (int) rows.stream().filter(r -> r.evaluation() == AssessmentInvite.Evaluation.DONE).count();
        return new JobInterviews(rows, rows.size(), started, submitted, reviewed);
    }

    /**
     * Every opening's AI interviews and AI calls in one list (AINT-31): each candidate's latest one per opening, with
     * the opening and the format, for the AI interviews page and its analytics.
     */
    @Transactional
    public AllInterviews all(AppUser actor) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        // One row per candidate, opening and format: their Coffee Chat and their Tech Interview both show (AINT-33).
        Map<String, AssessmentInvite> latest = new HashMap<>();
        for (AssessmentInvite i : inviteRepository.findByAssessmentCategoryOrderBySentAtDesc(Assessment.Category.INTERVIEW)) {
            if (i.getStatus() != AssessmentInvite.Status.CANCELLED) {
                inviteService.finalise(i);
                latest.putIfAbsent(i.getApplication().getId() + ":" + i.getAssessment().getFormat(), i);
            }
        }
        Map<UUID, AssessmentInvite> byId = latest.values().stream().collect(Collectors.toMap(AssessmentInvite::getId, i -> i));
        List<OverviewRow> out = rows(latest.values()).stream().map(r -> {
            AssessmentInvite i = byId.get(r.inviteId());
            var job = i.getApplication().getJob();
            Assessment.Format format = i.getAssessment().getFormat() == null ? Assessment.Format.RECORDED : i.getAssessment().getFormat();
            return new OverviewRow(job.getId(), job.getTitle(), format.name(), r);
        }).sorted(Comparator.comparing((OverviewRow o) -> o.candidate().submittedAt(), Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(o -> o.candidate().sentAt(), Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return new AllInterviews(out);
    }

    private List<RankedCandidate> rows(java.util.Collection<AssessmentInvite> invites) {
        Map<UUID, AssessmentInvite> latest = invites.stream().collect(Collectors.toMap(AssessmentInvite::getId, i -> i));
        Map<UUID, Long> videos = videoRepository.findByInviteIdIn(latest.values().stream().map(AssessmentInvite::getId).toList()).stream()
                .collect(Collectors.groupingBy(InterviewVideo::getInviteId, Collectors.counting()));
        Map<UUID, List<com.codewalnut.ats.dto.AiReviewDtos.VerdictBrief>> people =
                verdicts.briefsFor(latest.values().stream().map(AssessmentInvite::getId).toList());
        Map<UUID, Map<UUID, com.codewalnut.ats.domain.InterviewAnswerCheck>> checks =
                answerChecks.forInvites(latest.values().stream().map(AssessmentInvite::getId).toList());
        List<RankedCandidate> rows = new ArrayList<>();
        for (AssessmentInvite i : latest.values()) {
            InterviewReviews.Stored stored = reviews.read(i);
            InterviewAgent.Review r = stored == null ? null : stored.review();
            Integer marked = i.getStatus() != AssessmentInvite.Status.SUBMITTED || i.getMaxScore() == null || i.getMaxScore() == 0
                    ? null : i.getPercent();
            rows.add(new RankedCandidate(i.getId(), i.getApplication().getId(), i.getApplication().getCandidate().getName(),
                    i.getApplication().getStage(), i.getStatus(), i.getEvaluation(), stored != null && stored.usesAi(), i.getAiScore(), marked,
                    InterviewReviews.ratings(r), r == null ? null : r.summary(), r == null ? null : blankToNull(r.noticePeriod()),
                    r == null ? null : blankToNull(r.expectedSalary()), i.getSentAt(), i.getSubmittedAt(),
                    videos.getOrDefault(i.getId(), 0L).intValue(), people.getOrDefault(i.getId(), List.of()),
                    reading(checks.get(i.getId()), com.codewalnut.ats.domain.InterviewAnswerCheck.Reading.LIKELY),
                    reading(checks.get(i.getId()), com.codewalnut.ats.domain.InterviewAnswerCheck.Reading.POSSIBLE),
                    i.getReadingAlertedAt(), i.getAssignedReviewerEmail()));
        }
        rows.sort(Comparator.comparingInt(AiInterviewService::rank)
                .thenComparing(r -> r.aiScore() == null ? -1 : r.aiScore(), Comparator.reverseOrder())
                .thenComparing(RankedCandidate::candidateName, String.CASE_INSENSITIVE_ORDER));
        return rows;
    }

    private static int reading(Map<UUID, com.codewalnut.ats.domain.InterviewAnswerCheck> checks,
            com.codewalnut.ats.domain.InterviewAnswerCheck.Reading reading) {
        return checks == null ? 0 : (int) checks.values().stream().filter(c -> c.getReading() == reading).count();
    }

    private static int rank(RankedCandidate r) {
        if (r.status() == AssessmentInvite.Status.SUBMITTED) {
            return r.evaluation() == AssessmentInvite.Evaluation.DONE ? 0 : 1;
        }
        return switch (r.status()) {
            case STARTED -> 2;
            case SENT -> 3;
            default -> 4;
        };
    }

    // ---- helpers ----

    private void teamNote(AssessmentInvite invite, String body) {
        messageRepository.save(Message.builder()
                .application(invite.getApplication())
                .channel(MessageChannel.TEAM)
                .authorType(MessageAuthorType.STAFF)
                .authorEmail(AssessmentInviteService.SYSTEM_AUTHOR)
                .authorName("CodeWalnut ATS")
                .body(body)
                .emailed(false)
                .build());
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
