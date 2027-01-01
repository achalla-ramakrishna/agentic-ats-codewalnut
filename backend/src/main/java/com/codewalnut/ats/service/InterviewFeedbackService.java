package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepMark;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.FeedbackDtos.Competency;
import com.codewalnut.ats.dto.FeedbackDtos.Detail;
import com.codewalnut.ats.dto.FeedbackDtos.Extra;
import com.codewalnut.ats.dto.FeedbackDtos.FeedbackRequest;
import com.codewalnut.ats.dto.FeedbackDtos.FeedbackSummary;
import com.codewalnut.ats.dto.FeedbackDtos.FeedbackView;
import com.codewalnut.ats.dto.FeedbackDtos.InterviewFeedbackPage;
import com.codewalnut.ats.dto.FeedbackDtos.HrFacts;
import com.codewalnut.ats.dto.FeedbackDtos.Need;
import com.codewalnut.ats.dto.FeedbackDtos.Rating;
import com.codewalnut.ats.dto.FeedbackDtos.RecentInterview;
import com.codewalnut.ats.dto.InterviewDtos.InterviewResponse;
import com.codewalnut.ats.repository.InterviewFeedbackRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Interview feedback (INT-24…). The organiser, the listed interviewers, recruiters and admins give
 * feedback; each panel member sees the others' only after submitting their own, so opinions stay
 * independent (in an in person or HR round the panel is the interviewers, see {@link InterviewPanels}).
 * Hiring staff who weren't on the panel see all of it. Candidates and client contacts
 * never can (they have no staff capabilities). Feedback is a record for people to decide on; it
 * moves nothing by itself.
 */
@Service
@RequiredArgsConstructor
public class InterviewFeedbackService {

    /** Interviews that ended this long ago no longer appear in "waiting for your feedback". */
    static final Duration DUE_WINDOW = Duration.ofDays(30);


    private final InterviewRepository interviewRepository;
    private final InterviewFeedbackRepository feedbackRepository;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final AdminUpdateService adminUpdates;
    private final InterviewPanels panels;
    private final InterviewVisibility visibility;
    private final StepMarks stepMarks;
    private final TakeHomeRepository takeHomes;

    @Transactional(readOnly = true)
    public InterviewFeedbackPage page(AppUser actor, UUID interviewId) {
        Interview interview = visibleInterview(actor, interviewId);
        String me = email(actor);
        boolean onPanel = panels.reviewers(interview).contains(me);
        List<InterviewFeedback> all = feedbackRepository.findByInterviewIdOrderBySubmittedAtAsc(interviewId);
        InterviewFeedback mine = all.stream().filter(f -> f.getAuthorEmail().equals(me)).findFirst().orElse(null);
        // Other people's drafts are private to them.
        List<InterviewFeedback> others = all.stream().filter(f -> !f.getAuthorEmail().equals(me) && !f.isDraft()).toList();
        boolean showOthers = !onPanel || (mine != null && !mine.isDraft());
        FeedbackAreas.Areas areas = FeedbackAreas.of(interview.getApplication().getJob(), interview.getRound());
        return new InterviewFeedbackPage(InterviewResponse.from(interview), onPanel, canSubmit(actor, interview),
                mine == null ? null : view(mine), showOthers ? others.stream().map(this::view).toList() : List.of(),
                showOthers ? 0 : others.size(), withAlreadyRated(areas.areas(), mine), areas.from(),
                interview.getApplication().getJob().getDescription(), hasDetailedForm(interview.getRound()), FeedbackAreas.CODING);
    }

    /** INT-50: the technical interview has the detailed form; the 15 minute call and the HR round are short. */
    private static boolean hasDetailedForm(InterviewRound round) {
        return round != InterviewRound.HR && round != InterviewRound.SCREENING;
    }

