package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.HiringType;
import com.codewalnut.ats.domain.Offer;
import com.codewalnut.ats.domain.OfferStatus;
import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.dto.FeedbackDtos.HrFacts;
import com.codewalnut.ats.dto.OfferDtos.AnswerRequest;
import com.codewalnut.ats.dto.OfferDtos.OfferList;
import com.codewalnut.ats.dto.OfferDtos.OfferRequest;
import com.codewalnut.ats.dto.OfferDtos.OfferRow;
import com.codewalnut.ats.dto.OfferDtos.OfferToMake;
import com.codewalnut.ats.dto.OfferDtos.OfferView;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.OfferRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Offers (OFR-10…OFR-15). HR makes one once the HR round is accepted, Finance approves every offer or sends it back with a
 * reason, and only then can HR send it. Whoever made an offer can't approve it. Changing an approved offer takes it back to
 * Finance. Pay is shown to HR, Finance, admins, the opening's recruiter and the client's account managers only, never in
 * lists, notes, emails to staff or the audit log; opening an offer is audited (OFR-14).
 */
@Service
@RequiredArgsConstructor
public class OfferService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final OfferRepository offers;
    private final ApplicationRepository applications;
    private final HrRounds hrRounds;
    private final InterviewFeedbackService feedback;
    private final TrackerService tracker;
    private final Members members;
    private final MailClient mailClient;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    // ---- reading ----

    @Transactional(readOnly = true)
    public OfferList list(AppUser actor) {
        boolean makes = accessPolicy.has(actor, Capability.MANAGE_OFFERS);
        if (!makes) {
            accessPolicy.require(actor, Capability.APPROVE_OFFERS);
        }
        // Finance sees an offer from the moment HR sends it to them.
        List<OfferRow> rows = offers.findAllByOrderByUpdatedAtDesc().stream()
                .filter(o -> makes || o.getSubmittedAt() != null).map(o -> row(actor, o)).toList();
        return new OfferList(makes ? toMake() : List.of(), rows, makes);
    }

    /** Accepted in the HR round, still in the running, and without an offer. A declined one needs a decision, not a reminder. */
    @Transactional(readOnly = true)
    List<OfferToMake> toMake() {
        List<HrRounds.AfterHr> accepted = hrRounds.acceptedByHr();
        if (accepted.isEmpty()) {
            return List.of();
        }
        Set<UUID> have = offers.findByApplicationIdIn(accepted.stream().map(i -> i.application().getId()).toList()).stream()
                .filter(o -> o.getStatus() != OfferStatus.WITHDRAWN)
                .map(o -> o.getApplication().getId()).collect(Collectors.toSet());
        return accepted.stream().filter(i -> !have.contains(i.application().getId()))
                .filter(i -> i.application().getJob().getHiringType() != HiringType.DIRECT_PLACEMENT)
                .map(i -> new OfferToMake(i.application().getId(), i.application().getCandidate().getName(),
                        i.application().getJob().getTitle(), i.interviewId(),
                        i.interviewId() == null ? null : feedback.hrFacts(i.interviewId()))).toList();
    }

    @Transactional(readOnly = true)
    public OfferView open(AppUser actor, UUID id) {
        Offer o = offers.findById(id).filter(x -> mayOpen(actor, x)).orElseThrow(() -> new NotFoundException("Offer not found"));
        auditService.record(actor, AuditAction.OFFER_VIEWED, "Offer", id, Map.of("applicationId", o.getApplication().getId()));
        return view(actor, o, null);
    }

    // ---- HR ----

    @Transactional
    public OfferView make(AppUser actor, UUID applicationId, OfferRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_OFFERS);
        Application app = applications.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found"));
        if (app.getJob().getHiringType() == HiringType.DIRECT_PLACEMENT) {
            throw new IllegalArgumentException("The client makes the offer for a direct placement. Move the candidate to Offer sent when they do");
        }
        if (app.getStage().isExit() || app.getStage().current() == Stage.JOINED) {
            throw new IllegalArgumentException("This candidate is " + app.getStage().current().getLabel().toLowerCase(Locale.ROOT)
                    + ", so there is no offer to make");
        }
        if (!hrRounds.hrAccepted(app)) {
            throw new IllegalArgumentException("Make the offer once the HR round is accepted");
        }
        if (offers.existsByApplicationIdAndStatusNotIn(applicationId, OfferStatus.OVER)) {
            throw new ConflictException(app.getCandidate().getName() + " already has an offer");
        }
        Offer o = Offer.builder().application(app).status(OfferStatus.DRAFT).createdBy(email(actor)).build();
        fill(o, request);
        offers.saveAndFlush(o);
        audit(actor, AuditAction.OFFER_CREATED, o);
        return view(actor, o, null);
    }

    @Transactional
    public OfferView change(AppUser actor, UUID id, OfferRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_OFFERS);
        Offer o = forChange(id);
        if (!OfferStatus.EDITABLE.contains(o.getStatus())) {
            throw new ConflictException(o.getStatus() == OfferStatus.WITH_FINANCE
                    ? "Finance is looking at this offer. Ask them to send it back before you change it"
                    : "This offer can't be changed any more");
        }
        fill(o, request);
        o.setStatus(OfferStatus.DRAFT); // an approval is for the figures that were approved
        o.setDecidedBy(null);
        o.setDecidedAt(null);
        offers.saveAndFlush(o);
        audit(actor, AuditAction.OFFER_CHANGED, o);
        return view(actor, o, null);
    }

    @Transactional
    public OfferView submit(AppUser actor, UUID id, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_OFFERS);
        Offer o = forChange(id);
        if (o.getStatus() != OfferStatus.DRAFT && o.getStatus() != OfferStatus.SENT_BACK) {
            throw new ConflictException("This offer is already " + o.getStatus().getLabel().toLowerCase(Locale.ROOT));
        }
        checkDates(o.getJoiningDate(), o.getReplyBy());
        o.setStatus(OfferStatus.WITH_FINANCE);
        o.setSubmittedBy(email(actor));
        o.setSubmittedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        o.setDecidedBy(null);
        o.setDecidedAt(null);
        o.setDecisionNote(null);
        offers.saveAndFlush(o);
        audit(actor, AuditAction.OFFER_SUBMITTED, o);
        List<AppUser> finance = finance().stream().filter(u -> !made(u, o)).toList();
        if (finance.isEmpty()) {
            return view(actor, o, "Nobody can approve it yet: give someone the Finance role under Settings, Users.");
        }
        return view(actor, o, tell(actor, finance, "Offer to approve: " + who(o),
                "An offer for " + who(o) + " is waiting for your approval.", o, baseUrl));
    }

    @Transactional
    public OfferView send(AppUser actor, UUID id, boolean byEmail) {
        accessPolicy.require(actor, Capability.MANAGE_OFFERS);
        Offer o = forChange(id);
        if (o.getStatus() != OfferStatus.APPROVED) {
            throw new ConflictException("Finance has to approve this offer before it is sent");
        }
        if (o.getApplication().getStage().isExit()) {
            throw new ConflictException("This candidate is " + o.getApplication().getStage().getLabel().toLowerCase(Locale.ROOT)
                    + ". Withdraw the offer, or ask the recruiter to bring them back first");
        }
        checkDates(o.getJoiningDate(), o.getReplyBy());
        String to = o.getApplication().getCandidate().getEmail();
        if (byEmail && !StringUtils.hasText(to)) {
            throw new IllegalArgumentException("There is no email address for this candidate. Ask the recruiter to add it");
        }
        o.setStatus(OfferStatus.SENT);
        o.setSentBy(email(actor));
        o.setSentAt(Instant.now());
        offers.saveAndFlush(o);
        tracker.recordStage(actor, o.getApplication(), Stage.OFFER_SENT, "Offer sent, approved by Finance");
        if (byEmail) {
            // Last, so that nothing above stands when Gmail refuses it.
            mailClient.send(new MailClient.Email(to, subject(o), body(actor, o)));
        }
        audit(actor, AuditAction.OFFER_SENT, o);
        return view(actor, o, byEmail ? "The offer was emailed to " + o.getApplication().getCandidate().getName() + "." : null);
    }

    @Transactional
    public OfferView answer(AppUser actor, UUID id, AnswerRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_OFFERS);
        Offer o = forChange(id);
        if (o.getStatus() != OfferStatus.SENT) {
            throw new ConflictException("Only an offer that was sent can be answered");
        }
        o.setStatus(request.accepted() ? OfferStatus.ACCEPTED : OfferStatus.DECLINED);
        o.setAnsweredAt(Instant.now());
        o.setAnswerNote(blankToNull(request.note()));
        offers.saveAndFlush(o);
        audit(actor, AuditAction.OFFER_ANSWERED, o);
        tracker.recordNote(actor, o.getApplication(), request.accepted() ? "Offer accepted" : "Offer declined");
        return view(actor, o, null);
    }

    @Transactional
    public OfferView withdraw(AppUser actor, UUID id, String reason) {
        accessPolicy.require(actor, Capability.MANAGE_OFFERS);
        Offer o = forChange(id);
        if (OfferStatus.OVER.contains(o.getStatus()) || o.getStatus() == OfferStatus.ACCEPTED) {
            throw new ConflictException("This offer is already " + o.getStatus().getLabel().toLowerCase(Locale.ROOT));
        }
        o.setStatus(OfferStatus.WITHDRAWN);
        o.setAnsweredAt(Instant.now());
        o.setAnswerNote(reason.strip());
        offers.saveAndFlush(o);
        audit(actor, AuditAction.OFFER_WITHDRAWN, o);
        tracker.recordNote(actor, o.getApplication(), "Offer withdrawn");
        return view(actor, o, null);
    }

    // ---- Finance ----

    @Transactional
    public OfferView approve(AppUser actor, UUID id, Instant seen, String baseUrl) {
        Offer o = toDecide(actor, id);
        if (!o.getSubmittedAt().equals(seen)) {
            throw new ConflictException("This offer changed since you opened it. Open it again before you approve it");
        }
        o.setStatus(OfferStatus.APPROVED);
        o.setDecisionNote(null);
        return decided(actor, o, AuditAction.OFFER_APPROVED, "Offer approved: " + who(o),
                "The offer for " + who(o) + " is approved. You can send it now.", baseUrl);
    }

    @Transactional
    public OfferView sendBack(AppUser actor, UUID id, String reason, String baseUrl) {
        Offer o = toDecide(actor, id);
        o.setStatus(OfferStatus.SENT_BACK);
        o.setDecisionNote(reason.strip());
        return decided(actor, o, AuditAction.OFFER_SENT_BACK, "Offer sent back: " + who(o),
                "The offer for " + who(o) + " was sent back. Open it to see why.", baseUrl);
    }

    private Offer toDecide(AppUser actor, UUID id) {
        accessPolicy.require(actor, Capability.APPROVE_OFFERS);
        Offer o = forChange(id);
        if (o.getStatus() != OfferStatus.WITH_FINANCE) {
            throw new ConflictException("This offer isn't waiting for an approval");
        }
        if (made(actor, o)) {
            throw new AccessDeniedException("Someone else has to approve an offer you made");
        }
        return o;
    }

    private OfferView decided(AppUser actor, Offer o, AuditAction action, String subject, String text, String baseUrl) {
        o.setDecidedBy(email(actor));
        o.setDecidedAt(Instant.now());
        offers.saveAndFlush(o);
        audit(actor, action, o);
        List<AppUser> maker = members.activeUsers().stream().filter(u -> u.getEmail().equalsIgnoreCase(o.getSubmittedBy())).toList();
        return view(actor, o, maker.isEmpty() ? null : tell(actor, maker, subject, text, o, baseUrl));
    }

    // ---- rules ----

    private Offer forChange(UUID id) {
        return offers.findForChange(id).orElseThrow(() -> new NotFoundException("Offer not found"));
    }

    /** PIPE-54: where the offer stands, for the candidate's page. No pay; the link only for those who may see it (OFR-14). */
    com.codewalnut.ats.dto.OpeningDashboardDtos.Step step(AppUser user, Application a) {
        Offer o = current(List.of(a.getId())).get(a.getId());
        if (o == null) {
            // Direct placements and offers made outside ATS Grove only have the stage (OFR-15).
            boolean sent = a.getStage().current() == Stage.OFFER_SENT || a.getStage().current() == Stage.JOINED;
            return new com.codewalnut.ats.dto.OpeningDashboardDtos.Step("OFFER", "Offer", sent ? "DONE" : "NEXT", sent ? "Offer sent" : null,
                    null, null, List.of());
        }
        boolean answered = o.getStatus() == OfferStatus.ACCEPTED || o.getStatus() == OfferStatus.DECLINED;
        return new com.codewalnut.ats.dto.OpeningDashboardDtos.Step("OFFER", "Offer", answered ? "DONE" : "NOW", o.getStatus().getLabel(), null,
                o.getUpdatedAt(), mayOpen(user, o)
                        ? List.of(new com.codewalnut.ats.dto.OpeningDashboardDtos.StepLink("Open the offer", "/offers/" + o.getId(), false))
                        : List.of());
    }

    private boolean mayOpen(AppUser user, Offer o) {
        if (accessPolicy.has(user, Capability.MANAGE_OFFERS)) {
            return true;
        }
        if (accessPolicy.has(user, Capability.APPROVE_OFFERS) && o.getSubmittedAt() != null) {
            return true;
        }
        var job = o.getApplication().getJob();
        return accessPolicy.has(user, Capability.MANAGE_JOBS) && email(user).equalsIgnoreCase(job.getCreatedBy())
                || accessPolicy.has(user, Capability.MANAGE_CLIENTS) && job.getClient() != null;
    }

    /** Whoever wrote it or sent it to Finance. */
    private static boolean made(AppUser user, Offer o) {
        return email(user).equalsIgnoreCase(o.getCreatedBy()) || email(user).equalsIgnoreCase(o.getSubmittedBy());
    }

    private static void checkDates(LocalDate joining, LocalDate replyBy) {
        LocalDate today = LocalDate.now(INDIA);
        if (replyBy.isBefore(today)) {
            throw new IllegalArgumentException("replyBy: choose today or a later date");
        }
        if (joining.isBefore(replyBy)) {
            throw new IllegalArgumentException("joiningDate: choose a date on or after the reply date");
        }
    }

    private static void fill(Offer o, OfferRequest r) {
        checkDates(r.joiningDate(), r.replyBy());
        o.setJobTitle(r.jobTitle().strip());
        o.setFixedPay(r.fixedPay());
        o.setVariablePay(r.variablePay() == null ? 0 : r.variablePay());
        o.setJoiningBonus(r.joiningBonus() == null ? 0 : r.joiningBonus());
        o.setJoiningDate(r.joiningDate());
        o.setReplyBy(r.replyBy());
        o.setNoteForFinance(blankToNull(r.noteForFinance()));
    }

    // ---- emails ----

    /** The people with the Finance role; admins when nobody has it. */
    private List<AppUser> finance() {
        List<AppUser> can = members.activeUsers().stream().filter(u -> accessPolicy.has(u, Capability.APPROVE_OFFERS)).toList();
        List<AppUser> named = can.stream().filter(u -> u.getRoles().contains(Role.APPROVER)).toList();
        return named.isEmpty() ? can : named;
    }

    /** Emails colleagues a link, without any figures. The step they are told about stands even if this fails. */
    private String tell(AppUser from, List<AppUser> to, String subject, String text, Offer o, String baseUrl) {
        String names = to.stream().map(OfferService::name).collect(Collectors.joining(", "));
        try {
            for (AppUser u : to) {
                mailClient.send(new MailClient.Email(u.getEmail(), subject, "Hi " + first(name(u)) + ",\n\n" + text + "\n\nOpen the offer: "
                        + baseUrl + "offers/" + o.getId() + "\nSign in with Google as " + u.getEmail() + ".\n\nThanks,\n" + name(from)));
            }
            return names + (to.size() == 1 ? " was" : " were") + " emailed a link.";
        } catch (CalendarNotConnectedException e) {
            return names + (to.size() == 1 ? " wasn't" : " weren't") + " emailed because your Google account isn't connected. Please tell them.";
        } catch (CalendarException e) {
            return "Not everyone was emailed (" + names + "): " + e.getMessage();
        }
    }

    private static String subject(Offer o) {
        return "Your offer from CodeWalnut: " + o.getJobTitle();
    }

    private static String body(AppUser from, Offer o) {
        return "Hi " + first(o.getApplication().getCandidate().getName()) + ",\n\n"
                + "We are happy to offer you the role of " + o.getJobTitle() + " at CodeWalnut.\n\n"
                + "Fixed pay: " + rupees(o.getFixedPay()) + " a year\n"
                + (o.getVariablePay() > 0 ? "Variable pay: up to " + rupees(o.getVariablePay()) + " a year\n" : "")
                + (o.getJoiningBonus() > 0 ? "Joining bonus: " + rupees(o.getJoiningBonus()) + ", once\n" : "")
                + "Joining date: " + DAY.format(o.getJoiningDate()) + "\n\n"
                + "Please reply to this email by " + DAY.format(o.getReplyBy()) + " to accept, or if you have any questions.\n\n"
                + "Best regards,\n" + name(from) + "\nCodeWalnut";
    }

    /** ₹12,50,000: the last three digits, then pairs. */
    static String rupees(long amount) {
        String s = Long.toString(amount);
        if (s.length() <= 3) {
            return "₹" + s;
        }
        String head = s.substring(0, s.length() - 3).replaceAll("(?<=\\d)(?=(\\d\\d)+$)", ",");
        return "₹" + head + "," + s.substring(s.length() - 3);
    }

    // ---- views ----

    /** The offer that counts for each candidate: the newest that wasn't withdrawn. */
    Map<UUID, Offer> current(java.util.Collection<UUID> applicationIds) {
        return applicationIds.isEmpty() ? Map.of() : offers.findByApplicationIdIn(applicationIds).stream()
                .filter(o -> o.getStatus() != OfferStatus.WITHDRAWN)
                .collect(Collectors.toMap(o -> o.getApplication().getId(), o -> o,
                        (a, b) -> a.getUpdatedAt().isAfter(b.getUpdatedAt()) ? a : b));
    }

    static String waitingOn(OfferStatus s) {
        return switch (s) {
            case DRAFT, SENT_BACK, APPROVED -> "HR";
            case WITH_FINANCE -> "Finance";
            case SENT -> "Candidate";
            default -> null;
        };
    }

    private OfferRow row(AppUser actor, Offer o) {
        Application a = o.getApplication();
        boolean overdue = o.getStatus() == OfferStatus.SENT && o.getReplyBy().isBefore(LocalDate.now(INDIA));
        return new OfferRow(o.getId(), a.getId(), a.getCandidate().getName(), a.getJob().getTitle(), o.getStatus(),
                overdue ? "No answer by " + DAY.format(o.getReplyBy()) : o.getStatus().getLabel(), waitingOn(o.getStatus()), o.getJoiningDate(),
                o.getReplyBy(), overdue, o.getStatus() == OfferStatus.WITH_FINANCE && accessPolicy.has(actor, Capability.APPROVE_OFFERS)
                        && !made(actor, o), o.getUpdatedAt());
    }

    private OfferView view(AppUser actor, Offer o, String notice) {
        boolean hr = accessPolicy.has(actor, Capability.MANAGE_OFFERS);
        boolean canSend = hr && o.getStatus() == OfferStatus.APPROVED;
        var client = o.getApplication().getJob().getClient();
        return new OfferView(row(actor, o), client == null ? null : client.getName(), o.getJobTitle(), o.getFixedPay(), o.getVariablePay(),
                o.getJoiningBonus(), o.getNoteForFinance(), nameOf(o.getCreatedBy()), o.getSubmittedAt(), nameOf(o.getDecidedBy()),
                o.getDecidedAt(), o.getDecisionNote(), nameOf(o.getSentBy()), o.getSentAt(), o.getAnsweredAt(), o.getAnswerNote(),
                hrRounds.latestHr(o.getApplication()).map(i -> feedback.hrFacts(i.getId())).orElse(null),
                hr && OfferStatus.EDITABLE.contains(o.getStatus()), canSend, hr && o.getStatus() == OfferStatus.SENT,
                hr && (OfferStatus.UNSENT.contains(o.getStatus()) || o.getStatus() == OfferStatus.SENT),
                o.getStatus() == OfferStatus.WITH_FINANCE && accessPolicy.has(actor, Capability.APPROVE_OFFERS) && made(actor, o),
                canSend ? subject(o) : null, canSend ? body(actor, o) : null, notice);
    }

    private void audit(AppUser actor, AuditAction action, Offer o) {
        auditService.record(actor, action, "Offer", o.getId(), Map.of("applicationId", o.getApplication().getId(), "status", o.getStatus().name()));
    }

    private String nameOf(String email) {
        return email == null ? null : members.activeUsers().stream().filter(u -> u.getEmail().equalsIgnoreCase(email)).map(OfferService::name)
                .findFirst().orElse(email);
    }

    private static String who(Offer o) {
        return o.getApplication().getCandidate().getName() + ", " + o.getApplication().getJob().getTitle();
    }

    private static String email(AppUser u) {
        return u.getEmail().toLowerCase(Locale.ROOT);
    }

    private static String name(AppUser u) {
        return StringUtils.hasText(u.getName()) ? u.getName() : u.getEmail();
    }

    private static String first(String name) {
        return StringUtils.hasText(name) ? name.strip().split("\\s+")[0] : "there";
    }

    private static String blankToNull(String s) {
        return StringUtils.hasText(s) ? s.strip() : null;
    }
}
