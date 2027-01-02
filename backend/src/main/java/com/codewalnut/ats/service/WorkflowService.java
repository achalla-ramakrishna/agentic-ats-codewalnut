package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEvent;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.ClientShare;
import com.codewalnut.ats.domain.DocumentRequest;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.domain.JobStatus;
import com.codewalnut.ats.domain.Message;
import com.codewalnut.ats.domain.MessageAuthorType;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.dto.WorkflowDtos.Booking;
import com.codewalnut.ats.dto.WorkflowDtos.ClientStatus;
import com.codewalnut.ats.dto.WorkflowDtos.Contact;
import com.codewalnut.ats.dto.WorkflowDtos.InterviewStatus;
import com.codewalnut.ats.dto.WorkflowDtos.NextStep;
import com.codewalnut.ats.dto.WorkflowDtos.Opening;
import com.codewalnut.ats.dto.WorkflowDtos.TestStatus;
import com.codewalnut.ats.dto.WorkflowDtos.Timeline;
import com.codewalnut.ats.dto.WorkflowDtos.TimelineItem;
import com.codewalnut.ats.dto.WorkflowDtos.WorkflowBoard;
import com.codewalnut.ats.dto.WorkflowDtos.WorkflowRow;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.ClientShareRepository;
import com.codewalnut.ats.repository.DocumentRequestRepository;
import com.codewalnut.ats.repository.InterviewFeedbackRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * The workflow view (WF-01…WF-06, ADR-0022): for every candidate, who contacted them and how, what
 * happened (tests, interviews, client, documents), whether they're waiting on us, and a suggested
 * next step. Built from what the app already records; calls and messages outside the app can be
 * logged. Suggestions are simple rules, never AI, and never change anything.
 */
@Service
@RequiredArgsConstructor
public class WorkflowService {

    static final int MAX_ROWS = 2000;
    static final Duration QUIET = Duration.ofDays(7);

    private static final Set<Stage> CLOSED = EnumSet.of(Stage.REJECTED, Stage.WITHDRAWN, Stage.JOINED);
    private static final Set<Stage> EARLY = EnumSet.of(Stage.SOURCED);

    /** The filters the page offers, in order. */
    static final Map<String, Predicate<WorkflowRow>> FILTERS = new LinkedHashMap<>();

    static {
        FILTERS.put("active", r -> !r.closed());
        FILTERS.put("urgent", r -> !r.closed() && r.nextStep() != null && r.nextStep().urgent());
        FILTERS.put("reply", WorkflowRow::awaitingReply);
        // Past screening someone has clearly been in touch, even if it isn't recorded here.
        FILTERS.put("never", r -> !r.closed() && r.contacts() == 0 && EARLY.contains(Stage.valueOf(r.stage())));
        FILTERS.put("quiet", r -> !r.closed() && r.lastContact() != null
                && r.lastContact().at().isBefore(Instant.now().minus(QUIET)));
        FILTERS.put("closed", WorkflowRow::closed);
    }


    /** Ways a recruiter can log contact made outside the app. */
    static final Map<String, String> HOW = Map.of(
            "CALL", "Call",
            "WHATSAPP", "WhatsApp (outside the app)",
            "EMAIL", "Email (outside the app)",
            "MEETING", "Met in person",
            "OTHER", "Other contact");

    private final ApplicationRepository applicationRepository;
    private final ApplicationEventRepository eventRepository;
    private final MessageRepository messageRepository;
    private final AssessmentInviteRepository inviteRepository;
    private final InterviewRepository interviewRepository;
    private final InterviewFeedbackRepository feedbackRepository;
    private final ClientShareRepository shareRepository;
    private final DocumentRequestRepository documentRequestRepository;
    private final JobOpeningRepository jobRepository;
    private final com.codewalnut.ats.repository.InterviewSlotRepository slotRepository;
    private final com.codewalnut.ats.repository.CandidateDocumentRepository documentRepository;
    private final com.codewalnut.ats.repository.InterviewRequestRepository requestRepository;
    private final OfferService offers;
    private final InterviewPanels panels;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    // ---- the board ----

