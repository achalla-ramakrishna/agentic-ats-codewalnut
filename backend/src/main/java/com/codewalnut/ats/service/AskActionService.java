package com.codewalnut.ats.service;

import com.codewalnut.ats.bank.TakeHomeTemplates;
import com.codewalnut.ats.client.AskClient.ToolSpec;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.DocumentKind;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.AskDtos.ProposedAction;
import com.codewalnut.ats.dto.AssessmentDtos.RemindRequest;
import com.codewalnut.ats.dto.AssessmentDtos.SendResult;
import com.codewalnut.ats.dto.AssessmentDtos.SendTestRequest;
import com.codewalnut.ats.dto.ClientDtos.ShareRequest;
import com.codewalnut.ats.dto.InterviewDtos.ScheduleInterviewRequest;
import com.codewalnut.ats.dto.InterviewRequestDtos;
import com.codewalnut.ats.dto.MessageDtos.MessageResponse;
import com.codewalnut.ats.dto.MessageDtos.PostMessageRequest;
import com.codewalnut.ats.dto.TakeHomeDtos;
import com.codewalnut.ats.dto.TrackerDtos.MoveStageRequest;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.AssessmentRepository;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.repository.InterviewRequestRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * What Scout can do (ASK-06…ASK-09, ASK-12, ADR-0023, ADR-0061). The AI only proposes: each proposal is checked here
 * (the candidate exists, the person may do it, the details make sense) and shown as a card. Nothing
 * changes until the person clicks Do it; then it runs through the same service as the screen, as
 * that person, so permissions, history and the audit log are the usual ones.
 */
@Service
@RequiredArgsConstructor
public class AskActionService {

    static final int MAX_PER_ANSWER = 50;

    static final List<String> TYPES = List.of("MOVE_STAGE", "ADD_NOTE", "LOG_CONTACT", "REMIND_TEST", "MESSAGE", "SHARE_WITH_CLIENT",
            "PASS_STEP", "SEND_AI_INTERVIEW", "SEND_ASSIGNMENT", "ASK_FOR_TIMES", "BOOK_INTERVIEW", "TELL_COLLEAGUE");

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM yyyy, h:mm a", Locale.ENGLISH);

    private final ApplicationRepository applicationRepository;
    private final AssessmentInviteRepository inviteRepository;
    private final CandidateDocumentRepository documentRepository;
    private final TrackerService tracker;
    private final WorkflowService workflow;
    private final AssessmentInviteService tests;
    private final MessageService messages;
    private final ClientShareService shares;
    private final StepMarks steps;
    private final TakeHomeService takeHomes;
    private final TakeHomeRepository takeHomeRepository;
    private final AssessmentRepository assessmentRepository;
    private final InterviewRequestService interviewRequests;
    private final InterviewRequestRepository interviewRequestRepository;
    private final InterviewService interviews;
    private final GoogleConnectionService google;
    private final Members members;
    private final AccessPolicy accessPolicy;

