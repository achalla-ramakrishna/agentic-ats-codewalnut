package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Who may open one AI interview (AINT-28, AINT-39), and who only sees the interviewer's version of it (INT-49). */
@Component
@RequiredArgsConstructor
class AiReviewAccess {

    enum Level {
        /** Hiring staff who see candidates, and the reviewer whose list it is on (or anyone's, when unassigned). */
        FULL,
        /** On an interview with this candidate for this opening: may read it, without salary, and gives no verdict. */
        INTERVIEWER,
        NONE
    }

    private final AccessPolicy accessPolicy;
    private final InterviewRepository interviews;

    Level of(AppUser user, AssessmentInvite invite) {
        String assigned = invite.getAssignedReviewerEmail();
        if (accessPolicy.has(user, Capability.VIEW_CANDIDATES) || (accessPolicy.has(user, Capability.REVIEW_AI_INTERVIEWS)
                && (assigned == null || assigned.equalsIgnoreCase(user.getEmail())))) {
            return Level.FULL;
        }
        String me = user.getEmail().toLowerCase(Locale.ROOT);
        boolean interviewing = accessPolicy.has(user, Capability.VIEW_INTERVIEWS)
                && interviews.findByApplicationIdOrderByStartAtDesc(invite.getApplication().getId()).stream()
                        .anyMatch(i -> i.getStatus() != InterviewStatus.CANCELLED && InterviewFeedbackService.onPanel(i, me));
        return interviewing ? Level.INTERVIEWER : Level.NONE;
    }
}
