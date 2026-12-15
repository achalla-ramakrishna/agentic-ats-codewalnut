package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CallScript;
import com.codewalnut.ats.client.InterviewAgent;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.CandidateAccount;
import com.codewalnut.ats.domain.InterviewCallTurn;
import com.codewalnut.ats.domain.InterviewPhase;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.dto.AiCallDtos.CallQuestion;
import com.codewalnut.ats.dto.AiCallDtos.CallState;
import com.codewalnut.ats.repository.InterviewCallTurnRepository;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * A 15-minute live AI call (AINT-29): the AI asks one question at a time (the page speaks it aloud), the candidate
 * answers out loud (recorded, with the browser's transcript), and the AI picks the next question from what was said,
 * following up on vague answers. When the plan is covered or time is up, the call is submitted and reviewed like an
 * AI interview. If the AI is slow or unavailable, the next question comes from a fixed plan, so a call never stalls.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiCallService {

    /** Questions at most, the opening included; the AI normally ends after about ten. */
    static final int MAX_TURNS = 14;
    /** The AI Tech Interview (AINT-33) is longer: 25 minutes, up to 20 questions. */
    static final int MAX_TECH_TURNS = 20;
    /** Minutes over the 15 the call may run to finish the current topic; after that it ends. */
    static final int OVERRUN_MINUTES = 3;
    static final int MAX_ANSWER_SECONDS = 240;

    private final InterviewCallTurnRepository turns;
    private final AssessmentInviteService inviteService;
    private final AiInterviewService interviews;
    private final InterviewAgent agent;
    private final AuditService auditService;

    @Transactional
    public CallState state(CandidateAccount account, UUID inviteId) {
        AssessmentInvite invite = callInvite(account, inviteId);
        inviteService.finalise(invite);
        return state(invite, null);
    }

    /** Starts the call (or carries on after a reload): the first question is the greeting and introduction. */
    @Transactional
    public CallState start(CandidateAccount account, UUID inviteId) {
        return start(account, inviteId, false);
    }

    /** honest: the candidate agreed to answer honestly in their own words (AINT-38); needed to start. */
    @Transactional
    public CallState start(CandidateAccount account, UUID inviteId, boolean honest) {
        AssessmentInvite invite = callInvite(account, inviteId);
        AssessmentInvite.Status status = inviteService.finalise(invite);
        if (status == AssessmentInvite.Status.SENT) {
            inviteService.confirmHonesty(invite, honest);
            Instant now = Instant.now();
            invite.setStatus(AssessmentInvite.Status.STARTED);
            invite.setStartedAt(now);
            invite.setDeadlineAt(now.plus(Duration.ofMinutes(invite.getAssessment().getDurationMinutes() + OVERRUN_MINUTES + 2L)));
            auditService.recordAnonymous(account.getEmail(), AuditAction.ASSESSMENT_STARTED, Map.of("inviteId", inviteId, "call", true));
        } else if (status != AssessmentInvite.Status.STARTED) {
            return state(invite, null);
        }
        if (turns.findByInviteIdOrderByPositionAsc(inviteId).isEmpty()) {
            String first = firstName(invite.getApplication().getCandidate().getName());
            turns.save(InterviewCallTurn.builder().inviteId(inviteId).position(1).phase(InterviewPhase.INTRO.name())
                    .question(opening(invite, first)).build());
        }
        return state(invite, null);
    }

    /**
     * The candidate's answer to the current question (video optional: the transcript is what the AI reads). Returns
     * the next question, or the end of the call. Sending the same answer twice changes nothing.
     */
    @Transactional
    public CallState answer(CandidateAccount account, UUID inviteId, UUID turnId, MultipartFile file, String transcript, int seconds)
            throws IOException {
        AssessmentInvite invite = callInvite(account, inviteId);
        if (inviteService.finalise(invite) != AssessmentInvite.Status.STARTED) {
            return state(invite, null);
        }
        List<InterviewCallTurn> all = turns.findByInviteIdOrderByPositionAsc(inviteId);
        InterviewCallTurn current = all.isEmpty() ? null : all.get(all.size() - 1);
        if (current == null || !current.getId().equals(turnId) || current.getAnsweredAt() != null) {
            return state(invite, null); // an old or repeated answer
        }
        int length = Math.max(1, Math.min(seconds, MAX_ANSWER_SECONDS));
        if (file != null && !file.isEmpty()) {
            interviews.storeVideo(inviteId, turnId, file, length);
        }
        String text = transcript == null ? "" : transcript.strip();
        current.setAnswer(text.length() > AssessmentInviteService.MAX_OPEN_ANSWER ? text.substring(0, AssessmentInviteService.MAX_OPEN_ANSWER) : text);
        current.setSeconds(length);
        current.setAnsweredAt(Instant.now());

        int minutes = invite.getAssessment().getDurationMinutes();
        long elapsed = Duration.between(invite.getStartedAt(), Instant.now()).toSeconds();
        int minutesLeft = (int) Math.floor((minutes * 60L - elapsed) / 60.0);
        InterviewAgent.CallTurn next;
        if (all.size() >= (tech(invite) ? MAX_TECH_TURNS : MAX_TURNS) || elapsed >= (minutes + OVERRUN_MINUTES) * 60L) {
            next = new InterviewAgent.CallTurn("SOFT_SKILLS", CallScript.CLOSING, true);
        } else {
            next = nextTurn(invite, all, minutesLeft);
        }
        if (next.done()) {
            inviteService.submitNow(invite);
            return state(invite, next.question() == null || next.question().isBlank() ? CallScript.CLOSING : next.question());
        }
        turns.save(InterviewCallTurn.builder().inviteId(inviteId).position(current.getPosition() + 1)
                .phase(phase(next.phase())).question(next.question().strip()).build());
        return state(invite, null);
    }

    /** The AI's next question; the fixed plan when the AI can't answer or answers nothing usable. */
    private InterviewAgent.CallTurn nextTurn(AssessmentInvite invite, List<InterviewCallTurn> all, int minutesLeft) {
        List<InterviewAgent.CallExchange> history = all.stream()
                .map(t -> new InterviewAgent.CallExchange(t.getPhase(), t.getQuestion(), t.getAnswer() == null ? "" : t.getAnswer()))
                .toList();
        JobOpening opening = invite.getApplication().getJob();
        InterviewAgent.Job job = new InterviewAgent.Job(opening.getTitle(), opening.getDescription());
        try {
            InterviewAgent.CallTurn t = agent.callTurn(job, history, minutesLeft, tech(invite));
            if (t != null && (t.done() || (t.question() != null && !t.question().isBlank() && t.question().length() <= 600))) {
                return t;
            }
        } catch (CalendarException e) {
            log.warn("AI call {}: the AI couldn't ask the next question ({}); using the plan", invite.getId(), e.getMessage());
        } catch (RuntimeException e) {
            log.warn("AI call {}: the next question failed; using the plan", invite.getId(), e);
        }
        return CallScript.next(job, history, tech(invite));
    }

    private CallState state(AssessmentInvite invite, String closing) {
        List<InterviewCallTurn> all = turns.findByInviteIdOrderByPositionAsc(invite.getId());
        InterviewCallTurn last = all.isEmpty() ? null : all.get(all.size() - 1);
        boolean open = invite.getStatus() == AssessmentInvite.Status.STARTED;
        CallQuestion current = open && last != null && last.getAnsweredAt() == null
                ? new CallQuestion(last.getId(), last.getPosition(), last.getPhase(), InterviewPhase.of(last.getPhase()) == null
                        ? last.getPhase() : InterviewPhase.of(last.getPhase()).getLabel(), last.getQuestion())
                : null;
        int minutes = invite.getAssessment().getDurationMinutes();
        int left = invite.getStartedAt() == null ? minutes * 60
                : (int) Math.max(0, minutes * 60L - Duration.between(invite.getStartedAt(), Instant.now()).toSeconds());
        boolean done = invite.getStatus() == AssessmentInvite.Status.SUBMITTED;
        return new CallState(invite.getId(), invite.getAssessment().getTitle(), invite.getApplication().getJob().getTitle(),
                invite.getStatus(), minutes, left, all.size(), current, done, done ? (closing == null ? CallScript.CLOSING : closing) : null);
    }

    private AssessmentInvite callInvite(CandidateAccount account, UUID inviteId) {
        AssessmentInvite invite = inviteService.ownInvite(account, inviteId);
        if (!invite.getAssessment().liveCall()) {
            throw new NotFoundException("AI call not found");
        }
        return invite;
    }

    private static boolean tech(AssessmentInvite invite) {
        return invite.getAssessment().getFormat() == Assessment.Format.TECH_CALL;
    }

    private static String opening(AssessmentInvite invite, String first) {
        JobOpening opening = invite.getApplication().getJob();
        InterviewAgent.Job job = new InterviewAgent.Job(opening.getTitle(), opening.getDescription());
        return tech(invite) ? CallScript.techOpening(first, job) : CallScript.opening(first, job);
    }

    private static String phase(String phase) {
        InterviewPhase p = phase == null ? null : InterviewPhase.of(phase.strip().toUpperCase(Locale.ROOT));
        return p == null ? InterviewPhase.SOFT_SKILLS.name() : p.name();
    }

    private static String firstName(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        String first = name.strip().split("\\s+")[0];
        return first.length() > 1 ? first.substring(0, 1).toUpperCase(Locale.ROOT) + first.substring(1).toLowerCase(Locale.ROOT) : first;
    }
}