    static final ToolSpec TOOL = new ToolSpec("propose_actions",
            "Propose changes for the person to confirm. Nothing happens until they click Do it on each card, so never say "
                    + "something was done. Types: MOVE_STAGE (stage; note required for REJECTED: their reason), "
                    + "ADD_NOTE (note), LOG_CONTACT (how, note: a call or message made outside the app), REMIND_TEST (a test "
                    + "they haven't started; sendEmail and/or sendWhatsApp), MESSAGE (to the candidate: body, subject for "
                    + "email; sendEmail and/or sendWhatsApp; neither means a message on their candidate page; write the full "
                    + "message, signed by the person asking), SHARE_WITH_CLIENT (includeProfile, includeContact, "
                    + "includeCodeWalnutResume, note), PASS_STEP (step, result PASSED or SKIPPED, note: opens the next hiring step), "
                    + "SEND_AI_INTERVIEW (days to take it, default 3; aiInterview: part of its title when the opening has several), "
                    + "SEND_ASSIGNMENT (the coding assignment; assignment GREENFIELD or REPAIR, default GREENFIELD; days, default 5), "
                    + "ASK_FOR_TIMES (emails the candidate a link to give their free times; round, minutes, interviewers), "
                    + "BOOK_INTERVIEW (Google Meet with an invitation to everyone; round, startAt, minutes, interviewers), "
                    + "TELL_COLLEAGUE (a message in the team chat about the candidate, also by email; colleagues, body). "
                    + "Use applicationIds from the lookups.",
            Map.of("actions", Map.of("type", "array", "description", "One entry per candidate and action", "items", Map.of(
                    "type", "object",
                    "properties", Map.ofEntries(
                            Map.entry("type", Map.of("type", "string", "enum", TYPES)),
                            Map.entry("applicationId", Map.of("type", "string")),
                            Map.entry("stage", Map.of("type", "string", "enum", Stage.inUse().stream().map(Enum::name).toList())),
                            Map.entry("note", Map.of("type", "string")),
                            Map.entry("how", Map.of("type", "string", "enum", List.of("CALL", "WHATSAPP", "EMAIL", "MEETING", "OTHER"))),
                            Map.entry("sendEmail", Map.of("type", "boolean")),
                            Map.entry("sendWhatsApp", Map.of("type", "boolean")),
                            Map.entry("subject", Map.of("type", "string")),
                            Map.entry("body", Map.of("type", "string")),
                            Map.entry("step", Map.of("type", "string", "enum", Arrays.stream(HiringStep.values()).map(Enum::name).toList())),
                            Map.entry("result", Map.of("type", "string", "enum", List.of("PASSED", "SKIPPED"))),
                            Map.entry("days", Map.of("type", "integer")),
                            Map.entry("aiInterview", Map.of("type", "string")),
                            Map.entry("assignment", Map.of("type", "string", "enum", List.of("GREENFIELD", "REPAIR"))),
                            Map.entry("round", Map.of("type", "string", "enum", Arrays.stream(InterviewRound.values()).map(Enum::name).toList())),
                            Map.entry("startAt", Map.of("type", "string", "description", "India time, e.g. 2027-01-04T15:00")),
                            Map.entry("minutes", Map.of("type", "integer", "description", "Default: 15 for SCREENING, 45 for IN_PERSON, 30 for HR")),
                            Map.entry("interviewers", Map.of("type", "array", "items", Map.of("type", "string"), "description",
                                    "Emails from the colleagues lookup; for SCREENING the default is the person asking")),
                            Map.entry("colleagues", Map.of("type", "array", "items", Map.of("type", "string"), "description", "Emails from the colleagues lookup")),
                            Map.entry("includeProfile", Map.of("type", "boolean")),
                            Map.entry("includeContact", Map.of("type", "boolean")),
                            Map.entry("includeCodeWalnutResume", Map.of("type", "boolean"))),
                    "required", List.of("type", "applicationId")))),
            List.of("actions"));

