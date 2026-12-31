package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEvent;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.OfferStatus;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepMark;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.InterviewRequestRepository;
import com.codewalnut.ats.repository.OfferRepository;
import com.codewalnut.ats.repository.StepMarkRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * PIPE-58: the hiring team says how a step went when the app can't know it, or to decide sooner: a call made by phone, an AI
 * interview nobody reviewed yet, a step that isn't needed. It counts wherever the flow looks at that step, until someone clears it
 * or starts the step again. It never changes what an interviewer or a reviewer answered. Not passing a step is being rejected (PIPE-70).
 */
@Service
@RequiredArgsConstructor
public class StepMarks {

    private final StepMarkRepository marks;
    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final AssessmentInviteRepository invites;
    private final TakeHomeRepository takeHomes;
    private final InterviewRequestRepository requests;
    private final InterviewRepository interviews;
    private final OfferRepository offers;
    private final AccessPolicy accessPolicy;
    private final TrackerService tracker;

    @Transactional
    public void set(AppUser actor, UUID applicationId, HiringStep step, StepStatus status, String note) {
        Application a = changeable(actor, applicationId);
        if (step == HiringStep.HR && status == StepStatus.SKIPPED) {
            throw new IllegalArgumentException("The HR round can't be skipped, because HR makes the offer after it. If it took place outside "
                    + "ATS Grove, choose Passed");
        }
        boolean rejected = status == StepStatus.NOT_PASSED;
        if (rejected && !StringUtils.hasText(note)) {
            throw new IllegalArgumentException("note: please give a reason when moving to " + Stage.REJECTED.getLabel());
        }
        StepMark m = marks.findByApplicationIdAndStep(applicationId, step)
                .orElseGet(() -> StepMark.builder().application(a).step(step).build());
        m.setStatus(status);
        m.setMarkedBy(actor.getEmail());
        m.setMarkedByName(actor.getName());
        m.setMarkedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        marks.saveAndFlush(m);
        history(actor, a, step, step.getLabel() + ": " + status.getLabel() + (StringUtils.hasText(note) ? "\n" + note.strip() : ""));
        if (rejected) {
            tracker.recordStage(actor, a, Stage.REJECTED, note.strip());
        }
    }

    /** Back to what the app recorded itself. */
    @Transactional
    public void clear(AppUser actor, UUID applicationId, HiringStep step) {
        Application a = changeable(actor, applicationId);
        marks.findByApplicationIdAndStep(applicationId, step).ifPresent(m -> {
            marks.delete(m);
            history(actor, a, step, step.getLabel() + ": status cleared");
        });
    }

    private Application changeable(AppUser actor, UUID applicationId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        Application a = applications.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found"));
        Stage stage = a.getStage().current();
        if (a.getStage().isExit() || stage == Stage.JOINED) {
            throw new ConflictException("This candidate is " + stage.getLabel().toLowerCase(Locale.ROOT) + ". Change their stage first");
        }
        if (stage == Stage.OFFER_SENT || offers.existsByApplicationIdAndStatusNotIn(applicationId, OfferStatus.OVER)) {
            throw new ConflictException(a.getCandidate().getName() + " already has an offer, so the steps before it can't change");
        }
        return a;
    }

    private void history(AppUser actor, Application a, HiringStep step, String text) {
        a.setUpdatedAt(Instant.now());
        events.save(ApplicationEvent.builder().application(a).type(ApplicationEventType.STEP_MARKED).step(step).note(text)
                .actorEmail(actor.getEmail()).build());
    }

    // ---- reading ----

    /** The statuses that count for these candidates; people without one are left out. */
    @Transactional(readOnly = true)
    Map<UUID, Map<HiringStep, StepMark>> of(Collection<UUID> applicationIds) {
        return applicationIds.isEmpty() ? Map.of() : current(marks.findByApplicationIdIn(applicationIds));
    }

    /** What the hiring team said about the in person interview and the HR round, for everyone. */
    @Transactional(readOnly = true)
    Map<UUID, Map<HiringStep, StepMark>> ofLastRounds() {
        return current(marks.findByStepIn(List.of(HiringStep.IN_PERSON, HiringStep.HR)));
    }

    /** A step that was started again after someone gave it a status follows the app's own records from then on. */
    private Map<UUID, Map<HiringStep, StepMark>> current(List<StepMark> all) {
        if (all.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Map<HiringStep, Instant>> started = started(all.stream().map(m -> m.getApplication().getId()).collect(Collectors.toSet()));
        Map<UUID, Map<HiringStep, StepMark>> out = new HashMap<>();
        for (StepMark m : all) {
            UUID id = m.getApplication().getId();
            Instant again = started.getOrDefault(id, Map.of()).get(m.getStep());
            if (again == null || !again.isAfter(m.getMarkedAt())) {
                out.computeIfAbsent(id, k -> new EnumMap<>(HiringStep.class)).put(m.getStep(), m);
            }
        }
        return out;
    }

    /** When each step was last started in the app. */
    private Map<UUID, Map<HiringStep, Instant>> started(Set<UUID> ids) {
        Map<UUID, Map<HiringStep, Instant>> out = new HashMap<>();
        invites.findByApplicationIdInOrderBySentAtDesc(ids).stream()
                .filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW && i.getStatus() != AssessmentInvite.Status.CANCELLED)
                .forEach(i -> latest(out, i.getApplication().getId(),
                        i.getAssessment().getFormat() == Assessment.Format.CALL ? HiringStep.CALL : HiringStep.AI_INTERVIEW, i.getSentAt()));
        takeHomes.findByApplicationIdIn(ids).stream().filter(h -> !TakeHome.CANCELLED.equals(h.getStatus()) && !h.isUnanswered())
                .forEach(h -> latest(out, h.getApplicationId(), HiringStep.CODING, h.getSentAt()));
        requests.findByApplicationIdIn(ids).stream().filter(r -> !InterviewRequest.CANCELLED.equals(r.getStatus()))
                .forEach(r -> latest(out, r.getApplicationId(), step(r.getRound()), r.getCreatedAt()));
        interviews.findByApplicationIdIn(ids).stream().filter(i -> i.getRound() != null && i.getStatus() != InterviewStatus.CANCELLED)
                // One found in the calendar after it took place (INT-55) counts from that day, so it doesn't undo what the team said since.
                .forEach(i -> latest(out, i.getApplication().getId(), step(i.getRound()),
                        i.isFromCalendar() && i.getStartAt().isBefore(i.getCreatedAt()) ? i.getStartAt() : i.getCreatedAt()));
        return out;
    }

    static HiringStep step(InterviewRound round) {
        return round == InterviewRound.SCREENING ? HiringStep.CALL : round == InterviewRound.HR ? HiringStep.HR : HiringStep.IN_PERSON;
    }

    private static void latest(Map<UUID, Map<HiringStep, Instant>> out, UUID id, HiringStep step, Instant at) {
        if (at != null) {
            out.computeIfAbsent(id, k -> new EnumMap<>(HiringStep.class)).merge(step, at, (x, y) -> x.isAfter(y) ? x : y);
        }
    }
}