    @Transactional
    public InterviewFeedbackPage submit(AppUser actor, UUID interviewId, FeedbackRequest request) {
        Interview interview = visibleInterview(actor, interviewId);
        if (!canSubmit(actor, interview)) {
            throw new org.springframework.security.access.AccessDeniedException("Only the interview's panel can give feedback");
        }
        if (interview.getStatus() == InterviewStatus.CANCELLED) {
            throw new IllegalArgumentException("This interview was cancelled");
        }
        boolean draft = Boolean.TRUE.equals(request.draft());
        // Scores count when the interview took place, even if it ended early.
        boolean held = request.attendance() == InterviewFeedback.Attendance.HELD
                || request.attendance() == InterviewFeedback.Attendance.ENDED_EARLY;
        if (!draft && held && request.recommendation() == null) {
            throw new IllegalArgumentException("recommendation: choose Accepted or Rejected");
        }
        List<Rating> ratings = held ? cleanRatings(request.ratings()) : List.of();
        if (!draft && held && ratings.stream().noneMatch(r -> r.rating() != null)) {
            throw new IllegalArgumentException("ratings: rate at least one competency");
        }
        if (!draft && held && !StringUtils.hasText(request.reason())) {
            throw new IllegalArgumentException("reason: write the reason for your decision");
        }
        if (!draft && held && request.detail() != null) {
            requireMustHaves(interview, ratings);
        }
        String me = email(actor);
        InterviewFeedback f = feedbackRepository.findByInterviewIdAndAuthorEmail(interviewId, me).orElse(null);
        if (f != null && !f.isDraft() && draft) {
            throw new ConflictException("Your feedback is already submitted; update it instead");
        }
        // "Submitted now": a new submission, or a draft being submitted.
        boolean submittedNow = !draft && (f == null || f.isDraft());
        if (f == null) {
            f = InterviewFeedback.builder().interviewId(interviewId).authorEmail(me).build();
        }
        if (submittedNow && f.getId() != null) {
            f.setSubmittedAt(Instant.now());
        }
        f.setDraft(draft);
        f.setAuthorName(actor.getName());
        f.setAttendance(request.attendance());
        f.setRatingsJson(write(ratings));
        f.setStrengths(held ? blankToNull(request.strengths()) : null);
        f.setConcerns(held ? blankToNull(request.concerns()) : null);
        f.setQuestionsAsked(held ? blankToNull(request.questionsAsked()) : null);
        f.setRecommendation(held ? request.recommendation() : null);
        f.setDecisionReason(held ? blankToNull(request.reason()) : null);
        f.setDetailJson(held ? extra(f, request, interview.getRound()) : null);
        f.setNotes(blankToNull(request.notes()));
        feedbackRepository.save(f);
        feedbackRepository.flush();
        if (!draft) {
            auditService.record(actor, submittedNow ? AuditAction.INTERVIEW_FEEDBACK_SUBMITTED : AuditAction.INTERVIEW_FEEDBACK_UPDATED,
                    "Interview", interviewId, Map.of("attendance", request.attendance().name(),
                            "recommendation", request.recommendation() == null ? "" : request.recommendation().name()));
        }
        if (submittedNow) {
            adminUpdates.feedbackSubmitted(actor, interview, view(f), submitted(feedbackRepository.findByInterviewIdOrderBySubmittedAtAsc(interviewId)));
        }
        return page(actor, interviewId);
    }

