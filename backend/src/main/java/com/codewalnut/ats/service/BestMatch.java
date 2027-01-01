package com.codewalnut.ats.service;

import com.codewalnut.ats.client.ResumeInsight;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.dto.MatchDtos.Match;
import com.codewalnut.ats.dto.TrackerDtos.PortalProfile;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.CandidateInsightRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * ASMT-60: the order of the review lists: the job description against the résumé, the AI interview, and their work (the code they handed in,
 * else the projects on the résumé). Not everybody takes every step, so what isn't there yet is left out instead of counting as nothing. It
 * asks no AI and decides nothing about anyone.
 */
@Component
@RequiredArgsConstructor
class BestMatch {

    private static final int JOB = 40;
    private static final int INTERVIEW = 30;
    private static final int WORK = 30;

    private final CandidateInsightRepository insights;
    private final AssessmentInviteRepository invites;
    private final TakeHomeRepository takeHomes;
    private final CodeReviewService codeReviews;
    private final AtAGlance atAGlance;

    Map<UUID, Match> of(Collection<Application> people) {
        Map<UUID, Application> byId = people.stream().collect(Collectors.toMap(Application::getId, a -> a, (a, b) -> a));
        if (byId.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Integer> fits = insights.fits(byId.keySet()).stream().collect(Collectors.toMap(r -> (UUID) r[0], r -> (Integer) r[1], (a, b) -> a));
        Map<UUID, ResumeInsight> resumes = atAGlance.resumes(byId.keySet());
        Map<UUID, List<AssessmentInvite>> taken = invites.findByApplicationIdInOrderBySentAtDesc(byId.keySet()).stream()
                .filter(i -> i.getStatus() == AssessmentInvite.Status.SUBMITTED && i.getAiScore() != null
                        && i.getAssessment().getCategory() == Assessment.Category.INTERVIEW)
                .collect(Collectors.groupingBy(i -> i.getApplication().getId()));
        Map<UUID, Integer> code = code(byId.keySet());
        Map<UUID, Match> out = new HashMap<>();
        byId.forEach((id, a) -> {
            Integer fit = fits.get(id) != null ? fits.get(id) : portal(a);
            BestFirst.Projects projects = BestFirst.projects(a.getJob(), resumes.get(id));
            Integer built = projects == null || code.get(id) != null ? null : projects.percent();
            Integer interview = interview(taken.getOrDefault(id, List.of()));
            out.put(id, new Match(points(fit, interview, code.get(id) != null ? code.get(id) : built), fit, built, interview, code.get(id), closed(a.getStage())));
        });
        return out;
    }

    /** Whoever is still in the running first, then the best match; nobody is left out for what isn't known. */
    static Comparator<Match> order() {
        return Comparator.comparing((Match m) -> m.closed() != null).thenComparing(Match::points, Comparator.nullsLast(Comparator.reverseOrder()));
    }

    /** Of 100; null when nothing is known. */
    static Integer points(Integer fit, Integer interview, Integer work) {
        int of = (fit == null ? 0 : JOB) + (interview == null ? 0 : INTERVIEW) + (work == null ? 0 : WORK);
        return of == 0 ? null : Math.round(((fit == null ? 0 : fit) * JOB + (interview == null ? 0 : interview) * INTERVIEW + (work == null ? 0 : work) * WORK) / (float) of);
    }

    /** The best code they handed in. */
    private Map<UUID, Integer> code(Collection<UUID> ids) {
        List<TakeHome> handedIn = takeHomes.findByApplicationIdIn(ids).stream()
                .filter(h -> h.getSubmittedAt() != null && !TakeHome.CANCELLED.equals(h.getStatus())).toList();
        Map<UUID, Summary> read = codeReviews.summaries(handedIn);
        Map<UUID, Integer> code = new HashMap<>();
        handedIn.forEach(h -> {
            Integer percent = AtAGlance.percent(read.get(h.getId()));
            if (percent != null) {
                code.merge(h.getApplicationId(), percent, Math::max);
            }
        });
        return code;
    }

    /** Their latest full AI interview; the AI Coffee Chat only when they took nothing else. */
    private static Integer interview(List<AssessmentInvite> taken) {
        return taken.stream().filter(i -> i.getAssessment().getFormat() != Assessment.Format.CALL).findFirst()
                .or(() -> taken.stream().findFirst()).map(AssessmentInvite::getAiScore).orElse(null);
    }

    private static Integer portal(Application a) {
        PortalProfile p = PortalProfile.read(a.getPortalProfile());
        return p == null ? null : p.matchPercent();
    }

    private static String closed(Stage stage) {
        Stage now = stage.current();
        return now.isExit() || now == Stage.JOINED ? now.getLabel() : null;
    }
}
