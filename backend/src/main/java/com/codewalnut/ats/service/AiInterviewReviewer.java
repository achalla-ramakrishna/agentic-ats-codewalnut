package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.InterviewAgent;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Runs the interview agent's review after an AI interview is submitted (ADR-0030), on a small
 * worker pool; reviews the AI couldn't do are retried every few minutes and after a restart.
 */
@Slf4j
@Service
public class AiInterviewReviewer {

    private final AiInterviewService interviews;
    private final InterviewAgent agent;
    private final com.codewalnut.ats.client.SpeechToText speech;
    private final VideoStorage storage;
    private final ExecutorService executor;
    private final com.codewalnut.ats.security.CompanyScope companyScope;
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();

    public AiInterviewReviewer(AiInterviewService interviews, InterviewAgent agent, com.codewalnut.ats.security.CompanyScope companyScope,
            com.codewalnut.ats.client.SpeechToText speech, VideoStorage storage, @Value("${ats.interview.async:true}") boolean async) {
        this.interviews = interviews;
        this.agent = agent;
        this.speech = speech;
        this.storage = storage;
        this.companyScope = companyScope;
        this.executor = async ? Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "interview-reviewer");
            t.setDaemon(true);
            return t;
        }) : null;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onReviewRequested(InterviewReviewRequested event) {
        submit(event.inviteId());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void resumePending() {
        if (executor != null) {
            interviews.pendingReviews().forEach(this::submit);
        }
    }

    public void submit(UUID inviteId) {
        Runnable work = () -> companyScope.runAsOwnerOf(com.codewalnut.ats.domain.AssessmentInvite.class, inviteId, () -> review(inviteId));
        if (executor == null) {
            work.run();
        } else {
            executor.submit(work);
        }
    }

    /**
     * AINT-41: before the review, transcribe the spoken answers again with Google Speech-to-Text (when set up), so the
     * AI and the reviewers read what was really said. A recording that fails keeps the browser's transcript.
     */
    void transcribe(UUID inviteId) {
        if (!speech.enabled()) {
            return;
        }
        for (AiInterviewService.ToTranscribe t : interviews.toTranscribe(inviteId)) {
            try {
                byte[] audio = storage.speechAudio(t.storageKey());
                interviews.saveTranscript(t.videoId(), speech.transcribe(audio, t.phrases()), "google");
            } catch (java.io.IOException | CalendarException e) {
                log.warn("Transcribing recording {} of {} failed: {}", t.videoId(), inviteId, e.getMessage());
                if (e instanceof CalendarException) {
                    return; // the service is down or refusing: don't hammer it; the browser transcripts stay
                }
            }
        }
    }

    /** Never throws. */
    public void review(UUID inviteId) {
        if (!inFlight.add(inviteId)) {
            return;
        }
        try {
            transcribe(inviteId);
            AiInterviewService.ReviewWork work = interviews.reviewWork(inviteId);
            if (work == null) {
                return;
            }
            InterviewAgent.Review review = agent.review(work.job(), work.answers());
            interviews.completeReview(inviteId, agent.usesAi(), agent.model(), review);
        } catch (CalendarException e) {
            log.warn("Interview review for {} postponed: {}", inviteId, e.getMessage());
            interviews.reviewFailed(inviteId, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Interview review for {} failed", inviteId, e);
            interviews.reviewFailed(inviteId, "unexpected error");
        } finally {
            inFlight.remove(inviteId);
        }
    }
}
