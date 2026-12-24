package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.dto.InterviewPackDtos.SendResult;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * INT-47: once an interview is booked, each interviewer gets their own email with the Google Meet link and one link to
 * their screen: the candidate's details and the feedback form. The Meet invite, which the candidate is on too, never
 * mentions that screen. The email holds links only; the screen opens after signing in, for the people on that interview.
 */
@Service
@RequiredArgsConstructor
public class InterviewBriefingService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM yyyy, h:mm a", Locale.ENGLISH);

    private final InterviewRepository interviewRepository;
    private final InterviewPanels panels;
    private final InterviewPackService packs;
    private final Members members;
    private final MailClient mailClient;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    /** The hiring team sends it (again), e.g. when Gmail wasn't connected at booking. */
    @Transactional
    public SendResult send(AppUser actor, UUID interviewId, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        Interview interview = interviewRepository.findById(interviewId).orElseThrow(() -> new NotFoundException("Interview not found"));
        if (interview.getStatus() == InterviewStatus.CANCELLED) {
            throw new IllegalArgumentException("This interview was cancelled");
        }
        if (interview.interviewers().isEmpty()) {
            throw new IllegalArgumentException("This interview has no interviewers yet. Add them under Reschedule");
        }
        return email(actor, interview, panels.reviewers(interview), baseUrl, true);
    }

    /**
     * Right after booking (or when interviewers change): emails the interviewers and says what happened. The booking
     * already stands, so nothing here undoes it.
     */
    @Transactional
    public String booked(AppUser actor, Interview interview, String baseUrl) {
        return interview.interviewers().isEmpty() ? null : email(actor, interview, panels.reviewers(interview), baseUrl, false).message();
    }

    /** Someone added when the interview moved; the others already have their links. */
    @Transactional
    public String added(AppUser actor, Interview interview, Collection<String> newInterviewers, String baseUrl) {
        return newInterviewers.isEmpty() ? null : email(actor, interview, newInterviewers, baseUrl, false).message();
    }

    private SendResult email(AppUser actor, Interview interview, Collection<String> interviewers, String baseUrl, boolean askToConnect) {
        Map<String, AppUser> staff = members.activeUsers().stream().filter(u -> u.isActive() && accessPolicy.has(u, Capability.VIEW_INTERVIEWS))
                .collect(Collectors.toMap(u -> u.getEmail().toLowerCase(Locale.ROOT), u -> u, (a, b) -> a));
        List<String> missing = packs.missing(interview.getApplication(), interview.getRound());
        List<String> sent = new ArrayList<>();
        List<String> notSent = new ArrayList<>();
        for (String email : interviewers) {
            AppUser to = staff.get(email.toLowerCase(Locale.ROOT));
            if (to == null) {
                notSent.add(email + " can't open the page: add them under Users as an interviewer first");
                continue;
            }
            try {
                mailClient.send(new MailClient.Email(to.getEmail(), "Your interview with " + interview.getApplication().getCandidate().getName()
                        + ": " + interview.getApplication().getJob().getTitle(), body(actor, to, interview, missing, baseUrl)));
                sent.add(name(to));
            } catch (CalendarNotConnectedException e) {
                if (askToConnect && sent.isEmpty()) {
                    throw e; // the page asks to connect Google; nothing has gone yet
                }
                return new SendResult(sent, notSent, "The interviewers weren't emailed their link to the candidate's details and feedback form, "
                        + "because Gmail isn't connected. Connect Google, then click Email the interviewers on this interview.");
            } catch (CalendarException e) {
                notSent.add(name(to) + ": " + e.getMessage());
            }
        }
        if (!sent.isEmpty()) {
            auditService.record(actor, AuditAction.INTERVIEW_PACK_SENT, "Interview", interview.getId(), Map.of("interviewers", sent.size()));
        }
        String message = (sent.isEmpty() ? "No interviewer was emailed the candidate's details."
                : "Emailed the link to the candidate's details and feedback form to " + String.join(", ", sent) + ".")
                + (notSent.isEmpty() ? "" : " Not emailed: " + String.join("; ", notSent) + ".");
        return new SendResult(sent, notSent, message);
    }

    private static String body(AppUser actor, AppUser to, Interview i, List<String> missing, String baseUrl) {
        boolean over = i.getEndAt().isBefore(Instant.now());
        return "Hi " + name(to).strip().split("\\s+")[0] + ",\n\n"
                + (over ? "You interviewed " : "You're interviewing ") + i.getApplication().getCandidate().getName() + " for "
                + i.getApplication().getJob().getTitle() + (i.getRound() == null ? "" : " (" + i.getRound().getLabel() + ")") + ".\n\n"
                + "When: " + WHEN.format(i.getStartAt().atZone(INDIA)) + " India time, "
                + Duration.between(i.getStartAt(), i.getEndAt()).toMinutes() + " minutes\n"
                + (i.getMeetLink() == null ? "" : "Google Meet: " + i.getMeetLink() + "\n")
                + "\nCandidate details and feedback form: " + baseUrl + "interviews/" + i.getId() + "/feedback\n"
                + "Sign in with Google as " + to.getEmail() + ".\n\n"
                + "Before: read the résumé, the AI interview review, the coding pull request and its review, and any earlier "
                + "interviews and recordings.\n"
                + (missing.isEmpty() ? "" : "Not there yet: " + String.join(", ", missing) + ".\n")
                + "After: rate the skills this role needs and choose Accepted or Rejected.\n\n"
                + "This page is for the interviewers only. The candidate gets just the Google Meet invite.\n\nThanks,\n" + name(actor);
    }

    private static String name(AppUser u) {
        return StringUtils.hasText(u.getName()) ? u.getName() : u.getEmail();
    }
}
