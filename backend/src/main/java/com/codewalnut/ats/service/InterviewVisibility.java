package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Which interviews someone may open: all of them for staff who see candidates, the ones they are on for interviewers,
 * and for HR (INT-51) every HR round plus the earlier interviews of the candidates HR takes over. HR doesn't see the
 * candidate list.
 */
@Component
@RequiredArgsConstructor
class InterviewVisibility {

    private final AccessPolicy accessPolicy;
    private final HrRounds hrRounds;

    boolean sees(AppUser user, Interview i) {
        return accessPolicy.has(user, Capability.VIEW_CANDIDATES)
                || InterviewFeedbackService.onPanel(i, user.getEmail().toLowerCase(Locale.ROOT)) || runsHrRound(user, i.getRound())
                || accessPolicy.has(user, Capability.RUN_HR_ROUNDS) && hrRounds.handles(i.getApplication());
    }

    boolean runsHrRound(AppUser user, InterviewRound round) {
        return round == InterviewRound.HR && accessPolicy.has(user, Capability.RUN_HR_ROUNDS);
    }
}
