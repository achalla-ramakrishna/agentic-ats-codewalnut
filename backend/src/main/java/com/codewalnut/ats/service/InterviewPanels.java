package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.repository.InterviewRequestRepository;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Who owes feedback on an interview. For an in person or HR round (INT-40) that is the interviewers: whoever only
 * arranged it (the organiser or the scheduler) can read the feedback without writing their own. For an interview
 * without a round it stays the organiser and the listed interviewers (INT-25).
 */
@Component
@RequiredArgsConstructor
public class InterviewPanels {

    private final InterviewRequestRepository requestRepository;

    public Set<String> reviewers(Interview interview) {
        return reviewers(List.of(interview)).get(interview.getId());
    }

    /** Per interview, the emails (lower-case) of the people who owe feedback. */
    public Map<UUID, Set<String>> reviewers(Collection<Interview> interviews) {
        List<UUID> withRound = interviews.stream().filter(i -> i.getRound() != null).map(Interview::getId).toList();
        Map<UUID, InterviewRequest> requests = withRound.isEmpty() ? Map.of()
                : requestRepository.findByInterviewIdIn(withRound).stream()
                        .collect(Collectors.toMap(InterviewRequest::getInterviewId, r -> r, (a, b) -> a));
        Map<UUID, Set<String>> out = new LinkedHashMap<>();
        for (Interview i : interviews) {
            out.put(i.getId(), reviewers(i, requests.get(i.getId())));
        }
        return out;
    }

    private static Set<String> reviewers(Interview i, InterviewRequest request) {
        if (i.getRound() == null || i.interviewers().isEmpty()) {
            return InterviewFeedbackService.panel(i);
        }
        Set<String> invited = lower(i.interviewers());
        if (request == null) {
            return invited;
        }
        // The scheduler is on the calendar invite too. Someone added or replaced when it was moved counts as an interviewer.
        Set<String> asked = lower(Arrays.asList(request.getInterviewers().split(",")));
        String scheduler = request.getSchedulerEmail() == null ? null : request.getSchedulerEmail().strip().toLowerCase(Locale.ROOT);
        Set<String> interviewers = invited.stream().filter(e -> !e.equals(scheduler) || asked.contains(e))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return interviewers.isEmpty() ? invited : interviewers;
    }

    private static Set<String> lower(Collection<String> emails) {
        return emails.stream().filter(StringUtils::hasText).map(e -> e.strip().toLowerCase(Locale.ROOT))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
