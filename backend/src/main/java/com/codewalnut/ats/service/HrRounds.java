package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepMark;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.dto.InterviewDtos.HrRoundToBook;
import com.codewalnut.ats.repository.InterviewFeedbackRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * INT-51: the candidates HR takes over: every interviewer of the in person interview accepted them and no HR round is
 * booked yet. HR sees these and nobody else. The hiring team can also say how either round went (PIPE-58).
 */
@Service
@RequiredArgsConstructor
public class HrRounds {

    private final InterviewRepository interviews;
    private final InterviewFeedbackRepository feedback;
    private final InterviewPanels panels;
    private final StepMarks stepMarks;
    private final AccessPolicy accessPolicy;

    @Transactional(readOnly = true)
    public List<HrRoundToBook> toBook(AppUser actor) {
        if (!accessPolicy.has(actor, Capability.MANAGE_JOBS)) {
            accessPolicy.require(actor, Capability.RUN_HR_ROUNDS);
        }
        return ready(interviews.findByRoundIn(List.of(InterviewRound.IN_PERSON, InterviewRound.HR)), stepMarks.ofLastRounds());
    }

    /** Accepted by the interviewers, or already in the HR round. */
    boolean handles(Application application) {
        return interviews.findByApplicationIdOrderByStartAtDesc(application.getId()).stream()
                .anyMatch(i -> i.getRound() == InterviewRound.HR && i.getStatus() != InterviewStatus.CANCELLED) || hrMark(application) != null
                || ready(application);
    }

    boolean ready(Application application) {
        return !ready(interviews.findByApplicationIdOrderByStartAtDesc(application.getId()), stepMarks.of(List.of(application.getId()))).isEmpty();
    }

    private StepMark hrMark(Application application) {
        return stepMarks.of(List.of(application.getId())).getOrDefault(application.getId(), Map.of()).get(HiringStep.HR);
    }

    private List<HrRoundToBook> ready(List<Interview> all, Map<UUID, Map<HiringStep, StepMark>> marks) {
        List<Interview> live = all.stream().filter(i -> i.getStatus() != InterviewStatus.CANCELLED).toList();
        Set<UUID> booked = live.stream().filter(i -> i.getRound() == InterviewRound.HR).map(i -> i.getApplication().getId())
                .collect(Collectors.toSet());
        marks.forEach((id, m) -> {
            if (m.containsKey(HiringStep.HR)) {
                booked.add(id);
            }
        });
        // The latest in person interview decides, as in the workflow (INT-42).
        Map<UUID, Interview> inPerson = live.stream().filter(i -> i.getRound() == InterviewRound.IN_PERSON)
                .filter(i -> !booked.contains(i.getApplication().getId()) && stillIn(i.getApplication()))
                .collect(Collectors.toMap(i -> i.getApplication().getId(), i -> i,
                        (a, b) -> a.getStartAt().isAfter(b.getStartAt()) ? a : b));
        List<HrRoundToBook> out = new ArrayList<>();
        for (Map<HiringStep, StepMark> m : marks.values()) {
            StepMark said = m.get(HiringStep.IN_PERSON);
            if (said == null) {
                continue;
            }
            Application a = said.getApplication();
            Interview held = inPerson.remove(a.getId()); // their word counts, whatever the feedback says
            if (said.getStatus().opensNext() && !booked.contains(a.getId()) && stillIn(a)) {
                out.add(new HrRoundToBook(a.getId(), a.getCandidate().getName(), a.getJob().getTitle(), held == null ? null : held.getId(),
                        List.of(said.who() + (said.getStatus() == StepStatus.SKIPPED ? " (interview skipped)" : "")), said.getMarkedAt()));
            }
        }
        Map<UUID, List<InterviewFeedback>> submitted = inPerson.isEmpty() ? Map.of() : feedback
                .findByInterviewIdIn(inPerson.values().stream().map(Interview::getId).toList()).stream()
                .filter(f -> !f.isDraft()).collect(Collectors.groupingBy(InterviewFeedback::getInterviewId));
        Map<UUID, Set<String>> reviewers = inPerson.isEmpty() ? Map.of() : panels.reviewers(inPerson.values());
        for (Interview i : inPerson.values()) {
            if (!WorkflowService.allYes(i, submitted, reviewers)) {
                continue;
            }
            List<InterviewFeedback> given = submitted.get(i.getId());
            Application a = i.getApplication();
            out.add(new HrRoundToBook(a.getId(), a.getCandidate().getName(), a.getJob().getTitle(), i.getId(),
                    given.stream().map(f -> f.getAuthorName() == null ? f.getAuthorEmail() : f.getAuthorName()).sorted().toList(),
                    given.stream().map(InterviewFeedback::getSubmittedAt).filter(Objects::nonNull).max(Comparator.naturalOrder())
                            .orElse(Instant.EPOCH)));
        }
        out.sort(Comparator.comparing(HrRoundToBook::acceptedAt));
        return out;
    }

    // ---- after the HR round: offers (OFR-10) ----

    /** interviewId: the HR round, null when it took place outside the app. */
    record AfterHr(Application application, UUID interviewId) {}

    /** The candidates whose latest HR round everyone accepted and who are still in the running, oldest first. */
    List<AfterHr> acceptedByHr() {
        Map<UUID, Map<HiringStep, StepMark>> marks = stepMarks.ofLastRounds();
        Map<UUID, Interview> latest = interviews.findByRoundIn(List.of(InterviewRound.HR)).stream()
                .filter(i -> i.getStatus() != InterviewStatus.CANCELLED && stillIn(i.getApplication()))
                .collect(Collectors.toMap(i -> i.getApplication().getId(), i -> i,
                        (a, b) -> a.getStartAt().isAfter(b.getStartAt()) ? a : b));
        List<AfterHr> out = new ArrayList<>();
        for (Map<HiringStep, StepMark> m : marks.values()) {
            StepMark said = m.get(HiringStep.HR);
            if (said == null) {
                continue;
            }
            Interview held = latest.remove(said.getApplication().getId());
            if (said.getStatus() == StepStatus.PASSED && stillIn(said.getApplication())) {
                out.add(new AfterHr(said.getApplication(), held == null ? null : held.getId()));
            }
        }
        accepted(latest.values()).forEach(i -> out.add(new AfterHr(i.getApplication(), i.getId())));
        return out;
    }

    boolean hrAccepted(Application application) {
        StepMark said = hrMark(application);
        if (said != null) {
            return said.getStatus() == StepStatus.PASSED;
        }
        return latestHr(application).map(i -> !accepted(List.of(i)).isEmpty()).orElse(false);
    }

    Optional<Interview> latestHr(Application application) {
        return interviews.findByApplicationIdOrderByStartAtDesc(application.getId()).stream()
                .filter(i -> i.getRound() == InterviewRound.HR && i.getStatus() != InterviewStatus.CANCELLED).findFirst();
    }

    private List<Interview> accepted(Collection<Interview> of) {
        if (of.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<InterviewFeedback>> submitted = feedback.findByInterviewIdIn(of.stream().map(Interview::getId).toList()).stream()
                .filter(f -> !f.isDraft()).collect(Collectors.groupingBy(InterviewFeedback::getInterviewId));
        Map<UUID, Set<String>> reviewers = panels.reviewers(of);
        return of.stream().filter(i -> WorkflowService.allYes(i, submitted, reviewers))
                .sorted(Comparator.comparing(Interview::getStartAt)).toList();
    }

    private static boolean stillIn(Application a) {
        return !a.getStage().isExit() && a.getStage().current().ordinal() <= Stage.SHORTLISTED.ordinal();
    }
}