    /** Checks each proposal; good ones are added to proposed, and the reply tells the AI what was accepted or refused. */
    public Map<String, Object> propose(AppUser actor, Map<String, Object> input, List<ProposedAction> proposed) {
        Object raw = input.get("actions");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("actions: give at least one action");
        }
        List<Map<String, Object>> accepted = new ArrayList<>();
        List<Map<String, Object>> refused = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> a = (Map<String, Object>) m;
            if (proposed.size() >= MAX_PER_ANSWER) {
                refused.add(Map.of("action", String.valueOf(a.get("type")), "reason", "Too many actions in one answer (max " + MAX_PER_ANSWER + ")"));
                continue;
            }
            try {
                ProposedAction action = check(actor, a);
                proposed.add(action);
                accepted.add(Map.of("id", action.id(), "summary", action.summary()));
            } catch (RuntimeException e) {
                refused.add(Map.of("action", String.valueOf(a.get("type")), "applicationId", String.valueOf(a.get("applicationId")),
                        "reason", e.getMessage() == null ? "Not possible" : e.getMessage()));
            }
        }
        return Map.of("proposed", accepted, "refused", refused,
                "note", "These are shown as cards. Nothing is done until the person clicks Do it.");
    }

    ProposedAction check(AppUser actor, Map<String, Object> a) {
        String type = text(a, "type") == null ? "" : text(a, "type").toUpperCase(Locale.ROOT);
        if (!TYPES.contains(type)) {
            throw new IllegalArgumentException("Unknown action type");
        }
        allow(actor, Capability.VIEW_CANDIDATES, "see candidates");
        UUID applicationId;
        try {
            applicationId = UUID.fromString(String.valueOf(a.get("applicationId")));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("applicationId must come from a lookup");
        }
        Application app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("No candidate with that applicationId"));
        String name = app.getCandidate().getName();
        String job = app.getJob().getTitle();
        Map<String, String> params = new LinkedHashMap<>();
        String summary;
        switch (type) {
            case "MOVE_STAGE" -> {
                allow(actor, Capability.MANAGE_JOBS, "move candidates");
                Stage to;
                try {
                    to = Stage.valueOf(String.valueOf(a.get("stage")).toUpperCase(Locale.ROOT)).current();
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("stage: not a stage");
                }
                if (to == app.getStage()) {
                    throw new IllegalArgumentException(name + " is already at " + to.getLabel());
                }
                String note = text(a, "note");
                if (to.requiresReason() && note == null) {
                    throw new IllegalArgumentException("Moving to " + to.getLabel() + " needs a reason from the person asking");
                }
                params.put("stage", to.name());
                put(params, "note", note);
                summary = "Move " + name + " (" + job + "): " + app.getStage().getLabel() + " → " + to.getLabel()
                        + (note == null ? "" : ". Reason: " + note);
            }
            case "ADD_NOTE" -> {
                allow(actor, Capability.MANAGE_JOBS, "add notes");
                String note = required(a, "note");
                params.put("note", note);
                summary = "Note on " + name + " (" + job + "): " + note;
            }
            case "LOG_CONTACT" -> {
                allow(actor, Capability.MESSAGE_CANDIDATES, "log contact");
                String how = text(a, "how") == null ? "CALL" : text(a, "how").toUpperCase(Locale.ROOT);
                String label = WorkflowService.HOW.get(how);
                if (label == null) {
                    throw new IllegalArgumentException("how: call, WhatsApp, email, meeting or other");
                }
                params.put("how", how);
                put(params, "note", text(a, "note"));
                summary = "Log " + label.toLowerCase(Locale.ROOT) + " with " + name + (text(a, "note") == null ? "" : ": " + text(a, "note"));
            }
            case "REMIND_TEST" -> {
                allow(actor, Capability.MANAGE_JOBS, "remind about tests");
                allow(actor, Capability.MESSAGE_CANDIDATES, "message candidates");
                AssessmentInvite invite = inviteRepository.findByApplicationIdOrderBySentAtDesc(applicationId).stream()
                        .filter(i -> i.getStatus() == AssessmentInvite.Status.SENT || i.getStatus() == AssessmentInvite.Status.EXPIRED)
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException(name + " has no test waiting to be started"));
                boolean whatsapp = bool(a, "sendWhatsApp", false) && StringUtils.hasText(app.getCandidate().getPhone());
                boolean email = bool(a, "sendEmail", !whatsapp) && StringUtils.hasText(app.getCandidate().getEmail());
                if (!email && !whatsapp) {
                    throw new IllegalArgumentException(name + " has no email or mobile number to remind");
                }
                params.put("inviteId", invite.getId().toString());
                params.put("sendEmail", String.valueOf(email));
                params.put("sendWhatsApp", String.valueOf(whatsapp));
                summary = "Remind " + name + " about \"" + invite.getAssessment().getTitle() + "\" by " + channels(email, whatsapp);
            }
            case "MESSAGE" -> {
                allow(actor, Capability.MESSAGE_CANDIDATES, "message candidates");
                String body = required(a, "body");
                boolean email = bool(a, "sendEmail", false);
                boolean whatsapp = bool(a, "sendWhatsApp", false);
                if (email && !StringUtils.hasText(app.getCandidate().getEmail())) {
                    throw new IllegalArgumentException(name + " has no email address");
                }
                if (whatsapp && !StringUtils.hasText(app.getCandidate().getPhone())) {
                    throw new IllegalArgumentException(name + " has no mobile number");
                }
                params.put("body", body);
                put(params, "subject", email ? text(a, "subject") : null);
                params.put("sendEmail", String.valueOf(email));
                params.put("sendWhatsApp", String.valueOf(whatsapp));
                summary = (email || whatsapp ? channels(email, whatsapp) + " to " : "Message on the candidate page to ") + name
                        + (email && text(a, "subject") != null ? ": " + text(a, "subject") : "");
            }
            case "SHARE_WITH_CLIENT" -> {
                allow(actor, Capability.SHARE_WITH_CLIENTS, "share with clients");
                if (app.getJob().getClient() == null) {
                    throw new IllegalArgumentException(job + " is an internal opening; there is no client");
                }
                boolean profile = bool(a, "includeProfile", true);
                boolean contact = bool(a, "includeContact", false);
                String resume = null;
                if (bool(a, "includeCodeWalnutResume", true)) {
                    resume = documentRepository.findByCandidateIdOrderByUploadedAtDesc(app.getCandidate().getId()).stream()
                            .filter(d -> d.getKind() == DocumentKind.CODEWALNUT_RESUME)
                            .map(d -> d.getId().toString()).findFirst().orElse(null);
                }
                params.put("includeProfile", String.valueOf(profile));
                params.put("includeContact", String.valueOf(contact));
                put(params, "documentId", resume);
                put(params, "note", text(a, "note"));
                List<String> what = new ArrayList<>();
                if (profile) {
                    what.add("profile");
                }
                if (contact) {
                    what.add("contact details");
                }
                if (resume != null) {
                    what.add("CodeWalnut résumé");
                }
                summary = "Share " + name + " with " + app.getJob().getClient().getName()
                        + (what.isEmpty() ? "" : " (" + String.join(", ", what) + ")");
            }
            case "PASS_STEP" -> {
                allow(actor, Capability.MANAGE_JOBS, "change hiring steps");
                running(app);
                HiringStep step = one(HiringStep.class, a, "step");
                boolean skip = "SKIPPED".equalsIgnoreCase(text(a, "result"));
                if (skip && step == HiringStep.HR) {
                    throw new IllegalArgumentException("The HR round can't be skipped, because HR makes the offer after it");
                }
                params.put("step", step.name());
                params.put("result", skip ? "SKIPPED" : "PASSED");
                put(params, "note", text(a, "note"));
                summary = step.getLabel() + (skip ? " skipped: " : " passed: ") + name + (text(a, "note") == null ? "" : ". Note: " + text(a, "note"));
            }
            case "SEND_AI_INTERVIEW" -> {
                allow(actor, Capability.MANAGE_JOBS, "send AI interviews");
                allow(actor, Capability.MESSAGE_CANDIDATES, "message candidates");
                emailable(app);
                running(app);
                Assessment ai = aiInterview(app, text(a, "aiInterview"));
                if (inviteRepository.findByApplicationIdOrderBySentAtDesc(applicationId).stream().anyMatch(i -> i.getAssessment().getId().equals(ai.getId())
                        && (i.getStatus() == AssessmentInvite.Status.STARTED || i.getStatus() == AssessmentInvite.Status.SENT && i.getDueAt().isAfter(Instant.now())))) {
                    throw new IllegalArgumentException(name + " already has this AI interview and can still take it; remind them instead");
                }
                int days = whole(a, "days", 3, 1, 14);
                params.put("assessmentId", ai.getId().toString());
                params.put("days", String.valueOf(days));
                summary = "Email " + name + " the AI interview \"" + ai.getTitle() + "\" (" + ai.getDurationMinutes() + " min), to take within " + days(days);
            }
            case "SEND_ASSIGNMENT" -> {
                allow(actor, Capability.MANAGE_JOBS, "send coding assignments");
                emailable(app);
                running(app);
                TakeHome had = TakeHome.current(takeHomeRepository.findByApplicationIdIn(List.of(applicationId)));
                if (had != null && !TakeHome.REVIEWED.equals(had.getStatus())) {
                    throw new IllegalArgumentException(name + (had.getSubmittedAt() == null ? " already has a coding assignment in progress"
                            : " already handed in a coding assignment; review it first"));
                }
                TakeHomeTemplates.Template template = TakeHomeTemplates.of(text(a, "assignment") == null ? "GREENFIELD" : text(a, "assignment").toUpperCase(Locale.ROOT));
                int days = whole(a, "days", 5, 1, 30);
                params.put("assignment", template.key());
                params.put("days", String.valueOf(days));
                summary = "Email " + name + " the coding assignment \"" + template.title() + "\", to hand in within " + days(days);
            }
            case "ASK_FOR_TIMES" -> {
                allow(actor, Capability.MANAGE_JOBS, "arrange interviews");
                emailable(app);
                running(app);
                InterviewRound round = one(InterviewRound.class, a, "round");
                if (interviewRequestRepository.findByApplicationIdOrderByCreatedAtDesc(applicationId).stream()
                        .anyMatch(r -> InterviewRequest.WAITING.equals(r.getStatus()) || InterviewRequest.WINDOWS_GIVEN.equals(r.getStatus()))) {
                    throw new IllegalArgumentException(name + " was already asked for free times");
                }
                List<AppUser> by = interviewers(actor, a, round);
                int minutes = minutes(a, round);
                params.put("round", round.name());
                params.put("minutes", String.valueOf(minutes));
                params.put("interviewers", emails(by));
                put(params, "note", text(a, "note"));
                summary = "Email " + name + " to ask for free times: " + round.getLabel() + " with " + names(by) + " (" + minutes + " min)";
            }
            case "BOOK_INTERVIEW" -> {
                allow(actor, Capability.MANAGE_JOBS, "book interviews");
                emailable(app);
                running(app);
                InterviewRound round = one(InterviewRound.class, a, "round");
                Instant start;
                try {
                    start = LocalDateTime.parse(required(a, "startAt").replaceFirst("(Z|[+-]\\d\\d:?\\d\\d)$", "")).atZone(INDIA).toInstant();
                } catch (DateTimeParseException e) {
                    throw new IllegalArgumentException("startAt: a date and time in India, e.g. 2027-01-04T15:00");
                }
                if (start.isBefore(Instant.now())) {
                    throw new IllegalArgumentException("startAt: that time is over; ask for another one");
                }
                List<AppUser> by = interviewers(actor, a, round);
                int minutes = minutes(a, round);
                params.put("round", round.name());
                params.put("startAt", start.toString());
                params.put("minutes", String.valueOf(minutes));
                params.put("interviewers", emails(by));
                summary = "Book " + name + ": " + round.getLabel() + " with " + names(by) + " on " + WHEN.format(start.atZone(INDIA)) + " (" + minutes
                        + " min). Google emails the invitation to them all";
            }
            case "TELL_COLLEAGUE" -> {
                allow(actor, Capability.MESSAGE_CANDIDATES, "write in the team chat");
                params.put("body", required(a, "body"));
                List<AppUser> to = colleagues(a.get("colleagues"), "colleagues", false);
                if (to.isEmpty()) {
                    throw new IllegalArgumentException("colleagues: say who it is for");
                }
                params.put("colleagues", emails(to));
                summary = "Write to " + names(to) + " about " + name + ", in the team chat and by email";
            }
            default -> throw new IllegalArgumentException("Unknown action type");
        }
        return new ProposedAction(UUID.randomUUID().toString(), type, applicationId, app.getJob().getId(), name, job, summary,
                params, "PENDING", null, null, null);
    }

    /** What happened, and a WhatsApp link to open when WhatsApp goes by click-to-chat. */
    public record Done(String result, String whatsappLink) {}

    /**
     * Runs a confirmed action as the person, through the usual service. subject and body: their edits to a message. In a transaction of its
     * own, so an action that fails leaves nothing behind and the card can still say why.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Done execute(AppUser actor, ProposedAction action, String subject, String body, String portalUrl) {
        Map<String, String> p = action.params();
        UUID id = action.applicationId();
        return switch (action.type()) {
            case "MOVE_STAGE" -> {
                Stage to = Stage.valueOf(p.get("stage"));
                tracker.moveStage(actor, id, new MoveStageRequest(to, p.get("note")));
                yield new Done("Moved to " + to.getLabel(), null);
            }
            case "ADD_NOTE" -> {
                tracker.addNote(actor, id, p.get("note"));
                yield new Done("Note added", null);
            }
            case "LOG_CONTACT" -> {
                workflow.logContact(actor, id, p.get("how"), p.get("note"), null);
                yield new Done("Logged", null);
            }
            case "REMIND_TEST" -> {
                SendResult sent = tests.remind(actor, UUID.fromString(p.get("inviteId")),
                        new RemindRequest(Boolean.parseBoolean(p.get("sendEmail")), Boolean.parseBoolean(p.get("sendWhatsApp"))), portalUrl);
                yield sentResult("Reminder sent", sent.message());
            }
            case "MESSAGE" -> {
                String text = StringUtils.hasText(body) ? body.strip() : p.get("body");
                String subj = StringUtils.hasText(subject) ? subject.strip() : p.get("subject");
                MessageResponse sent = messages.post(actor, id, new PostMessageRequest(MessageChannel.CANDIDATE, text, subj,
                        Boolean.parseBoolean(p.get("sendEmail")), Boolean.parseBoolean(p.get("sendWhatsApp"))), portalUrl);
                yield sentResult("Sent", sent);
            }
            case "SHARE_WITH_CLIENT" -> {
                List<UUID> docs = p.get("documentId") == null ? List.of() : List.of(UUID.fromString(p.get("documentId")));
                shares.share(actor, id, new ShareRequest(Boolean.parseBoolean(p.get("includeContact")),
                        Boolean.parseBoolean(p.get("includeProfile")), docs, p.get("note")));
                yield new Done("Shared", null);
            }
            case "PASS_STEP" -> {
                steps.set(actor, id, HiringStep.valueOf(p.get("step")), StepStatus.valueOf(p.get("result")), p.get("note"));
                yield new Done("Saved", null);
            }
            case "SEND_AI_INTERVIEW" -> sentResult("Sent", tests.send(actor, id, new SendTestRequest(UUID.fromString(p.get("assessmentId")),
                    Integer.parseInt(p.get("days")), true, false, null), portalUrl).message());
            case "SEND_ASSIGNMENT" -> {
                connected();
                TakeHomeTemplates.Template t = TakeHomeTemplates.of(p.get("assignment"));
                var sent = takeHomes.send(actor, new TakeHomeDtos.SendRequest(List.of(id), t.key(), "main", t.defaultHours(), Integer.parseInt(p.get("days")),
                        null, null, true), portalUrl);
                yield done(sent.sent(), sent.message());
            }
            case "ASK_FOR_TIMES" -> {
                connected();
                InterviewRound round = InterviewRound.valueOf(p.get("round"));
                var asked = interviewRequests.create(actor, new InterviewRequestDtos.CreateRequest(List.of(id), List.of(p.get("interviewers").split(",")), null,
                        Integer.parseInt(p.get("minutes")), round.getLabel() + ": " + action.candidateName() + ", " + action.jobTitle(), p.get("note"), round), portalUrl);
                yield done(asked.created(), asked.message());
            }
            case "BOOK_INTERVIEW" -> {
                var booked = interviews.schedule(actor, id, new ScheduleInterviewRequest(null, Instant.parse(p.get("startAt")), Integer.valueOf(p.get("minutes")),
                        INDIA.getId(), List.of(p.get("interviewers").split(",")), null, InterviewRound.valueOf(p.get("round"))));
                yield new Done("Booked, and Google emailed the invitation." + (booked.notice() == null ? "" : " " + booked.notice()), null);
            }
            case "TELL_COLLEAGUE" -> sentResult("Sent", messages.post(actor, id, new PostMessageRequest(MessageChannel.TEAM,
                    StringUtils.hasText(body) ? body : p.get("body"), null, false, false, null, List.of(p.get("colleagues").split(","))), portalUrl));
            default -> throw new IllegalArgumentException("Unknown action type");
        };
    }

    /** These save first and email after, so without Google they would leave something half done: ask for it before. */
    private void connected() {
        if (!google.status().mailConnected()) {
            throw new CalendarNotConnectedException();
        }
    }

    private static Done done(int made, String message) {
        if (made == 0) {
            throw new ConflictException(message);
        }
        return new Done(message, null);
    }

    private static void emailable(Application a) {
        if (!StringUtils.hasText(a.getCandidate().getEmail())) {
            throw new IllegalArgumentException(a.getCandidate().getName() + " has no email address");
        }
    }

    private static void running(Application a) {
        if (a.getStage().isExit() || a.getStage().current() == Stage.JOINED) {
            throw new IllegalArgumentException(a.getCandidate().getName() + " is " + a.getStage().getLabel().toLowerCase(Locale.ROOT) + "; move them back first");
        }
    }

    /** The one the form would choose: the opening's own, else one from before AI interviews had an opening; the voice calls only by name. */
    private Assessment aiInterview(Application a, String named) {
        List<Assessment> ready = assessmentRepository.findAllByOrderByUpdatedAtDesc().stream()
                .filter(x -> x.getCategory() == Assessment.Category.INTERVIEW && x.getStatus() == Assessment.Status.READY).toList();
        List<Assessment> own = ready.stream().filter(x -> a.getJob().getId().equals(x.getJobId())).toList();
        List<Assessment> from = own.isEmpty() ? ready.stream().filter(x -> x.getJobId() == null).toList() : own;
        return (named != null ? from.stream().filter(x -> x.getTitle().toLowerCase(Locale.ROOT).contains(named.toLowerCase(Locale.ROOT)))
                : from.stream().sorted(Comparator.comparing(Assessment::liveCall)))
                .findFirst().orElseThrow(() -> new IllegalArgumentException(named != null ? "No ready AI interview called \"" + named + "\" in " + a.getJob().getTitle()
                        : a.getJob().getTitle() + " has no AI interview that is ready: create one, or mark it ready, in the opening's Settings"));
    }

    private List<AppUser> interviewers(AppUser actor, Map<String, Object> a, InterviewRound round) {
        List<AppUser> by = colleagues(a.get("interviewers"), "interviewers", true);
        if (!by.isEmpty()) {
            return by;
        }
        if (round != InterviewRound.SCREENING) {
            throw new IllegalArgumentException("interviewers: ask who takes the " + round.getLabel());
        }
        return List.of(actor);
    }

    /** The colleagues with these addresses, or names when only one person has it. */
    private List<AppUser> colleagues(Object said, String key, boolean interview) {
        List<AppUser> out = new ArrayList<>();
        for (Object one : said instanceof List<?> l ? l : said == null ? List.of() : List.of(said)) {
            String who = String.valueOf(one).strip();
            List<AppUser> found = members.activeUsers().stream().filter(u -> !members.capabilitiesOf(u).isEmpty())
                    .filter(u -> u.getEmail().equalsIgnoreCase(who) || !who.contains("@") && u.getName() != null
                            && (" " + u.getName().toLowerCase(Locale.ROOT) + " ").contains(" " + who.toLowerCase(Locale.ROOT) + " ")).toList();
            if (found.size() != 1) {
                throw new IllegalArgumentException(key + ": " + (found.isEmpty() ? who + " isn't on the team" : "more than one person is called " + who));
            }
            if (interview && !accessPolicy.has(found.getFirst(), Capability.VIEW_INTERVIEWS)) {
                throw new IllegalArgumentException(key + ": " + who + " isn't someone who interviews");
            }
            if (!out.contains(found.getFirst())) {
                out.add(found.getFirst());
            }
        }
        return out;
    }

    private static String emails(List<AppUser> people) {
        return people.stream().map(AppUser::getEmail).collect(Collectors.joining(","));
    }

    private static String names(List<AppUser> people) {
        return people.stream().map(u -> u.getName() == null ? u.getEmail() : u.getName()).collect(Collectors.joining(", "));
    }

    private static String days(int n) {
        return n + (n == 1 ? " day" : " days");
    }

    private static int minutes(Map<String, Object> a, InterviewRound round) {
        return whole(a, "minutes", switch (round) {
            case SCREENING -> 15;
            case IN_PERSON -> 45;
            case HR -> 30;
        }, 15, 240);
    }

    private static int whole(Map<String, Object> a, String key, int otherwise, int least, int most) {
        String v = text(a, key);
        try {
            int n = v == null ? otherwise : (int) Double.parseDouble(v);
            if (n >= least && n <= most) {
                return n;
            }
        } catch (NumberFormatException e) {
            // said below
        }
        throw new IllegalArgumentException(key + ": a number from " + least + " to " + most);
    }

    private static <E extends Enum<E>> E one(Class<E> of, Map<String, Object> a, String key) {
        try {
            return Enum.valueOf(of, required(a, key).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(key + ": one of " + Arrays.toString(of.getEnumConstants()));
        }
    }

    private static Done sentResult(String done, MessageResponse message) {
        if (message != null && message.whatsappLink() != null) {
            return new Done(done + "; WhatsApp opened with the message ready: press Send there", message.whatsappLink());
        }
        String warnings = message == null || message.warnings() == null || message.warnings().isEmpty() ? ""
                : " (" + String.join(" ", message.warnings()) + ")";
        return new Done(done + warnings, null);
    }

    private static String channels(boolean email, boolean whatsapp) {
        return email && whatsapp ? "Email + WhatsApp" : email ? "Email" : "WhatsApp";
    }

    private void allow(AppUser actor, Capability capability, String what) {
        if (!accessPolicy.has(actor, capability)) {
            throw new IllegalArgumentException("Not allowed: this person can't " + what);
        }
    }

    private static String text(Map<String, Object> a, String key) {
        Object v = a.get(key);
        return v == null || !StringUtils.hasText(v.toString()) ? null : v.toString().strip();
    }

    private static String required(Map<String, Object> a, String key) {
        String v = text(a, key);
        if (v == null) {
            throw new IllegalArgumentException(key + " is required");
        }
        return v;
    }

    private static boolean bool(Map<String, Object> a, String key, boolean fallback) {
        Object v = a.get(key);
        return v == null ? fallback : Boolean.parseBoolean(v.toString());
    }

    private static void put(Map<String, String> params, String key, String value) {
        if (value != null) {
            params.put(key, value);
        }
    }
}
