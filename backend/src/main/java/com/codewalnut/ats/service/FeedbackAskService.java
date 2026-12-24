package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.dto.FeedbackDtos.AskFeedbackResult;
import com.codewalnut.ats.repository.InterviewFeedbackRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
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
 * INT-41: asks the interviewers for their feedback once an interview has started: one email each, from the sender's
 * Gmail, with a link that opens the feedback form after they sign in. The hiring team clicks it; where an opening's
 * Autopilot is on, it asks by itself.
 */
@Service
@RequiredArgsConstructor
public class FeedbackAskService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);

    private final InterviewRepository interviewRepository;
    private final InterviewFeedbackRepository feedbackRepository;
    private final InterviewPanels panels;
    private final Members members;
    private final MailClient mailClient;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    /** The interviewers who haven't submitted feedback yet (a draft doesn't count). */
    @Transactional(readOnly = true)
    public List<String> owing(Interview interview) {
        Set<String> given = feedbackRepository.findByInterviewIdOrderBySubmittedAtAsc(interview.getId()).stream()
                .filter(f -> !f.isDraft()).map(InterviewFeedback::getAuthorEmail).collect(Collectors.toSet());
        return panels.reviewers(interview).stream().filter(e -> !given.contains(e)).toList();
    }

    @Transactional
    public AskFeedbackResult ask(AppUser actor, UUID interviewId, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        Interview interview = interviewRepository.findById(interviewId).orElseThrow(() -> new NotFoundException("Interview not found"));
        if (interview.getStatus() == InterviewStatus.CANCELLED) {
            throw new IllegalArgumentException("This interview was cancelled");
        }
        if (interview.getStartAt().isAfter(Instant.now())) {
            throw new IllegalArgumentException("This interview hasn't started yet");
        }
        List<String> owing = owing(interview);
        if (owing.isEmpty()) {
            throw new IllegalArgumentException("Everyone has already given their feedback");
        }
        Map<String, AppUser> staff = members.activeUsers().stream().filter(u -> u.isActive() && accessPolicy.has(u, Capability.VIEW_INTERVIEWS))
                .collect(Collectors.toMap(u -> u.getEmail().toLowerCase(Locale.ROOT), u -> u, (a, b) -> a));
        List<String> asked = new ArrayList<>();
        List<String> notAsked = new ArrayList<>();
        for (String email : owing) {
            AppUser to = staff.get(email);
            if (to == null) {
                notAsked.add(email + " can't open the form: add them under Users as an interviewer first");
                continue;
            }
            try {
                mailClient.send(new MailClient.Email(to.getEmail(), "Your feedback on " + interview.getApplication().getCandidate().getName()
                        + ": " + interview.getApplication().getJob().getTitle(), body(actor, to, interview, baseUrl)));
                asked.add(name(to));
            } catch (CalendarNotConnectedException e) {
                throw e; // the page asks to connect Google; nothing has gone yet
            } catch (CalendarException e) {
                notAsked.add(name(to) + ": " + e.getMessage());
            }
        }
        if (!asked.isEmpty()) {
            auditService.record(actor, AuditAction.INTERVIEW_FEEDBACK_ASKED, "Interview", interviewId, Map.of("asked", asked.size()));
        }
        String message = (asked.isEmpty() ? "Nobody was emailed." : "Asked " + String.join(", ", asked) + " for feedback.")
                + (notAsked.isEmpty() ? "" : " Not emailed: " + String.join("; ", notAsked) + ".");
        return new AskFeedbackResult(asked, notAsked, message);
    }

    private static String body(AppUser actor, AppUser to, Interview i, String baseUrl) {
        String round = i.getRound() == null ? "interview" : i.getRound().getLabel();
        return "Hi " + name(to).strip().split("\\s+")[0] + ",\n\n"
                + "Thank you for interviewing " + i.getApplication().getCandidate().getName() + " for "
                + i.getApplication().getJob().getTitle() + " (" + round + ", " + WHEN.format(i.getStartAt().atZone(INDIA)) + " India time).\n\n"
                + "Please add your feedback while it's fresh: your ratings, strengths, concerns and whether you'd hire. "
                + "The next step waits for it.\n\n"
                + "Open the form: " + baseUrl + "interviews/" + i.getId() + "/feedback\n"
                + "Sign in with Google as " + to.getEmail() + ".\n\n"
                + "Only CodeWalnut staff see feedback; the candidate never does.\n\nThanks,\n" + name(actor);
    }

    private static String name(AppUser u) {
        return StringUtils.hasText(u.getName()) ? u.getName() : u.getEmail();
    }
}
