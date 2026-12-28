package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.dto.InterviewPackDtos.AiInterview;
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
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * INT-47, INT-57: once an interview is booked, each interviewer gets their own email with the Google Meet link, the candidate's work
 * (résumé and AI score sheet attached, the pull request and the AI interview's result) and one link to their screen: the same
 * details and the feedback form. INT-58: whoever books, and the people chosen under Users, are copied. The Meet invite, which the
 * candidate is on too, never mentions any of it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InterviewBriefingService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM yyyy, h:mm a", Locale.ENGLISH);

    private final InterviewRepository interviewRepository;
    private final InterviewPanels panels;
    private final InterviewPackService packs;
    private final CodeReviewSheets sheets;
    private final Members members;
    private final InterviewCopies copies;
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
        List<AppUser> copied = copies.of(actor);
        List<String> missing = packs.missing(interview.getApplication(), interview.getRound());
        List<String> sent = new ArrayList<>();
        List<String> notSent = new ArrayList<>();
        MailClient.Attachment sheet = null;
        List<String> files = List.of();
        for (String email : interviewers) {
            AppUser to = staff.get(email.toLowerCase(Locale.ROOT));
            if (to == null) {
                notSent.add(email + " can't open the page: add them under Users as an interviewer first");
                continue;
            }
            InterviewPackService.Brief brief = packs.brief(to, interview);
            if (sheet == null && brief.codeReview() != null) {
                sheet = sheet(brief);
            }
            List<MailClient.Attachment> attachments = attachments(brief, sheet);
            files = attachments.stream().map(MailClient.Attachment::fileName).toList();
            List<String> cc = copied.stream().map(AppUser::getEmail).filter(e -> !e.equalsIgnoreCase(to.getEmail())).toList();
            try {
                mailClient.send(new MailClient.Email(to.getEmail(), "Your interview with " + interview.getApplication().getCandidate().getName()
                        + ": " + interview.getApplication().getJob().getTitle(), body(actor, to, interview, brief, sheet != null, missing, baseUrl), attachments, cc));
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
            auditService.record(actor, AuditAction.INTERVIEW_PACK_SENT, "Interview", interview.getId(), Map.of("interviewers", sent.size(), "files", files.size()));
        }
        String message = (sent.isEmpty() ? "No interviewer was emailed the candidate's details."
                : "Emailed the link to the candidate's details and feedback form to " + String.join(", ", sent)
                        + (files.isEmpty() ? "" : ", with " + files.size() + (files.size() == 1 ? " file" : " files") + " attached") + "."
                        + (copied.isEmpty() ? "" : " Copied: " + String.join(", ", copied.stream().map(InterviewBriefingService::name).toList()) + "."))
                + (notSent.isEmpty() ? "" : " Not emailed: " + String.join("; ", notSent) + ".");
        return new SendResult(sent, notSent, message);
    }

    /** Null when it can't be drawn: the interview is booked and the page has the rest. */
    private MailClient.Attachment sheet(InterviewPackService.Brief brief) {
        try {
            CodeReviewSheets.Pdf pdf = sheets.toSend(brief.work());
            return new MailClient.Attachment(pdf.name(), "application/pdf", pdf.bytes());
        } catch (RuntimeException e) {
            log.warn("The score sheet of assignment {} couldn't be attached: {}", brief.work().getId(), e.getMessage());
            return null;
        }
    }

    private static List<MailClient.Attachment> attachments(InterviewPackService.Brief brief, MailClient.Attachment sheet) {
        List<MailClient.Attachment> out = new ArrayList<>();
        if (brief.file() != null) {
            out.add(new MailClient.Attachment(brief.file().getFileName(), brief.file().getContentType(), brief.file().getData()));
        }
        if (sheet != null) {
            out.add(sheet);
        }
        return out;
    }

    /** The candidate's work in a few lines; empty when there is nothing yet. */
    private static String work(InterviewPackService.Brief brief, boolean sheetAttached, String baseUrl) {
        StringBuilder out = new StringBuilder();
        if (brief.file() != null) {
            out.append("- Résumé: attached\n");
        }
        for (AiInterview a : brief.aiInterviews()) {
            out.append("- AI interview, ").append(a.title()).append(": ").append(a.score() == null ? "no score yet" : a.score() + "/100").append('.')
                    .append(sentence(a.summary())).append(a.canOpen() ? "\n  " + baseUrl + "ai-reviews/" + a.inviteId() : "").append('\n');
        }
        if (brief.coding() != null && StringUtils.hasText(brief.coding().prUrl())) {
            out.append("- Coding assignment: ").append(brief.coding().prUrl()).append(brief.coding().verdict() == null ? "" : " (" + brief.coding().verdict() + ")")
                    .append('\n');
        }
        if (brief.codeReview() != null) {
            out.append("- AI code review: ").append(brief.codeReview().score()).append("/100").append(sheetAttached ? ", score sheet attached." : ".")
                    .append(sentence(brief.codeReview().summary())).append(brief.codeReview().outdated() ? " They sent another link after this review." : "")
                    .append('\n');
        }
        return out.isEmpty() ? "" : "\nThe candidate's work:\n" + out;
    }

    private static String sentence(String text) {
        return StringUtils.hasText(text) ? " " + text.strip().replaceAll("\\s+", " ") : "";
    }

    private static String body(AppUser actor, AppUser to, Interview i, InterviewPackService.Brief brief, boolean sheetAttached, List<String> missing,
            String baseUrl) {
        boolean over = i.getEndAt().isBefore(Instant.now());
        return "Hi " + name(to).strip().split("\\s+")[0] + ",\n\n"
                + (over ? "You interviewed " : "You're interviewing ") + i.getApplication().getCandidate().getName() + " for "
                + i.getApplication().getJob().getTitle() + (i.getRound() == null ? "" : " (" + i.getRound().getLabel() + ")") + ".\n\n"
                + "When: " + WHEN.format(i.getStartAt().atZone(INDIA)) + " India time, "
                + Duration.between(i.getStartAt(), i.getEndAt()).toMinutes() + " minutes\n"
                + (i.getMeetLink() == null ? "" : "Google Meet: " + i.getMeetLink() + "\n")
                + (StringUtils.hasText(i.getApplication().getCandidate().getEmail())
                        ? "Candidate's email: " + i.getApplication().getCandidate().getEmail() + "\n" : "")
                + work(brief, sheetAttached, baseUrl)
                + "\nCandidate details and feedback form: " + baseUrl + "interviews/" + i.getId() + "/feedback\n"
                + "Sign in with Google as " + to.getEmail() + ".\n\n"
                + "Before: read their work and, on that page, any earlier interviews and recordings.\n"
                + (missing.isEmpty() ? "" : "Not there yet: " + String.join(", ", missing) + ".\n")
                + "After: rate the skills this role needs and choose Accepted or Rejected.\n\n"
                + "This email and that page are for the interviewers and the hiring team only, so please don't forward them. The candidate gets just the "
                + "Google Meet invite.\n\nThanks,\n" + name(actor);
    }

    private static String name(AppUser u) {
        return StringUtils.hasText(u.getName()) ? u.getName() : u.getEmail();
    }
}
