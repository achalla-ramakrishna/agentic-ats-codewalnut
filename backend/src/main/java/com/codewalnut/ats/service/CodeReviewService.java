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
import com.codewalnut.ats.dto.CodeReviewDtos.Correction;
import com.codewalnut.ats.dto.CodeReviewDtos.Gap;
import com.codewalnut.ats.dto.CodeReviewDtos.Line;
import com.codewalnut.ats.dto.CodeReviewDtos.Mark;
import com.codewalnut.ats.dto.CodeReviewDtos.MarkStatus;
import com.codewalnut.ats.dto.CodeReviewDtos.Place;
import com.codewalnut.ats.dto.CodeReviewDtos.Point;
import com.codewalnut.ats.dto.CodeReviewDtos.Score;
import com.codewalnut.ats.dto.CodeReviewDtos.ScoreSheet;
import com.codewalnut.ats.dto.CodeReviewDtos.Scorecard;
import com.codewalnut.ats.dto.CodeReviewDtos.StartedAll;
import com.codewalnut.ats.dto.CodeReviewDtos.State;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.dto.CodeReviewDtos.TestsRun;
import com.codewalnut.ats.dto.CodeReviewDtos.TestsRunRequest;
import com.codewalnut.ats.dto.CodeReviewDtos.Version;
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
import java.util.LinkedHashMap;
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
 * ASMT-58, ASMT-59 (ADR-0054, ADR-0056): the AI reads the code a candidate handed in and fills in a score sheet for the people who decide.
 * It starts by itself when work comes in, and by hand for work that was already there. {@link CodeReviewRunner} does the reading, outside
 * a transaction. The AI's own numbers are never trusted as they are: points are kept inside each sub-point's limit, the areas and the
 * total are added up here, and places in the code that don't exist are taken out. Every finished sheet stays; reading the work again
 * makes the next version.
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
        List<CodeReview> had = repository.findByTakeHomeIdOrderByVersionDesc(h.getId());
        if (needsOne(had)) {
            begin(h, had, null, had.isEmpty() ? null : had.getFirst().getScopeNote());
        }
    }

    /** No sheet yet, and none on its way. */
    private static boolean needsOne(List<CodeReview> had) {
        return had.isEmpty() || had.size() == 1 && had.getFirst().isStuck();
    }

    /** The hiring team or the assignment's reviewer: read the work as it is now, as the next version; the sheets there are stay. */
    @Transactional
    public Summary run(AppUser actor, UUID takeHomeId, String note) {
        TakeHome h = mine(actor, takeHomeId);
        requireAi();
        if (h.getSubmittedAt() == null || TakeHome.CANCELLED.equals(h.getStatus())) {
            throw new IllegalArgumentException("The candidate hasn't handed in any code yet");
        }
        List<CodeReview> had = repository.findByTakeHomeIdOrderByVersionDesc(takeHomeId);
        if (!had.isEmpty() && CodeReview.RUNNING.equals(had.getFirst().getStatus())) {
            return summary(had, h);
        }
        auditService.record(actor, AuditAction.CODE_REVIEW_STARTED, "Application", h.getApplicationId(), Map.of("takeHomeId", takeHomeId));
        begin(h, had, actor.getEmail(), StringUtils.hasText(note) ? note.strip() : null);
        return summary(repository.findByTakeHomeIdOrderByVersionDesc(takeHomeId), h);
    }

    /** Everyone whose work waits for a review and has no sheet yet, those that failed included. */
    @Transactional
    public StartedAll runAll(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        requireAi();
        List<TakeHome> waiting = takeHomeRepository.findAllByOrderBySentAtDesc().stream().filter(h -> TakeHome.SUBMITTED.equals(h.getStatus())).toList();
        Map<UUID, List<CodeReview>> all = versions(waiting);
        int started = 0;
        for (TakeHome h : waiting) {
            List<CodeReview> had = all.getOrDefault(h.getId(), List.of());
            if (needsOne(had)) {
                begin(h, had, actor.getEmail(), had.isEmpty() ? null : had.getFirst().getScopeNote());
                started++;
            }
        }
        auditService.record(actor, AuditAction.CODE_REVIEW_STARTED, null, null, Map.of("count", started));
        return new StartedAll(started, waiting.size() - started);
    }

    /** A review without a sheet is tried again as itself; a finished one is left alone. Two at once can't both get the next number. */
    private void begin(TakeHome h, List<CodeReview> had, String by, String note) {
        CodeReview last = had.isEmpty() ? null : had.getFirst();
        CodeReview r = last != null && !last.isFinished() ? last
                : CodeReview.builder().takeHomeId(h.getId()).version(last == null ? 1 : last.getVersion() + 1).build();
        r.setStatus(CodeReview.RUNNING);
        r.setProblem(null);
        r.setScopeNote(note != null || !h.isOutside() ? note : TakeHomeTemplates.of(h.getTemplate()).emailedScope());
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
    public void finished(UUID reviewId, Job job, Submission s, CodeReviewer.Result result, CodeReviewer.Checked checked) {
        ScoreSheet sheet = sheet(job, s, result.sheet(), checked);
        repository.findById(reviewId).ifPresent(r -> {
            r.setStatus(CodeReview.DONE);
            r.setProblem(null);
            r.setSheetJson(write(sheet));
            r.setScore(sheet.score());
            r.setMost(sheet.most());
            r.setFinishedAt(Instant.now());
            r.setModel(result.model());
            r.setInputTokens(result.inputTokens() + (checked == null ? 0 : checked.inputTokens()));
            r.setOutputTokens(result.outputTokens() + (checked == null ? 0 : checked.outputTokens()));
            repository.save(r);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failed(UUID reviewId, String why, boolean blocked) {
        repository.findById(reviewId).ifPresent(r -> {
            r.setStatus(blocked ? CodeReview.BLOCKED : CodeReview.FAILED);
            r.setProblem(why.length() > 500 ? why.substring(0, 500) : why);
            repository.save(r);
        });
    }

    /** The AI's sheet, checked against the code it is about; checked: the independent check, null when it wasn't done. */
    static ScoreSheet sheet(Job job, Submission s, Sheet ai, CodeReviewer.Checked checked) {
        Map<String, Integer> lines = s.files().stream().collect(Collectors.toMap(CodeFile::path, f -> f.text().split("\n", -1).length, (a, b) -> a));
        List<CodeReviewer.Correction> corrections = checked == null ? List.of() : list(checked.corrections());
        Map<String, CodeReviewer.Mark> given = new HashMap<>();
        list(ai.marks()).forEach(m -> given.putIfAbsent(m.id() == null ? "" : m.id().strip(), m));
        // The first correction of a sub-point changes its mark; every other one is listed as it is.
        Map<String, CodeReviewer.Correction> fixes = new LinkedHashMap<>();
        List<CodeReviewer.Correction> others = new ArrayList<>();
        for (CodeReviewer.Correction c : corrections) {
            if (!StringUtils.hasText(c.mark()) || fixes.putIfAbsent(c.mark().strip(), c) != null) {
                others.add(c);
            }
        }
        List<Mark> marks = new ArrayList<>();
        List<Score> scores = new ArrayList<>();
        for (CodeReviewGuide.Area a : CodeReviewGuide.areas(job.template())) {
            List<Mark> parts = a.parts().stream().map(p -> mark(s, lines, p, given.get(p.id()), fixes.remove(p.id()))).toList();
            marks.addAll(parts);
            scores.add(new Score(a.label(), parts.stream().mapToInt(Mark::points).sum(), parts.stream().filter(CodeReviewService::judged).mapToInt(Mark::most).sum(),
                    list(ai.areas()).stream().filter(x -> a.key().equalsIgnoreCase(x.area())).map(CodeReviewer.AreaReason::reason).findFirst().orElse("")));
        }
        others.addAll(fixes.values()); // numbers that don't exist
        if (marks.stream().noneMatch(CodeReviewService::judged)) {
            throw new IllegalStateException("The AI judged nothing");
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
                points(s, lines, ai.frontend()), list(ai.tests()), ai.aiUse(), points(s, lines, ai.warnings()), list(ai.plan()), list(ai.pairing()),
                scores.stream().mapToInt(Score::most).sum(), marks,
                list(ai.gaps()).stream().map(g -> new Gap(g.severity(), g.title(), g.text(), places(s, lines, g.refs()))).toList(), ai.nextStep(), CodeReviewGuide.STANDARD,
                checked != null, others.stream().map(c -> new Correction(StringUtils.hasText(c.about()) ? c.about()
                        : StringUtils.hasText(c.mark()) ? c.mark().strip() : "The sheet", c.why(), places(s, lines, c.refs()))).toList());
    }

    private static boolean judged(Mark m) {
        return m.status() != MarkStatus.NOT_ASKED && m.status() != MarkStatus.CANT_TELL;
    }

    /** The status follows from the points, so the two can't disagree. What the independent check says goes before the first reading. */
    private static Mark mark(Submission s, Map<String, Integer> lines, CodeReviewGuide.Part p, CodeReviewer.Mark m, CodeReviewer.Correction fix) {
        if (m == null) {
            return new Mark(p.id(), p.label(), MarkStatus.CANT_TELL, 0, p.points(), "", "The AI said nothing about this one. Check it by hand.", List.of(), null, null);
        }
        CodeReviewer.Judged can = fix != null && fix.judged() != null ? fix.judged() : m.judged();
        boolean judged = can == null || can == CodeReviewer.Judged.YES;
        int before = Math.clamp(m.points(), 0, p.points());
        int points = !judged ? 0 : fix == null ? before : Math.clamp(fix.points(), 0, p.points());
        MarkStatus status = !judged ? can == CodeReviewer.Judged.NOT_ASKED ? MarkStatus.NOT_ASKED : MarkStatus.CANT_TELL
                : points == p.points() ? MarkStatus.MET : points == 0 ? MarkStatus.NOT_MET : MarkStatus.PARTIAL;
        List<Ref> refs = new ArrayList<>(list(m.refs()));
        if (fix != null) {
            refs.addAll(list(fix.refs()));
        }
        return new Mark(p.id(), p.label(), status, points, p.points(), m.finding(), m.gap(), places(s, lines, refs), fix == null ? null : before, fix == null ? null : fix.why());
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

    private Map<UUID, List<CodeReview>> versions(Collection<TakeHome> all) {
        return all.isEmpty() ? Map.of() : repository.findByTakeHomeIdInOrderByVersionDesc(all.stream().map(TakeHome::getId).toList()).stream()
                .collect(Collectors.groupingBy(CodeReview::getTakeHomeId));
    }

    /** By assignment, without those that have no review; asked once for a whole list. */
    @Transactional(readOnly = true)
    public Map<UUID, Summary> summaries(Collection<TakeHome> all) {
        Map<UUID, List<CodeReview>> had = versions(all);
        return all.stream().filter(h -> had.containsKey(h.getId())).collect(Collectors.toMap(TakeHome::getId, h -> summary(had.get(h.getId()), h), (a, b) -> a));
    }

    private Summary summary(List<CodeReview> had, TakeHome h) {
        CodeReview last = had.getFirst();
        CodeReview r = newestSheet(had);
        ScoreSheet s = r == null ? null : read(r);
        return new Summary(last.getStatus(), last.getProblem(), s == null ? null : s.score(), s == null ? null : s.most(), s == null ? null : s.summary(),
                s == null ? List.of() : s.scores(), s == null ? 0 : s.warnings().size(), r == null ? null : r.getFinishedAt(), last.getScopeNote(),
                s != null && outdated(s, h), r == null ? 0 : r.getVersion());
    }

    private static CodeReview newestSheet(List<CodeReview> had) {
        return had.stream().filter(CodeReview::isFinished).findFirst().orElse(null);
    }

    private static boolean outdated(ScoreSheet s, TakeHome h) {
        return !s.workUrl().equalsIgnoreCase(h.getPrUrl());
    }

    /** ASMT-59: what the coding step shows: where the review stands and every finished sheet. For the hiring team and the assignment's reviewer. */
    @Transactional(readOnly = true)
    public Scorecard scorecard(AppUser actor, UUID takeHomeId) {
        return scorecard(mine(actor, takeHomeId));
    }

    private Scorecard scorecard(TakeHome h) {
        List<CodeReview> had = repository.findByTakeHomeIdOrderByVersionDesc(h.getId());
        CodeReview last = had.isEmpty() ? null : had.getFirst();
        List<Version> sheets = had.stream().filter(CodeReview::isFinished).map(r -> version(r, read(r), h)).toList();
        State state = last == null ? State.SUBMITTED : switch (last.getStatus()) {
            case CodeReview.RUNNING -> State.READING;
            case CodeReview.BLOCKED -> State.BLOCKED;
            case CodeReview.FAILED -> State.FAILED;
            default -> Boolean.TRUE.equals(last.getTestsPassed()) ? State.VERIFIED : State.REVIEWED;
        };
        return new Scorecard(h.getId(), state, last == null ? null : last.getProblem(), h.workLabel(), h.getPrUrl(),
                TakeHome.SUBMITTED.equals(h.getStatus()) && !sheets.isEmpty(), sheets);
    }

    private static Version version(CodeReview r, ScoreSheet s, TakeHome h) {
        // Sheets from before the sub-points named no gaps: their criteria and their plan did.
        List<Line> gaps = s.standard() != null ? s.gaps().stream().map(g -> new Line(g.title(), g.text(), g.severity())).toList()
                : s.checks().stream().filter(c -> (c.status() == CodeReviewer.Status.PARTIAL || c.status() == CodeReviewer.Status.MISSING) && StringUtils.hasText(c.gap()))
                        .limit(4).map(c -> new Line(c.label(), c.gap(), null)).toList();
        return new Version(r.getId(), r.getVersion(), r.getFinishedAt(), s.score(), s.most(), outdated(s, h), evidence(s), s.standard(), s.what(), s.workUrl(), s.commit(),
                s.repoUrl() + "/tree/" + s.commit(), s.checked(), s.corrections().size() + (int) s.marks().stream().filter(m -> m.correction() != null).count(), s.note(),
                s.summary(), s.scores(), lines(s.strengths()), gaps,
                StringUtils.hasText(s.nextStep()) ? s.nextStep() : s.plan().isEmpty() ? null : s.plan().getFirst().action(), lines(s.warnings()), testsRun(r));
    }

    private static List<Line> lines(List<Point> points) {
        return points.stream().map(p -> new Line(p.title(), p.text(), null)).toList();
    }

    /** What the AI's review rests on; that a person ran the tests is said next to it. */
    static String evidence(ScoreSheet s) {
        return s.checksOnGitHub() == null ? "The AI read the code, nobody ran it" : "The AI read the code; GitHub's own checks: " + s.checksOnGitHub();
    }

    private static TestsRun testsRun(CodeReview r) {
        return r.getTestsRunAt() == null ? null : new TestsRun(r.getTestsRunBy(), r.getTestsRunAt(), Boolean.TRUE.equals(r.getTestsPassed()), r.getTestsNote());
    }

    /** ASMT-59: someone ran the candidate's tests for the version on this sheet. It changes neither the score nor the candidate's status. */
    @Transactional
    public Scorecard testsRun(AppUser actor, UUID reviewId, TestsRunRequest request) {
        CodeReview r = repository.findById(reviewId).filter(CodeReview::isFinished).orElseThrow(() -> new NotFoundException("Score sheet not found"));
        TakeHome h = mine(actor, r.getTakeHomeId());
        r.setTestsRunBy(StringUtils.hasText(actor.getName()) ? actor.getName() : actor.getEmail());
        r.setTestsRunAt(Instant.now());
        r.setTestsPassed(request.passed());
        r.setTestsNote(request.note().strip());
        repository.save(r);
        auditService.record(actor, AuditAction.CODE_TESTS_RUN, "Application", h.getApplicationId(), Map.of("codeReviewId", reviewId, "passed", request.passed()));
        return scorecard(h);
    }

    public record Finished(ScoreSheet sheet, Instant at, TakeHome takeHome, int version, TestsRun testsRun) {}

    /** The finished sheet, for the hiring team and the assignment's reviewer. */
    @Transactional(readOnly = true)
    public Finished sheet(AppUser actor, UUID takeHomeId) {
        return finished(mine(actor, takeHomeId));
    }

    /** The caller has checked that the viewer may see this candidate's coding work (INT-46). */
    @Transactional(readOnly = true)
    public Finished finished(TakeHome h) {
        CodeReview r = h == null ? null : newestSheet(repository.findByTakeHomeIdOrderByVersionDesc(h.getId()));
        if (r == null) {
            throw new NotFoundException("There is no score sheet for this assignment yet");
        }
        return finished(r, h);
    }

    /** ASMT-59: exactly this version, for the hiring team and the assignment's reviewer: its address keeps opening the same sheet. */
    @Transactional(readOnly = true)
    public Finished version(AppUser actor, UUID reviewId) {
        CodeReview r = repository.findById(reviewId).filter(CodeReview::isFinished).orElseThrow(() -> new NotFoundException("Score sheet not found"));
        return finished(r, mine(actor, r.getTakeHomeId()));
    }

    private Finished finished(CodeReview r, TakeHome h) {
        return new Finished(read(r), r.getFinishedAt(), h, r.getVersion(), testsRun(r));
    }

    private TakeHome mine(AppUser actor, UUID takeHomeId) {
        TakeHome h = takeHomeRepository.findById(takeHomeId).orElseThrow(() -> new NotFoundException("Assignment not found"));
        if (!accessPolicy.has(actor, Capability.MANAGE_JOBS) && !actor.getEmail().equalsIgnoreCase(h.getReviewerEmail())) {
            throw new AccessDeniedException("Only the reviewer or the hiring team review this");
        }
        return h;
    }

    private ScoreSheet read(CodeReview r) {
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