    /** Per interview of an application: how many have given feedback and, when you may see it, their recommendations. */
    @Transactional(readOnly = true)
    public List<FeedbackSummary> summaries(AppUser actor, UUID applicationId) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        String me = email(actor);
        List<Interview> interviews = interviewRepository.findByApplicationIdOrderByStartAtDesc(applicationId);
        Map<UUID, List<InterviewFeedback>> byInterview = feedbackRepository
                .findByInterviewIdIn(interviews.stream().map(Interview::getId).toList()).stream()
                .collect(Collectors.groupingBy(InterviewFeedback::getInterviewId));
        Map<UUID, Set<String>> reviewers = panels.reviewers(interviews);
        List<FeedbackSummary> out = new ArrayList<>();
        for (Interview i : interviews) {
            List<InterviewFeedback> fs = submitted(byInterview.getOrDefault(i.getId(), List.of()));
            boolean mine = fs.stream().anyMatch(f -> f.getAuthorEmail().equals(me));
            boolean visible = !reviewers.get(i.getId()).contains(me) || mine;
            out.add(new FeedbackSummary(i.getId(), fs.size(), Math.max(fs.size(), reviewers.get(i.getId()).size()),
                    visible ? fs.stream().map(InterviewFeedback::getRecommendation).filter(Objects::nonNull).toList() : List.of(),
                    mine, visible));
        }
        return out;
    }

    /**
     * Interviews that started in the last 30 days, newest first, with their feedback status: all of
     * them for hiring staff, only the ones they were on for interviewers.
     */
    @Transactional(readOnly = true)
    public List<RecentInterview> recent(AppUser actor) {
        accessPolicy.require(actor, Capability.VIEW_INTERVIEWS);
        String me = email(actor);
        Instant now = Instant.now();
        List<Interview> started = new ArrayList<>(interviewRepository.findByStatusAndEndAtAfterOrderByStartAtAsc(InterviewStatus.SCHEDULED,
                now.minus(DUE_WINDOW)).stream().filter(i -> !i.getStartAt().isAfter(now) && visibility.sees(actor, i)).toList());
        java.util.Collections.reverse(started);
        if (started.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<InterviewFeedback>> byInterview = feedbackRepository.findByInterviewIdIn(started.stream().map(Interview::getId).toList())
                .stream().collect(Collectors.groupingBy(InterviewFeedback::getInterviewId));
        Map<UUID, Set<String>> reviewers = panels.reviewers(started);
        Set<UUID> settled = settled(started);
        return started.stream().map(i -> {
            List<InterviewFeedback> fs = submitted(byInterview.getOrDefault(i.getId(), List.of()));
            Set<String> owe = reviewers.get(i.getId());
            return new RecentInterview(InterviewResponse.from(i), fs.size(), Math.max(fs.size(), owe.size()), owe.contains(me),
                    fs.stream().anyMatch(f -> f.getAuthorEmail().equals(me)), canSubmit(actor, i), settled.contains(i.getId()));
        }).toList();
    }

    /** INT-55: the interviews whose result nobody waits for: the team said how it went, or the candidate is past it. */
    private Set<UUID> settled(List<Interview> held) {
        Set<UUID> ids = held.stream().map(i -> i.getApplication().getId()).collect(Collectors.toSet());
        Map<UUID, Map<HiringStep, StepMark>> marks = stepMarks.of(ids);
        Map<UUID, List<Interview>> all = interviewRepository.findByApplicationIdIn(ids).stream()
                .filter(i -> i.getRound() != null && i.getStatus() != InterviewStatus.CANCELLED).collect(Collectors.groupingBy(i -> i.getApplication().getId()));
        Map<UUID, java.time.Instant> handedIn = takeHomes.findByApplicationIdIn(ids).stream().filter(h -> h.getSubmittedAt() != null)
                .collect(Collectors.toMap(TakeHome::getApplicationId, TakeHome::getSubmittedAt, (x, y) -> x.isAfter(y) ? x : y));
        return held.stream().filter(i -> {
            UUID id = i.getApplication().getId();
            Stage stage = i.getApplication().getStage();
            Map<HiringStep, StepMark> said = marks.getOrDefault(id, Map.of());
            return stage.isExit() || stage.current() == Stage.OFFER_SENT || stage.current() == Stage.JOINED
                    || i.getRound() != null && (said.keySet().stream().anyMatch(s -> s.ordinal() >= StepMarks.step(i.getRound()).ordinal())
                            || i.getRound() == InterviewRound.SCREENING && handedIn.containsKey(id) && handedIn.get(id).isAfter(i.getStartAt())
                            || all.getOrDefault(id, List.of()).stream().anyMatch(x -> x.getStartAt().isAfter(i.getStartAt())
                                    && x.getRound().ordinal() >= i.getRound().ordinal()));
        }).map(Interview::getId).collect(Collectors.toSet());
    }

    /** Interviews you were on that have ended (in the last 30 days) and still need your feedback. */
    @Transactional(readOnly = true)
    public List<InterviewResponse> due(AppUser actor) {
        accessPolicy.require(actor, Capability.VIEW_INTERVIEWS);
        String me = email(actor);
        Instant now = Instant.now();
        List<Interview> ended = interviewRepository.findByStatusAndEndAtAfterOrderByStartAtAsc(InterviewStatus.SCHEDULED,
                now.minus(DUE_WINDOW)).stream().filter(i -> i.getStartAt().isBefore(now) && onPanel(i, me)).toList();
        if (ended.isEmpty()) {
            return List.of();
        }
        Set<UUID> done = feedbackRepository.findByInterviewIdIn(ended.stream().map(Interview::getId).toList()).stream()
                .filter(f -> f.getAuthorEmail().equals(me) && !f.isDraft()).map(InterviewFeedback::getInterviewId).collect(Collectors.toSet());
        Map<UUID, Set<String>> reviewers = panels.reviewers(ended);
        // INT-55: nobody booked it here, so once its result is known nobody is asked to write it down again.
        List<Interview> found = ended.stream().filter(Interview::isFromCalendar).toList();
        Set<UUID> settled = found.isEmpty() ? Set.of() : settled(found);
        return ended.stream().filter(i -> !done.contains(i.getId()) && !settled.contains(i.getId()) && reviewers.get(i.getId()).contains(me))
                .map(InterviewResponse::from).toList();
    }

    /** INT-50: the detailed form covers everything the opening must have, or says it wasn't discussed. */
    private static void requireMustHaves(Interview interview, List<Rating> ratings) {
        for (Competency c : FeedbackAreas.of(interview.getApplication().getJob(), interview.getRound()).areas()) {
            if (c.need() == Need.MUST && ratings.stream().noneMatch(r -> r.competency().equalsIgnoreCase(c.name())
                    && (r.rating() != null || Boolean.TRUE.equals(r.notDiscussed())))) {
                throw new IllegalArgumentException("ratings: rate \"" + c.name() + "\" or choose Not discussed");
            }
        }
    }

    /** The short form sends no detail, so what the detailed form recorded stays. */
    private String extra(InterviewFeedback f, FeedbackRequest request, InterviewRound round) {
        Extra had = extra(f);
        Detail d = request.detail() == null ? had.detail() : new Detail(cleanRatings(request.detail().coding()), request.detail().aiMatch(),
                blankToNull(request.detail().aiDifference()), blankToNull(request.detail().forHr()));
        HrFacts hr = round != InterviewRound.HR ? null : request.hr() == null ? had.hr() : new HrFacts(blankToNull(request.hr().expectedPay()),
                blankToNull(request.hr().noticePeriod()), request.hr().canJoinOn());
        return d == null && hr == null ? null : write(new Extra(hasDetailedForm(round) ? d : null, hr));
    }

    /** What HR wrote down in an HR round; null when nothing was. Callers decide who may see it (OFR-14). */
    HrFacts hrFacts(UUID interviewId) {
        return feedbackRepository.findByInterviewIdOrderBySubmittedAtAsc(interviewId).stream().filter(f -> !f.isDraft())
                .map(f -> extra(f).hr()).filter(java.util.Objects::nonNull).reduce((a, b) -> b).orElse(null);
    }

    Extra extra(InterviewFeedback f) {
        if (f.getDetailJson() == null) {
            return new Extra(null, null);
        }
        try {
            return objectMapper.readValue(f.getDetailJson(), Extra.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<InterviewFeedback> submitted(List<InterviewFeedback> all) {
        return all.stream().filter(f -> !f.isDraft()).toList();
    }

    /** INT-44: the opening's areas, then any this person already rated that the opening no longer asks for, so nothing is lost. */
    private List<Competency> withAlreadyRated(List<Competency> areas, InterviewFeedback mine) {
        if (mine == null) {
            return areas;
        }
        List<Competency> all = new ArrayList<>(areas);
        ratings(mine).stream().filter(r -> (r.rating() != null || r.note() != null) && all.stream().noneMatch(a -> a.name().equals(r.competency())))
                .toList().forEach(r -> all.add(new Competency(r.competency(), "You rated this earlier.")));
        return all;
    }

    // ---- rules ----

    /** People who can see candidates see any interview; interviewers only those they're on. */
    private Interview visibleInterview(AppUser actor, UUID interviewId) {
        accessPolicy.require(actor, Capability.VIEW_INTERVIEWS);
        Interview i = interviewRepository.findById(interviewId).orElseThrow(() -> new NotFoundException("Interview not found"));
        if (!visibility.sees(actor, i)) {
            throw new NotFoundException("Interview not found");
        }
        return i;
    }

    private boolean canSubmit(AppUser actor, Interview i) {
        return onPanel(i, email(actor)) || accessPolicy.has(actor, Capability.MANAGE_JOBS);
    }

    static Set<String> panel(Interview i) {
        Set<String> p = new LinkedHashSet<>();
        p.add(i.getOrganizerEmail().toLowerCase(Locale.ROOT));
        i.interviewers().forEach(e -> p.add(e.toLowerCase(Locale.ROOT)));
        return p;
    }

    static boolean onPanel(Interview i, String email) {
        return panel(i).contains(email);
    }

    private FeedbackView view(InterviewFeedback f) {
        List<Rating> ratings = ratings(f);
        Double avg = ratings.stream().filter(r -> r.rating() != null).mapToInt(Rating::rating).average().stream().boxed()
                .map(a -> Math.round(a * 10) / 10.0).findFirst().orElse(null);
        Extra extra = extra(f);
        return new FeedbackView(f.getAuthorEmail(), f.getAuthorName(), f.getAttendance(), ratings, avg, f.getStrengths(),
                f.getConcerns(), f.getQuestionsAsked(), f.getRecommendation(), f.getNotes(), f.getSubmittedAt(), f.getUpdatedAt(),
                f.isDraft(), f.getDecisionReason(), extra.detail(), extra.hr());
    }

    private List<Rating> ratings(InterviewFeedback f) {
        if (f.getRatingsJson() == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(f.getRatingsJson(), new TypeReference<List<Rating>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Rating> cleanRatings(List<Rating> given) {
        if (given == null) {
            return List.of();
        }
        Set<String> seen = new LinkedHashSet<>();
        List<Rating> out = new ArrayList<>();
        for (Rating r : given) {
            if (r == null || !StringUtils.hasText(r.competency()) || !seen.add(r.competency().strip().toLowerCase(Locale.ROOT))) {
                continue;
            }
            out.add(new Rating(r.competency().strip(), r.rating(), blankToNull(r.note()),
                    r.rating() == null && Boolean.TRUE.equals(r.notDiscussed()) ? true : null));
        }
        return out;
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String email(AppUser actor) {
        return actor.getEmail().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return StringUtils.hasText(s) ? s.strip() : null;
    }
}
