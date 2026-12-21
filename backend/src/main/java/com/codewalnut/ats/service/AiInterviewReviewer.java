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
        boolean google = speech.enabled();
        for (AiInterviewService.ToTranscribe t : interviews.toTranscribe(inviteId)) {
            String raw = null;
            Double confidence = null;
            String source = "browser";
            if (google) {
                try {
                    com.codewalnut.ats.client.SpeechToText.Result r = speech.transcribeWithConfidence(storage.speechAudio(t.storageKey()), t.phrases());
                    if (r != null && r.text() != null && !r.text().isBlank()) {
                        raw = r.text().strip();
                        confidence = r.confidence();
                        source = "google";
                    }
                } catch (java.io.IOException | CalendarException e) {
                    log.warn("Transcribing recording {} of {} failed: {}", t.videoId(), inviteId, e.getMessage());
                    if (e instanceof CalendarException) {
                        return; // the service is down or refusing: don't hammer it; try again on the next review
                    }
                }
            }
            if (raw == null) {
                raw = t.browserText() == null ? "" : t.browserText().strip();
            }
            // AINT-42: the AI fixes clearly misheard technical terms; the transcript as recognised is kept alongside.
            String cleaned = clean(t, raw);
            interviews.saveTranscript(t.videoId(), cleaned != null ? cleaned : raw, source, confidence, cleaned != null ? raw : null);
        }
    }

    /** The corrected transcript, or null when nothing was fixed or the correction looks like a rewrite. */
    String clean(AiInterviewService.ToTranscribe t, String raw) {
        if (raw.isBlank()) {
            return null;
        }
        try {
            InterviewAgent.CleanTranscript c = agent.cleanTranscript(t.question(), raw, t.phrases());
            if (c == null || c.text() == null || c.text().isBlank() || c.fixes() == null || c.fixes().isEmpty()) {
                return null;
            }
            String text = c.text().strip();
            double ratio = (double) text.length() / raw.length();
            if (text.equals(raw) || ratio < 0.85 || ratio > 1.2) {
                return null; // not a word-level fix: keep what was recognised
            }
            return text;
        } catch (RuntimeException e) {
            log.warn("Cleaning transcript {} failed: {}", t.videoId(), e.getMessage());
            return null;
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