    @Transactional(readOnly = true)
    public WorkflowBoard board(AppUser actor, UUID jobId) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        // Over the cap, the most recently active people are kept.
        List<Application> applications = jobId != null
                ? applicationRepository.findByJobIdOrderByCandidateNameAsc(jobId).stream().limit(MAX_ROWS).toList()
                : applicationRepository.findByJobStatusNotOrderByUpdatedAtDesc(JobStatus.CLOSED,
                        org.springframework.data.domain.PageRequest.of(0, MAX_ROWS));
        List<WorkflowRow> rows = rows(applications, Instant.now());
        Map<String, Long> counts = new LinkedHashMap<>();
        FILTERS.forEach((key, filter) -> counts.put(key, rows.stream().filter(filter).count()));
        List<Opening> openings = jobRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(j -> new Opening(j.getId(), j.getTitle(), j.getClient() == null ? null : j.getClient().getName(), j.getStatus().name()))
                .toList();
        return new WorkflowBoard(rows, counts, openings, accessPolicy.has(actor, Capability.MESSAGE_CANDIDATES));
    }

    List<WorkflowRow> rows(List<Application> applications, Instant now) {
        if (applications.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = applications.stream().map(Application::getId).toList();
        Map<UUID, List<ApplicationEvent>> events = eventRepository.findByApplicationIdIn(ids).stream()
                .collect(Collectors.groupingBy(e -> e.getApplication().getId()));
        Map<UUID, List<Message>> messages = messageRepository.findByApplicationIdInAndChannel(ids, MessageChannel.CANDIDATE).stream()
                .collect(Collectors.groupingBy(m -> m.getApplication().getId()));
        Map<UUID, List<AssessmentInvite>> invites = inviteRepository.findByApplicationIdInOrderBySentAtDesc(ids).stream()
                .filter(i -> i.getStatus() != AssessmentInvite.Status.CANCELLED)
                .collect(Collectors.groupingBy(i -> i.getApplication().getId()));
        List<Interview> allInterviews = interviewRepository.findByApplicationIdIn(ids);
        Map<UUID, List<Interview>> interviews = allInterviews.stream().collect(Collectors.groupingBy(i -> i.getApplication().getId()));
        Map<UUID, List<InterviewFeedback>> submitted = allInterviews.isEmpty() ? Map.of()
                : feedbackRepository.findByInterviewIdIn(allInterviews.stream().map(Interview::getId).toList()).stream()
                        .filter(f -> !f.isDraft())
                        .collect(Collectors.groupingBy(InterviewFeedback::getInterviewId));
        Map<UUID, Set<String>> reviewers = panels.reviewers(allInterviews);
        // INT-42: HR rounds being arranged (the candidate was asked for times).
        Set<UUID> hrArranging = requestRepository.findByApplicationIdIn(ids).stream()
                .filter(r -> r.getRound() == InterviewRound.HR && (InterviewRequest.WAITING.equals(r.getStatus())
                        || InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus())))
                .map(InterviewRequest::getApplicationId).collect(Collectors.toSet());
        Map<UUID, com.codewalnut.ats.domain.Offer> offered = offers.current(ids);
        Map<UUID, ClientShare> shares = shareRepository.findByApplicationIdIn(ids).stream()
                .filter(s -> s.getRevokedAt() == null)
                .collect(Collectors.toMap(s -> s.getApplication().getId(), s -> s, (a, b) -> a));
        Set<UUID> withResume = new java.util.HashSet<>();
        for (Object[] r : documentRepository.kindsFor(applications.stream().map(a -> a.getCandidate().getId()).distinct().toList())) {
            if (r[1] == com.codewalnut.ats.domain.DocumentKind.ORIGINAL_RESUME) {
                withResume.add((UUID) r[0]);
            }
        }
        Map<UUID, com.codewalnut.ats.domain.InterviewSlot> slots = slotRepository.findByApplicationIdIn(ids).stream()
                .collect(Collectors.toMap(com.codewalnut.ats.domain.InterviewSlot::getApplicationId, s -> s, (x, y) -> x));
        Map<UUID, List<DocumentRequest>> pendingDocs = documentRequestRepository
                .findByCandidateIdIn(applications.stream().map(a -> a.getCandidate().getId()).distinct().toList()).stream()
                .filter(d -> d.getFulfilledAt() == null)
                .collect(Collectors.groupingBy(DocumentRequest::getCandidateId));

        List<WorkflowRow> rows = new ArrayList<>();
        for (Application a : applications) {
            rows.add(row(a, events.getOrDefault(a.getId(), List.of()), messages.getOrDefault(a.getId(), List.of()),
                    invites.getOrDefault(a.getId(), List.of()), interviews.getOrDefault(a.getId(), List.of()), submitted, reviewers,
                    hrArranging.contains(a.getId()), offered.get(a.getId()), shares.get(a.getId()), pendingDocs.getOrDefault(a.getCandidate().getId(), List.of()), slots.get(a.getId()),
                    withResume.contains(a.getCandidate().getId()), now));
        }
        // Most pressing first: someone waiting on us, then urgent steps, then longest since contact.
        rows.sort(Comparator.comparing((WorkflowRow r) -> r.closed())
                .thenComparing(r -> !r.awaitingReply())
                .thenComparing(r -> r.nextStep() == null || !r.nextStep().urgent())
                .thenComparing(r -> r.lastContact() == null ? r.addedAt() : r.lastContact().at(),
                        Comparator.nullsFirst(Comparator.naturalOrder())));
        return rows;
    }

    private WorkflowRow row(Application a, List<ApplicationEvent> events, List<Message> messages, List<AssessmentInvite> invites,
            List<Interview> interviews, Map<UUID, List<InterviewFeedback>> submitted, Map<UUID, Set<String>> reviewers,
            boolean hrArranging, com.codewalnut.ats.domain.Offer offer, ClientShare share, List<DocumentRequest> pendingDocs,
            com.codewalnut.ats.domain.InterviewSlot slot, boolean hasResume, Instant now) {
        // Contacts: every way we reached the candidate.
        List<Contact> contacts = new ArrayList<>();
        Message lastCandidateMessage = null;
        Message lastStaffMessage = null;
        for (Message m : messages) {
            if (m.getAuthorType() == MessageAuthorType.STAFF) {
                contacts.add(new Contact(m.getCreatedAt(), how(m), m.getAuthorEmail()));
                lastStaffMessage = later(lastStaffMessage, m);
            } else if (m.getAuthorType() == MessageAuthorType.CANDIDATE) {
                lastCandidateMessage = later(lastCandidateMessage, m);
            }
        }
        for (ApplicationEvent e : events) {
            String how = switch (e.getType()) {
                case TEST_SENT -> "Test sent";
                case INTERVIEW_SCHEDULED -> "Interview invite";
                case INTERVIEW_MOVED -> "Interview rescheduled";
                case DOCS_REQUESTED -> "Documents requested";
                case CONTACT_LOGGED -> loggedHow(e.getNote());
                default -> null;
            };
            if (how != null) {
                contacts.add(new Contact(e.getCreatedAt(), how, e.getActorEmail()));
            }
        }
        invites.stream().filter(i -> i.getLastRemindedAt() != null)
                .forEach(i -> contacts.add(new Contact(i.getLastRemindedAt(), "Test reminder", i.getSentBy())));
        Contact last = contacts.stream().max(Comparator.comparing(Contact::at)).orElse(null);
        boolean awaitingReply = lastCandidateMessage != null
                && (lastStaffMessage == null || lastCandidateMessage.getCreatedAt().isAfter(lastStaffMessage.getCreatedAt()));

        Stage stage = a.getStage();
        Instant inStageSince = events.stream()
                .filter(e -> (e.getType() == ApplicationEventType.STAGE_CHANGED || e.getType() == ApplicationEventType.CREATED)
                        && e.getToStage() == stage)
                .map(ApplicationEvent::getCreatedAt)
                .max(Comparator.naturalOrder())
                .orElse(a.getCreatedAt());

        AssessmentInvite invite = invites.stream().max(Comparator.comparing(AssessmentInvite::getSentAt)).orElse(null);
        TestStatus test = invite == null ? null : new TestStatus(invite.getAssessment().getTitle(), testStatus(invite),
                invite.getPercent(), passed(invite), invite.getSubmittedAt() != null ? invite.getSubmittedAt() : invite.getSentAt());

        Interview interview = pickInterview(interviews, now);
        InterviewStatus interviewStatus = interview == null ? null : new InterviewStatus(interview.getId(),
                interview.getStatus() == com.codewalnut.ats.domain.InterviewStatus.CANCELLED ? "CANCELLED"
                        : interview.getStartAt().isAfter(now) ? "UPCOMING" : "DONE",
                interview.getStartAt(), submitted.getOrDefault(interview.getId(), List.of()).size(),
                reviewers.get(interview.getId()).size());

        JobOpening job = a.getJob();
        ClientStatus client = share == null ? null
                : new ClientStatus(share.getClient().getName(), share.getSharedAt(), share.getLastViewedAt());

        Instant lastActivity = java.util.stream.Stream.concat(events.stream().map(ApplicationEvent::getCreatedAt),
                        messages.stream().map(Message::getCreatedAt))
                .max(Comparator.naturalOrder()).orElse(a.getCreatedAt());

        boolean closed = CLOSED.contains(stage);
        NextStep next = closed ? null : nextStep(stage, job.getClient() != null, last, awaitingReply, invite, interviewStatus,
                interview, client, pendingDocs, inStageSince, a.getCreatedAt(), now);
        if (!closed) {
            next = hrRound(next, stage, latest(interviews, InterviewRound.IN_PERSON), latest(interviews, InterviewRound.HR), hrArranging,
                    submitted, reviewers, now);
            next = offerStep(next, offer == null ? null : offer.getStatus());
        }
        // PIPE-24: they picked a slot; the invite still has to go out (a reply to them still comes first).
        Booking booking = slot == null ? null : new Booking(slot.getStartAt(), slot.getTimeZone(), slot.getInterviewId() != null);
        com.codewalnut.ats.dto.WorkflowDtos.Communication comm = communication(stage, CLOSED.contains(stage),
                StringUtils.hasText(a.getCandidate().getEmail()), hasResume, messages, booking, interviewStatus, awaitingReply, now);
        if (!closed && booking != null && !booking.scheduled() && slot.getStartAt().isAfter(now) && !awaitingReply) {
            next = new NextStep("SEND_INVITE", "Slot booked: send the interview invite", true);
        }

        return new WorkflowRow(a.getId(), job.getId(), job.getTitle(), job.getClient() == null ? null : job.getClient().getName(),
                a.getCandidate().getId(), a.getCandidate().getName(), StringUtils.hasText(a.getCandidate().getPhone()),
                StringUtils.hasText(a.getCandidate().getEmail()), stage.name(), stage.getLabel(), closed, inStageSince,
                a.getCreatedAt(), last, contacts.size(), awaitingReply,
                lastCandidateMessage == null ? null : lastCandidateMessage.getCreatedAt(), test, interviewStatus, client,
                pendingDocs.size(), next, lastActivity, emailsSent(messages), booking, hasResume,
                comm.step(), comm.due());
    }

    static final Duration NUDGE_AFTER = Duration.ofDays(3);

    /**
     * The outreach sequence (PIPE-25): résumé request → résumé → booking link → booked → invite →
     * screening call, with one nudge after three days at each wait. Only Applied candidates get the
     * first emails; anyone who wrote to us is left for a person to answer.
     */
    static com.codewalnut.ats.dto.WorkflowDtos.Communication communication(Stage stage, boolean closed, boolean hasEmail,
            boolean hasResume, List<Message> messages, Booking booking, InterviewStatus interview, boolean awaitingReply, Instant now) {
        Map<String, Instant> sent = new java.util.HashMap<>();
        for (Message m : messages) {
            if (m.getAuthorType() == MessageAuthorType.STAFF && m.isEmailed()) {
                // An email without a template (written freely, or before templates were recorded) counts as
                // having asked, so nobody gets the first email twice.
                String key = m.getTemplateKey() != null ? m.getTemplateKey() : "resume_request";
                sent.merge(key, m.getCreatedAt(), (x, y) -> x.isAfter(y) ? x : y);
            }
        }
        boolean screened = interview != null && "DONE".equals(interview.status());
        boolean scheduled = (booking != null && booking.scheduled()) || (interview != null && "UPCOMING".equals(interview.status()));
        String step = screened ? "SCREENED"
                : scheduled ? "SCHEDULED"
                : booking != null ? "BOOKED"
                : sent.containsKey("book_slot") ? "INVITED_TO_BOOK"
                // Asked whether they'll take an AI interview (ADR-0030): a person sends the link when they say yes.
                : sent.containsKey("ai_interview_ask") ? "AI_INTERVIEW_ASKED"
                : hasResume ? "RESUME_RECEIVED"
                : sent.containsKey("resume_request") || sent.containsKey("follow_up") ? "RESUME_ASKED"
                : "NEW";
        String due = null;
        if (!closed && hasEmail && !awaitingReply) {
            boolean applied = stage == Stage.SOURCED;
            Instant nudge = now.minus(NUDGE_AFTER);
            due = switch (step) {
                case "BOOKED" -> booking.startAt().isAfter(now) ? "SEND_INVITE" : null;
                case "NEW" -> applied ? "RESUME_REQUEST" : null;
                case "RESUME_RECEIVED" -> applied ? "BOOKING_LINK" : null;
                case "RESUME_ASKED" -> applied && !sent.containsKey("follow_up") && sent.containsKey("resume_request")
                        && sent.get("resume_request").isBefore(nudge) ? "RESUME_FOLLOW_UP" : null;
                case "INVITED_TO_BOOK" -> !sent.containsKey("booking_reminder") && sent.get("book_slot").isBefore(nudge)
                        ? "BOOKING_REMINDER" : null;
                default -> null;
            };
        }
        return new com.codewalnut.ats.dto.WorkflowDtos.Communication(step, due);
    }

    /** Emails we sent, newest first (at most 8), with the template each came from (PIPE-23). */
    static List<com.codewalnut.ats.dto.WorkflowDtos.EmailSent> emailsSent(List<Message> messages) {
        return messages.stream()
                .filter(m -> m.getAuthorType() == MessageAuthorType.STAFF && m.isEmailed())
                .sorted(Comparator.comparing(Message::getCreatedAt).reversed())
                .limit(8)
                .map(m -> new com.codewalnut.ats.dto.WorkflowDtos.EmailSent(m.getTemplateKey(), m.getSubject(), m.getCreatedAt(),
                        m.getAuthorEmail()))
                .toList();
    }

    /** The suggested next step: the first rule that applies. */
    static NextStep nextStep(Stage stage, boolean clientOpening, Contact last, boolean awaitingReply, AssessmentInvite invite,
            InterviewStatus interview, Interview interviewRow, ClientStatus client, List<DocumentRequest> pendingDocs,
            Instant inStageSince, Instant addedAt, Instant now) {
        if (awaitingReply) {
            return new NextStep("REPLY", "Reply to their message", true);
        }
        if (interview != null && "UPCOMING".equals(interview.status())) {
            return new NextStep("INTERVIEW_SOON", "Interview coming up", false);
        }
        if (interview != null && "DONE".equals(interview.status()) && interview.feedbackGiven() < Math.max(1, interview.panel())
                && stage.ordinal() <= Stage.INTERVIEWED.ordinal()) {
            boolean late = interviewRow.getEndAt().isBefore(now.minus(Duration.ofDays(1)));
            return new NextStep("FEEDBACK", "Collect interview feedback", late);
        }
        if (invite != null && invite.getStatus() == AssessmentInvite.Status.SUBMITTED && invite.getReviewedAt() == null) {
            return new NextStep("REVIEW_TEST", "Review the test result", true);
        }
        if (invite != null && invite.getStatus() == AssessmentInvite.Status.SENT && stage.ordinal() <= Stage.INTERVIEWED.ordinal()) {
            boolean overdue = (invite.getDueAt() != null && invite.getDueAt().isBefore(now))
                    || invite.getSentAt().isBefore(now.minus(Duration.ofDays(2)));
            return overdue ? new NextStep("REMIND_TEST", "Remind them about the test", true)
                    : new NextStep("WAIT_TEST", "Waiting for them to take the test", false);
        }
        if (invite != null && invite.getStatus() == AssessmentInvite.Status.STARTED) {
            return new NextStep("WAIT_TEST", "Waiting for them to finish the test", false);
        }
        if (!pendingDocs.isEmpty()) {
            boolean old = pendingDocs.stream().anyMatch(d -> d.getRequestedAt().isBefore(now.minus(Duration.ofDays(3))));
            return new NextStep("CHASE_DOCS", "Chase the requested documents", old);
        }
        Duration inStage = Duration.between(inStageSince, now);
        boolean stale = inStage.compareTo(Duration.ofDays(3)) > 0;
        return switch (stage) {
            case SOURCED -> {
                if (last == null) {
                    yield new NextStep("FIRST_CONTACT", "Get in touch: email, WhatsApp or call",
                            addedAt.isBefore(now.minus(Duration.ofDays(2))));
                }
                boolean passed = invite != null && Boolean.TRUE.equals(passed(invite));
                boolean failed = invite != null && invite.getStatus() == AssessmentInvite.Status.SUBMITTED
                        && Boolean.FALSE.equals(passed(invite));
                if (failed) {
                    yield new NextStep("DECIDE", "Test not passed: decide whether to continue", false);
                }
                if (interview == null && (passed || invite == null)) {
                    yield new NextStep(passed ? "SCHEDULE" : "TEST_OR_INTERVIEW",
                            passed ? "Passed the test: schedule an interview" : "Send a test or schedule an interview", stale);
                }
                yield new NextStep("DECIDE", "Decide the next stage", stale);
            }
            // Being arranged there is nothing to decide; once the interview is over and answered, there is.
            case SELECTED_FOR_INTERVIEW -> interview != null && "DONE".equals(interview.status())
                    ? new NextStep("DECIDE", "Decide: shortlist or reject", stale) : null;
            case INTERVIEWED -> new NextStep("DECIDE", "Decide: shortlist or reject", stale);
            case SHORTLISTED -> clientOpening && client == null
                    ? new NextStep("SHARE", "Share with the client", stale)
                    : clientOpening
                            ? new NextStep("CLIENT_FOLLOW_UP", "Get the client's feedback or decision", stale)
                            : new NextStep("DECIDE", "Decide: go ahead to the offer or reject", stale);
            case OFFER_SENT -> new NextStep("OFFER_FOLLOW_UP", "Follow up on the offer and confirm the joining date", stale);
            case ON_HOLD -> new NextStep("ON_HOLD", "Talent pool: check back with them",
                    last == null || last.at().isBefore(now.minus(Duration.ofDays(14))));
            default -> null;
        };
    }

    // ---- one candidate's timeline ----

    @Transactional(readOnly = true)
    public Timeline timeline(AppUser actor, UUID applicationId) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        Application a = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new NotFoundException("Candidate entry not found"));
        List<TimelineItem> items = new ArrayList<>();
        for (ApplicationEvent e : eventRepository.findByApplicationIdOrderByCreatedAtDesc(applicationId)) {
            TimelineItem item = item(e);
            if (item != null) {
                items.add(item);
            }
        }
        for (Message m : messageRepository.findByApplicationIdOrderByCreatedAtAsc(applicationId)) {
            items.add(item(m));
        }
        items.sort(Comparator.comparing(TimelineItem::at).reversed());
        return new Timeline(applicationId, a.getCandidate().getName(), a.getJob().getTitle(), items);
    }

    /** Records a call, WhatsApp or meeting that happened outside the app. */
    @Transactional
    public Timeline logContact(AppUser actor, UUID applicationId, String how, String note, HiringStep step) {
        accessPolicy.require(actor, Capability.MESSAGE_CANDIDATES);
        Application a = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new NotFoundException("Candidate entry not found"));
        String label = HOW.get(how == null ? "" : how.toUpperCase(Locale.ROOT));
        if (label == null) {
            throw new IllegalArgumentException("how: choose call, WhatsApp, email, meeting or other");
        }
        String text = StringUtils.hasText(note) ? label + ": " + note.strip() : label;
        eventRepository.save(ApplicationEvent.builder()
                .application(a)
                .type(ApplicationEventType.CONTACT_LOGGED)
                .step(step)
                .note(text)
                .actorEmail(actor.getEmail())
                .build());
        a.setUpdatedAt(Instant.now());
        auditService.record(actor, AuditAction.CONTACT_LOGGED, "Application", applicationId, Map.of("how", how));
        return timeline(actor, applicationId);
    }

    // ---- helpers ----

    private static TimelineItem item(ApplicationEvent e) {
        String note = e.getNote();
        String by = e.getActorEmail();
        return switch (e.getType()) {
            case CREATED -> new TimelineItem(e.getCreatedAt(), "ADDED",
                    "Added" + (e.getToStage() == null ? "" : " at " + e.getToStage().getLabel()), note, by);
            case STAGE_CHANGED -> new TimelineItem(e.getCreatedAt(), "STAGE",
                    (e.getFromStage() == null ? "" : e.getFromStage().getLabel() + " → ")
                            + (e.getToStage() == null ? "" : e.getToStage().getLabel()), note, by);
            case NOTE -> new TimelineItem(e.getCreatedAt(), "NOTE", "Note", note, by);
            case INTERVIEW_SCHEDULED -> new TimelineItem(e.getCreatedAt(), "INTERVIEW", "Interview scheduled", note, by);
            case INTERVIEW_MOVED -> new TimelineItem(e.getCreatedAt(), "INTERVIEW", "Interview rescheduled", note, by);
            case INTERVIEW_CANCELLED -> new TimelineItem(e.getCreatedAt(), "INTERVIEW", "Interview cancelled", note, by);
            case TEST_SENT -> new TimelineItem(e.getCreatedAt(), "TEST", "Test sent", note, by);
            case TEST_SUBMITTED -> new TimelineItem(e.getCreatedAt(), "TEST", "Test submitted", note, by);
            case SHARED_WITH_CLIENT -> new TimelineItem(e.getCreatedAt(), "CLIENT", "Shared with the client", note, by);
            case DOCS_REQUESTED -> new TimelineItem(e.getCreatedAt(), "DOCUMENT", "Documents requested", note, by);
            case DOC_UPLOADED -> new TimelineItem(e.getCreatedAt(), "DOCUMENT", "Document uploaded", note, by);
            case SLOT_BOOKED -> new TimelineItem(e.getCreatedAt(), "INTERVIEW", "Interview slot booked", note, by);
            case STEP_MARKED -> new TimelineItem(e.getCreatedAt(), "STAGE", "Hiring step updated", note, by);
            case CONTACT_LOGGED -> new TimelineItem(e.getCreatedAt(), "CONTACT", loggedHow(note) + " (logged)",
                    note != null && note.contains(": ") ? note.substring(note.indexOf(": ") + 2) : null, by);
            // Emails and WhatsApps appear as their messages.
            case EMAIL_SENT, WHATSAPP_SENT -> null;
        };
    }

    private static TimelineItem item(Message m) {
        String body = preview(m.getBody());
        return switch (m.getChannel()) {
            case CANDIDATE -> m.getAuthorType() == MessageAuthorType.STAFF
                    ? new TimelineItem(m.getCreatedAt(), "CONTACT", how(m),
                            m.getSubject() == null ? body : m.getSubject() + " — " + body, m.getAuthorEmail())
                    : new TimelineItem(m.getCreatedAt(), "MESSAGE_IN", "Candidate wrote", body,
                            Objects.requireNonNullElse(m.getAuthorName(), m.getAuthorEmail()));
            case CLIENT -> m.getAuthorType() == MessageAuthorType.CLIENT
                    ? new TimelineItem(m.getCreatedAt(), "CLIENT", "Client wrote", body,
                            Objects.requireNonNullElse(m.getAuthorName(), m.getAuthorEmail()))
                    : new TimelineItem(m.getCreatedAt(), "CLIENT", "Message to the client", body, m.getAuthorEmail());
            case TEAM -> new TimelineItem(m.getCreatedAt(), "TEAM", "Team chat", body, m.getAuthorEmail());
        };
    }

    static String how(Message m) {
        boolean whatsapp = m.getWhatsappStatus() != null;
        if (m.isEmailed() && whatsapp) {
            return "Email + WhatsApp";
        }
        if (m.isEmailed()) {
            return "Email";
        }
        if (whatsapp) {
            return "WhatsApp";
        }
        return "Message on their candidate page";
    }

    private static String loggedHow(String note) {
        if (note == null) {
            return "Contact";
        }
        int colon = note.indexOf(": ");
        return colon > 0 ? note.substring(0, colon) : note;
    }

    /** Null until it's scored. */
    static Boolean passed(AssessmentInvite i) {
        return i.getStatus() != AssessmentInvite.Status.SUBMITTED || i.getPercent() == null ? null
                : i.getPercent() >= i.getAssessment().getPassPercent();
    }

    private static String testStatus(AssessmentInvite i) {
        return switch (i.getStatus()) {
            case SENT -> "Not started";
            case STARTED -> "In progress";
            case SUBMITTED -> i.getReviewedAt() == null ? "Submitted, not reviewed" : "Submitted";
            case EXPIRED -> "Expired";
            case CANCELLED -> "Cancelled";
        };
    }

    /** The next upcoming interview, else the latest held one, else the latest cancelled one. */
    /** The newest interview of a round that wasn't cancelled. */
    private static Interview latest(List<Interview> interviews, InterviewRound round) {
        return interviews.stream().filter(i -> i.getRound() == round
                        && i.getStatus() != com.codewalnut.ats.domain.InterviewStatus.CANCELLED)
                .max(Comparator.comparing(Interview::getStartAt)).orElse(null);
    }

    /** Steps the HR round comes before: there is nothing more pressing to do for this candidate. */
    private static final Set<String> BEFORE_DECIDING = Set.of("DECIDE", "TEST_OR_INTERVIEW", "SCHEDULE");

    /**
     * INT-42: once every in-person-round interviewer has answered and none said no, the next step is the HR round,
     * until one is booked. Anything more pressing (a reply, a test to review, documents) still comes first.
     */
    static NextStep hrRound(NextStep usual, Stage stage, Interview inPerson, Interview hr, boolean hrArranging,
            Map<UUID, List<InterviewFeedback>> submitted, Map<UUID, Set<String>> reviewers, Instant now) {
        if (hr != null && usual != null && "DECIDE".equals(usual.code()) && allYes(hr, submitted, reviewers)) {
            return new NextStep("DECIDE", "HR round accepted: HR makes the offer", usual.urgent());
        }
        if (inPerson == null || hr != null || stage.isExit() || stage.current().ordinal() > Stage.SHORTLISTED.ordinal()
                || (usual != null && !BEFORE_DECIDING.contains(usual.code()))) {
            return usual;
        }
        if (!allYes(inPerson, submitted, reviewers)) {
            return usual;
        }
        if (hrArranging) {
            return new NextStep("HR_ROUND_ARRANGING", "HR round: waiting for a time", false);
        }
        Instant answered = submitted.get(inPerson.getId()).stream().map(InterviewFeedback::getSubmittedAt).filter(Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(now);
        return new NextStep("HR_ROUND", "Interviewers said yes: set up the HR round", answered.isBefore(now.minus(Duration.ofDays(1))));
    }

    /** OFR-10: while an offer is being made there is nothing for the recruiter to decide; more pressing steps still come first. */
    static NextStep offerStep(NextStep usual, com.codewalnut.ats.domain.OfferStatus offer) {
        if (offer == null || (usual != null && !BEFORE_DECIDING.contains(usual.code()) && !usual.code().startsWith("HR_ROUND"))) {
            return usual;
        }
        return switch (offer) {
            case DRAFT, SENT_BACK -> new NextStep("OFFER_ON_ITS_WAY", "HR is preparing the offer", false);
            case WITH_FINANCE -> new NextStep("OFFER_ON_ITS_WAY", "Finance is approving the offer", false);
            case APPROVED -> new NextStep("OFFER_ON_ITS_WAY", "Offer approved: HR sends it", false);
            default -> usual;
        };
    }

    /** Everyone who owes feedback on it recommended hiring (a no-show has no recommendation). */
    static boolean allYes(Interview i, Map<UUID, List<InterviewFeedback>> submitted, Map<UUID, Set<String>> reviewers) {
        List<InterviewFeedback> given = submitted.getOrDefault(i.getId(), List.of()).stream().filter(f -> f.getRecommendation() != null).toList();
        return given.size() >= reviewers.get(i.getId()).size() && AutopilotService.hire(given);
    }

    private static Interview pickInterview(List<Interview> interviews, Instant now) {
        List<Interview> live = interviews.stream()
                .filter(i -> i.getStatus() != com.codewalnut.ats.domain.InterviewStatus.CANCELLED).toList();
        return live.stream().filter(i -> i.getStartAt().isAfter(now)).min(Comparator.comparing(Interview::getStartAt))
                .or(() -> live.stream().max(Comparator.comparing(Interview::getStartAt)))
                .or(() -> interviews.stream().max(Comparator.comparing(Interview::getStartAt)))
                .orElse(null);
    }

    private static Message later(Message current, Message m) {
        return current == null || m.getCreatedAt().isAfter(current.getCreatedAt()) ? m : current;
    }

    private static String preview(String body) {
        if (body == null) {
            return null;
        }
        String b = body.strip().replaceAll("\\s+", " ");
        return b.length() <= 300 ? b : b.substring(0, 297) + "…";
    }
}
