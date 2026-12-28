package com.codewalnut.ats.service;

import com.codewalnut.ats.bank.CodeReviewGuide;
import com.codewalnut.ats.bank.TakeHomeTemplates;
import com.codewalnut.ats.client.CodeReviewer;
import com.codewalnut.ats.client.CodeReviewer.Ref;
import com.codewalnut.ats.client.CodeReviewer.Sheet;
import com.codewalnut.ats.client.SubmittedCode.CodeFile;
import com.codewalnut.ats.client.SubmittedCode.Submission;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.CodeReview;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.CodeReviewDtos.Check;
import com.codewalnut.ats.dto.CodeReviewDtos.Place;
import com.codewalnut.ats.dto.CodeReviewDtos.Point;
import com.codewalnut.ats.dto.CodeReviewDtos.Score;
import com.codewalnut.ats.dto.CodeReviewDtos.ScoreSheet;
import com.codewalnut.ats.dto.CodeReviewDtos.StartedAll;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.repository.CodeReviewRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * ASMT-58 (ADR-0054): the AI reads the code a candidate handed in and fills in a score sheet for the people who decide. It starts by
 * itself when work comes in, and by hand for work that was already there. {@link CodeReviewRunner} does the reading, outside a
 * transaction. The AI's own numbers are never trusted as they are: points are kept inside each area's limit, the total is added up here,
 * and places in the code that don't exist are taken out.
 */
@Service
@RequiredArgsConstructor
public class CodeReviewService {

    private final CodeReviewRepository repository;
    private final TakeHomeRepository takeHomeRepository;
    private final CodeReviewer reviewer;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final ApplicationEventPublisher events;
    private final ObjectMapper objectMapper;

    // ---- starting one ----

    /**
     * Work just came in: review it once, without anyone asking. A new link after a failed review (a private repository, say) tries again;
     * after a finished one a person decides whether it is worth another. Does nothing when no AI is set up.
     */
    @Transactional
    public void handedIn(TakeHome h) {
        if (!reviewer.enabled()) {
            return;
        }
        CodeReview r = repository.findByTakeHomeId(h.getId()).orElse(null);
        if (r == null || needsOne(r)) {
            begin(h, null, r == null ? null : r.getScopeNote());
        }
    }

    private static boolean needsOne(CodeReview r) {
        return CodeReview.FAILED.equals(r.getStatus()) && r.getSheetJson() == null;
    }

    /** The hiring team or the assignment's reviewer: read the work as it is now; the last sheet stays until the new one is ready. */
    @Transactional
    public Summary run(AppUser actor, UUID takeHomeId, String note) {
        TakeHome h = mine(actor, takeHomeId);
        requireAi();
        if (h.getSubmittedAt() == null || TakeHome.CANCELLED.equals(h.getStatus())) {
            throw new IllegalArgumentException("The candidate hasn't handed in any code yet");
        }
        CodeReview r = repository.findByTakeHomeId(takeHomeId).orElse(null);
        if (r != null && CodeReview.RUNNING.equals(r.getStatus())) {
            return summary(r, h);
        }
        auditService.record(actor, AuditAction.CODE_REVIEW_STARTED, "Application", h.getApplicationId(), Map.of("takeHomeId", takeHomeId));
        begin(h, actor.getEmail(), StringUtils.hasText(note) ? note.strip() : null);
        return summary(repository.findByTakeHomeId(takeHomeId).orElseThrow(), h);
    }

    /** Everyone whose work waits for a review and has no sheet yet, those that failed included. */
    @Transactional
    public StartedAll runAll(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        requireAi();
        List<TakeHome> waiting = takeHomeRepository.findAllByOrderBySentAtDesc().stream().filter(h -> TakeHome.SUBMITTED.equals(h.getStatus())).toList();
        Map<UUID, CodeReview> had = of(waiting);
        int started = 0;
        for (TakeHome h : waiting) {
            CodeReview r = had.get(h.getId());
            if (r == null || needsOne(r)) {
                begin(h, actor.getEmail(), r == null ? null : r.getScopeNote());
                started++;
            }
        }
        auditService.record(actor, AuditAction.CODE_REVIEW_STARTED, null, null, Map.of("count", started));
        return new StartedAll(started, waiting.size() - started);
    }

    private void begin(TakeHome h, String by, String note) {
        CodeReview r = repository.findByTakeHomeId(h.getId()).orElseGet(() -> CodeReview.builder().takeHomeId(h.getId()).build());
        r.setStatus(CodeReview.RUNNING);
        r.setProblem(null);
        r.setScopeNote(note);
        r.setRequestedBy(by);
        r.setRequestedAt(Instant.now());
        repository.saveAndFlush(r);
        events.publishEvent(new CodeReviewRequested(r.getId()));
    }

    private void requireAi() {
        if (!reviewer.enabled()) {
            throw new IllegalArgumentException("The AI isn't set up, so nobody's code can be reviewed by it. Add ANTHROPIC_API_KEY on Railway.");
        }
    }

    // ---- for the runner ----

    /** What to read, and against what. */
    public record Job(UUID takeHomeId, String template, String starterUrl, String revision, String workUrl, int hours, String note) {}

    /** Reviews that were running when the app stopped. */
    @Transactional(readOnly = true)
    public List<UUID> unfinished() {
        return repository.findByStatusOrderByRequestedAtAsc(CodeReview.RUNNING).stream().map(CodeReview::getId).toList();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Job job(UUID reviewId) {
        CodeReview r = repository.findById(reviewId).orElse(null);
        TakeHome h = r == null || !CodeReview.RUNNING.equals(r.getStatus()) ? null : takeHomeRepository.findById(r.getTakeHomeId()).orElse(null);
        return h == null || h.getPrUrl() == null ? null
                : new Job(h.getId(), h.getTemplate(), h.getRepoUrl(), h.getRevision(), h.getPrUrl(), h.getEffortHours(), r.getScopeNote());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void finished(UUID reviewId, Job job, Submission s, CodeReviewer.Result result) {
        ScoreSheet sheet = sheet(job, s, result.sheet());
        repository.findById(reviewId).ifPresent(r -> {
            r.setStatus(CodeReview.DONE);
            r.setProblem(null);
            r.setSheetJson(write(sheet));
            r.setScore(sheet.score());
            r.setFinishedAt(Instant.now());
            r.setModel(result.model());
            r.setInputTokens(result.inputTokens());
            r.setOutputTokens(result.outputTokens());
            repository.save(r);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failed(UUID reviewId, String why) {
        repository.findById(reviewId).ifPresent(r -> {
            r.setStatus(CodeReview.FAILED);
            r.setProblem(why.length() > 500 ? why.substring(0, 500) : why);
            repository.save(r);
        });
    }

    /** The AI's sheet, checked against the code it is about. */
    static ScoreSheet sheet(Job job, Submission s, Sheet ai) {
        Map<String, Integer> lines = s.files().stream().collect(Collectors.toMap(CodeFile::path, f -> f.text().split("\n", -1).length, (a, b) -> a));
        List<Score> scores = new ArrayList<>();
        for (CodeReviewGuide.Area a : CodeReviewGuide.areas(job.template())) {
            CodeReviewer.AreaScore given = list(ai.scores()).stream().filter(x -> a.key().equalsIgnoreCase(x.area())).findFirst()
                    .orElseThrow(() -> new IllegalStateException("No score for " + a.key()));
            scores.add(new Score(a.label(), Math.clamp(given.points(), 0, a.points()), a.points(), given.reason()));
        }
        Map<String, CodeReviewer.Check> checks = new HashMap<>();
        list(ai.checks()).forEach(c -> checks.putIfAbsent(c.id() == null ? "" : c.id().strip().toUpperCase(Locale.ROOT), c));
        List<Check> all = CodeReviewGuide.criteria(job.template()).stream().map(c -> {
            CodeReviewer.Check x = checks.get(c.id());
            return x == null ? new Check(c.id(), c.label(), CodeReviewer.Status.CANT_TELL, "The AI said nothing about this one.", "Check it by hand.", List.of())
                    : new Check(c.id(), c.label(), x.status(), x.evidence(), x.gap(), places(s, lines, x.refs()));
        }).toList();
        return new ScoreSheet(TakeHomeTemplates.of(job.template()).title(), s.repoUrl(), job.workUrl(), s.what(), s.commit(),
                s.history() == null ? null : s.history().size(), s.checks(), s.files().size(), s.notRead(), job.note(),
                scores.stream().mapToInt(Score::points).sum(), ai.summary(), scores, all, points(s, lines, ai.strengths()), points(s, lines, ai.backend()),
                points(s, lines, ai.frontend()), list(ai.tests()), ai.aiUse(), points(s, lines, ai.warnings()), list(ai.plan()), list(ai.pairing()));
    }

    private static List<Point> points(Submission s, Map<String, Integer> lines, List<CodeReviewer.Point> all) {
        return list(all).stream().map(p -> new Point(p.title(), p.text(), places(s, lines, p.refs()))).toList();
    }

    /** Links to the exact version that was read. A file that isn't in it was made up, so it goes; a wrong line leaves the file. */
    private static List<Place> places(Submission s, Map<String, Integer> lines, List<Ref> refs) {
        return list(refs).stream().filter(r -> r.path() != null && lines.containsKey(r.path())).distinct().limit(4).map(r -> {
            boolean line = r.line() > 0 && r.line() <= lines.get(r.path());
            String path = java.util.Arrays.stream(r.path().split("/")).map(p -> org.springframework.web.util.UriUtils.encodePathSegment(p, java.nio.charset.StandardCharsets.UTF_8))
                    .collect(Collectors.joining("/"));
            return new Place(r.path().substring(r.path().lastIndexOf('/') + 1) + (line ? ":" + r.line() : ""),
                    s.repoUrl() + "/blob/" + s.commit() + "/" + path + (line ? "#L" + r.line() : ""));
        }).toList();
    }

    private static <T> List<T> list(List<T> all) {
        return all == null ? List.of() : all.stream().filter(java.util.Objects::nonNull).toList();
    }

    // ---- reading them ----

    /** By assignment; asked once for a whole list. */
    @Transactional(readOnly = true)
    public Map<UUID, CodeReview> of(Collection<TakeHome> all) {
        return all.isEmpty() ? Map.of() : repository.findByTakeHomeIdIn(all.stream().map(TakeHome::getId).toList()).stream()
                .collect(Collectors.toMap(CodeReview::getTakeHomeId, r -> r));
    }

    /** Null when there is no review. */
    public Summary summary(CodeReview r, TakeHome h) {
        if (r == null) {
            return null;
        }
        ScoreSheet s = read(r);
        return new Summary(r.getStatus(), r.getProblem(), s == null ? null : s.score(), s == null ? null : s.summary(), s == null ? List.of() : s.scores(),
                s == null ? 0 : s.warnings().size(), r.getFinishedAt(), r.getScopeNote(),
                s != null && !s.workUrl().equalsIgnoreCase(h.getPrUrl()));
    }

    public record Finished(ScoreSheet sheet, Instant at, TakeHome takeHome) {}

    /** The finished sheet, for the hiring team and the assignment's reviewer. */
    @Transactional(readOnly = true)
    public Finished sheet(AppUser actor, UUID takeHomeId) {
        return finished(mine(actor, takeHomeId));
    }

    /** The caller has checked that the viewer may see this candidate's coding work (INT-46). */
    @Transactional(readOnly = true)
    public Finished finished(TakeHome h) {
        CodeReview r = h == null ? null : repository.findByTakeHomeId(h.getId()).orElse(null);
        ScoreSheet s = r == null ? null : read(r);
        if (s == null) {
            throw new NotFoundException("There is no score sheet for this assignment yet");
        }
        return new Finished(s, r.getFinishedAt(), h);
    }

    private TakeHome mine(AppUser actor, UUID takeHomeId) {
        TakeHome h = takeHomeRepository.findById(takeHomeId).orElseThrow(() -> new NotFoundException("Assignment not found"));
        if (!accessPolicy.has(actor, Capability.MANAGE_JOBS) && !actor.getEmail().equalsIgnoreCase(h.getReviewerEmail())) {
            throw new AccessDeniedException("Only the reviewer or the hiring team review this");
        }
        return h;
    }

    private ScoreSheet read(CodeReview r) {
        if (r.getSheetJson() == null) {
            return null;
        }
        try {
            return objectMapper.readValue(r.getSheetJson(), ScoreSheet.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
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
