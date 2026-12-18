package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.InductionSession;
import com.codewalnut.ats.domain.OnboardingAutopilot;
import com.codewalnut.ats.domain.OnboardingAutopilotAction;
import com.codewalnut.ats.domain.OnboardingDoer;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.domain.OnboardingTask;
import com.codewalnut.ats.domain.OnboardingTaskStatus;
import com.codewalnut.ats.domain.OnboardingTaskType;
import com.codewalnut.ats.dto.OnboardingAutopilotDtos.ActionView;
import com.codewalnut.ats.dto.OnboardingAutopilotDtos.Panel;
import com.codewalnut.ats.dto.OnboardingAutopilotDtos.Rules;
import com.codewalnut.ats.dto.OnboardingAutopilotDtos.RunResult;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.InductionSessionRepository;
import com.codewalnut.ats.repository.OnboardingAutopilotActionRepository;
import com.codewalnut.ats.repository.OnboardingAutopilotRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.repository.OnboardingTaskRepository;
import com.codewalnut.ats.repository.OnboardingTaskTypeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.CompanyContext;
import com.codewalnut.ats.security.Members;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * ONB-41: the Onboarding Autopilot. For every active packet in the company it reminds task owners before and on
 * the due date, escalates overdue work, nudges the new hire about their portal, reminds approvers, follows up
 * induction time proposals (and sends Meet invites for accepted times), and emails a Day-1 readiness check. It
 * only sends emails and invites: it never changes owners, cancels tasks or signs off Day 1. Each reminder happens
 * once (ref_key); a digest goes to the notify list at most every 12 hours.
 */
@Slf4j
@Service
public class OnboardingAutopilotService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    private final OnboardingAutopilotRepository settings;
    private final OnboardingAutopilotActionRepository actions;
    private final OnboardingPacketRepository packets;
    private final OnboardingTaskRepository tasks;
    private final OnboardingTaskTypeRepository types;
    private final InductionSessionRepository sessions;
    private final OnboardingApprovalService approvals;
    private final InductionService induction;
    private final AppUserRepository users;
    private final Members members;
    private final AccessPolicy accessPolicy;
    private final MailClient mail;
    private final AutopilotEngine engine;
    private final com.codewalnut.ats.client.AutopilotGoogle google;

    public OnboardingAutopilotService(OnboardingAutopilotRepository settings, OnboardingAutopilotActionRepository actions,
            OnboardingPacketRepository packets, OnboardingTaskRepository tasks, OnboardingTaskTypeRepository types,
            InductionSessionRepository sessions, OnboardingApprovalService approvals, InductionService induction,
            AppUserRepository users, Members members, AccessPolicy accessPolicy, MailClient mail, AutopilotEngine engine,
            com.codewalnut.ats.client.AutopilotGoogle google) {
        this.settings = settings;
        this.actions = actions;
        this.packets = packets;
        this.tasks = tasks;
        this.types = types;
        this.sessions = sessions;
        this.approvals = approvals;
        this.induction = induction;
        this.users = users;
        this.members = members;
        this.accessPolicy = accessPolicy;
        this.mail = mail;
        this.engine = engine;
        this.google = google;
    }

    // ---------------------------------------------------------------- settings and panel

    public Panel panel(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingAutopilot s = settings.findFirstBy().orElse(null);
        Rules rules = s == null ? Rules.defaults(actor.getEmail()) : rules(s);
        List<ActionView> recent = actions.findTop100ByOrderByCreatedAtDesc().stream().map(this::view).toList();
        return new Panel(rules, s == null ? actor.getEmail() : s.getOwnerEmail(), accountEmail(), recent);
    }

    private String accountEmail() {
        try {
            return google.accountEmail();
        } catch (RuntimeException e) {
            return null;
        }
    }

    public Panel save(AppUser actor, Rules r) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingAutopilot s = settings.findFirstBy().orElseGet(OnboardingAutopilot::new);
        s.setEnabled(r.enabled());
        s.setOwnerEmail(actor.getEmail());
        s.setRemindBeforeDays(clamp(r.remindBeforeDays(), 0, 14));
        s.setEscalateAfterDays(clamp(r.escalateAfterDays(), 1, 30));
        s.setEscalateTo(emails(r.escalateTo()));
        s.setNudgeNewHire(r.nudgeNewHire());
        s.setApprovalAfterHours(clamp(r.approvalAfterHours(), 1, 240));
        s.setInductionFollowup(r.inductionFollowup());
        s.setDay1Days(clamp(r.day1Days(), 0, 14));
        s.setFollowUpDays(r.followUpDays() == null ? 1 : clamp(r.followUpDays(), 0, 14));
        s.setNotifyEmails(emails(r.notifyEmails()));
        s.setUpdatedAt(Instant.now());
        settings.save(s);
        return panel(actor);
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    static String emails(List<String> list) {
        if (list == null) {
            return null;
        }
        List<String> out = list.stream().filter(StringUtils::hasText).map(e -> e.strip().toLowerCase(Locale.ROOT)).distinct().toList();
        for (String e : out) {
            if (!e.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
                throw new IllegalArgumentException("Not an email address: " + e);
            }
        }
        return out.isEmpty() ? null : String.join(",", out);
    }

    static List<String> split(String csv) {
        return csv == null || csv.isBlank() ? List.of() : List.of(csv.split(","));
    }

    private static Rules rules(OnboardingAutopilot s) {
        return new Rules(s.isEnabled(), s.getRemindBeforeDays(), s.getEscalateAfterDays(), split(s.getEscalateTo()), s.isNudgeNewHire(),
                s.getApprovalAfterHours(), s.isInductionFollowup(), s.getDay1Days(), split(s.getNotifyEmails()), s.getFollowUpDays());
    }

    private ActionView view(OnboardingAutopilotAction a) {
        String who = a.getPacketId() == null ? null
                : packets.findById(a.getPacketId()).map(OnboardingPacket::getNewHireName).orElse(null);
        return new ActionView(a.getId(), a.getPacketId(), who, a.getKind(), label(a.getKind()), a.getStatus(), a.getDetail(), a.getCreatedAt());
    }

    static String label(String kind) {
        return switch (kind) {
            case "REMIND_OWNER" -> "Reminded a task owner";
            case "ESCALATE" -> "Escalated an overdue task";
            case "NUDGE_NEW_HIRE" -> "Nudged the new hire";
            case "REMIND_APPROVER" -> "Reminded an approver";
            case "INDUCTION" -> "Induction follow-up";
            case "DAY1_CHECK" -> "Day-1 readiness check";
            case "READ_EMAIL" -> "Read an email";
            default -> kind;
        };
    }

    /** PIPE-50: the inbox reader logs what it did for a new hire here, so it shows on the panel and in the digest. */
    public void log(UUID packetId, String kind, String ref, String detail) {
        record(packetId, kind, ref, OnboardingAutopilotAction.DONE, detail);
    }

    // ---------------------------------------------------------------- the run

    /** Runs the Autopilot for the current company now. */
    public RunResult runNow(AppUser actor, String base) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        return run(base);
    }

    RunResult run(String requestBase) {
        OnboardingAutopilot s = settings.findFirstBy().orElse(null);
        if (s == null || !s.isEnabled()) {
            return new RunResult(0, 0, "The Onboarding Autopilot is off.");
        }
        AppUser owner = users.findByEmail(s.getOwnerEmail()).map(members::withRoles).orElse(null);
        if (owner == null || !owner.isActive() || !accessPolicy.has(owner, Capability.MANAGE_ONBOARDING)) {
            return new RunResult(0, 1, s.getOwnerEmail() + " can no longer manage onboarding; turn the Autopilot on again as someone who can.");
        }
        String base = engine.baseUrl(requestBase);
        Instant start = Instant.now();
        LocalDate today = LocalDate.now(INDIA);
        Map<UUID, AppUser> people = members.activeUsers().stream().collect(Collectors.toMap(AppUser::getId, Function.identity(), (a, b) -> a));
        Map<UUID, OnboardingTaskType> typeMap = types.findAll().stream().collect(Collectors.toMap(OnboardingTaskType::getId, Function.identity()));
        Counter c = new Counter();
        for (OnboardingPacket p : packets.findAllByOrderByCreatedAtDesc()) {
            if (p.getStatus() != OnboardingPacketStatus.ACTIVE) {
                continue;
            }
            List<OnboardingTask> list = tasks.findByPacketIdOrderByPositionAsc(p.getId());
            for (OnboardingTask t : list) {
                if (t.getStatus().finished()) {
                    continue;
                }
                ownerReminders(s, p, t, people, today, base, c);
                approverReminder(s, p, t, people, typeMap, base, c);
            }
            if (s.isNudgeNewHire()) {
                nudgeNewHire(p, list, today, base, c);
            }
            if (s.isInductionFollowup()) {
                inductionFollowUp(owner, p, people, base, c);
            }
            day1Check(s, p, list, people, today, base, c);
        }
        digest(s, base, start);
        return new RunResult(c.done, c.failed, c.done + c.failed == 0 ? "Nothing needed doing."
                : "Sent " + c.done + " email" + (c.done == 1 ? "" : "s") + (c.failed > 0 ? "; " + c.failed + " failed" : "") + ".");
    }

    private static final class Counter {
        int done;
        int failed;
    }

    private void ownerReminders(OnboardingAutopilot s, OnboardingPacket p, OnboardingTask t, Map<UUID, AppUser> people, LocalDate today,
            String base, Counter c) {
        if (t.getDoneBy() == OnboardingDoer.NEW_HIRE || t.getAssigneeId() == null) {
            return;
        }
        if (t.getDueDate() == null) {
            followUp(s, p, t, people.get(t.getAssigneeId()), base, c);
            return;
        }
        AppUser owner = people.get(t.getAssigneeId());
        long days = ChronoUnit.DAYS.between(today, t.getDueDate());
        followUp(s, p, t, owner, base, c);
        String what = t.getTitle() + " for " + p.getNewHireName();
        if (owner != null && days >= 0 && days <= s.getRemindBeforeDays()) {
            String ref = (days == 0 ? "due-today:" : "due-soon:") + t.getId() + ":" + t.getDueDate();
            send(c, p.getId(), "REMIND_OWNER", ref, owner.getEmail(),
                    (days == 0 ? "Due today: " : "Due " + DAY.format(t.getDueDate()) + ": ") + what,
                    "Hi " + first(owner) + ",\n\nA friendly reminder: the onboarding task \"" + t.getTitle() + "\" for " + p.getNewHireName()
                            + (p.getJoiningDate() != null ? " (joining " + DAY.format(p.getJoiningDate()) + ")" : "") + " is due "
                            + (days == 0 ? "today" : DAY.format(t.getDueDate())) + ".\n\nOpen your onboarding tasks to add notes, attach files and mark it done:\n"
                            + base + "onboarding/my-tasks\n\nThanks!",
                    "Reminded " + name(owner) + ": " + t.getTitle() + (days == 0 ? " (due today)" : " (due " + DAY.format(t.getDueDate()) + ")"));
        }
        if (-days >= s.getEscalateAfterDays()) {
            List<String> to = split(s.getEscalateTo()).isEmpty() ? split(s.getNotifyEmails()) : split(s.getEscalateTo());
            if (to.isEmpty()) {
                to = List.of(s.getOwnerEmail());
            }
            String ref = "escalate:" + t.getId() + ":" + t.getDueDate();
            if (actions.existsByRefKey(ref)) {
                return;
            }
            String body = "Hi,\n\nThis onboarding task is " + (-days) + " days overdue:\n\n• " + t.getTitle() + " for " + p.getNewHireName()
                    + "\n• Owner: " + (owner == null ? "nobody" : name(owner) + " (" + owner.getEmail() + ")")
                    + "\n• Was due: " + DAY.format(t.getDueDate())
                    + (p.getJoiningDate() != null ? "\n• Joining: " + DAY.format(p.getJoiningDate()) : "")
                    + "\n\nOpen the packet: " + base + "onboarding/packets/" + p.getId() + "\n";
            sendMany(c, p.getId(), "ESCALATE", ref, to, "Overdue onboarding task: " + what, body,
                    "Escalated: " + t.getTitle() + " is " + (-days) + " days overdue" + (owner == null ? "" : " (" + name(owner) + ")"));
        }
    }

    /** ONB-42: the owner was emailed when they got the task; if it's still not started a day later, one reminder. */
    private void followUp(OnboardingAutopilot s, OnboardingPacket p, OnboardingTask t, AppUser owner, String base, Counter c) {
        if (owner == null || s.getFollowUpDays() <= 0 || t.getStatus() != OnboardingTaskStatus.TODO) {
            return;
        }
        Instant given = t.getAssignedAt() != null ? t.getAssignedAt() : t.getCreatedAt();
        if (given == null || given.isAfter(Instant.now().minus(Duration.ofDays(s.getFollowUpDays())))) {
            return;
        }
        send(c, p.getId(), "REMIND_OWNER", "follow-up:" + t.getId() + ":" + t.getAssigneeId(), owner.getEmail(),
                "Reminder: " + t.getTitle() + " for " + p.getNewHireName(),
                "Hi " + first(owner) + ",\n\nA gentle reminder about the onboarding task \"" + t.getTitle() + "\" for " + p.getNewHireName()
                        + (p.getJoiningDate() != null ? " (joining " + DAY.format(p.getJoiningDate()) + ")" : "")
                        + (t.getDueDate() != null ? ", due " + DAY.format(t.getDueDate()) : "") + ". It hasn't been started yet.\n\n"
                        + "Open your onboarding tasks to add notes, attach files and links, and mark it done:\n" + base
                        + "onboarding/my-tasks\n\nThanks!",
                "Followed up with " + name(owner) + ": " + t.getTitle() + " (not started)");
    }

    private void approverReminder(OnboardingAutopilot s, OnboardingPacket p, OnboardingTask t, Map<UUID, AppUser> people,
            Map<UUID, OnboardingTaskType> typeMap, String base, Counter c) {
        if (t.getStatus() != OnboardingTaskStatus.WAITING_APPROVAL || t.getSubmittedAt() == null
                || t.getSubmittedAt().isAfter(Instant.now().minus(Duration.ofHours(s.getApprovalAfterHours())))) {
            return;
        }
        UUID approverId = approvals.approver(t, typeMap);
        List<String> to = approverId != null && people.get(approverId) != null ? List.of(people.get(approverId).getEmail())
                : split(s.getNotifyEmails()).isEmpty() ? List.of(s.getOwnerEmail()) : split(s.getNotifyEmails());
        sendMany(c, p.getId(), "REMIND_APPROVER", "approve:" + t.getId() + ":" + t.getSubmittedAt().toEpochMilli(), to,
                "Waiting for your approval: " + t.getTitle() + " for " + p.getNewHireName(),
                "Hi,\n\n\"" + t.getTitle() + "\" for " + p.getNewHireName() + " was marked done "
                        + OnboardingApprovalService.waitingDays(t.getSubmittedAt()) + " day(s) ago and is waiting for approval.\n\n"
                        + "Approve it or send it back: " + base + "onboarding/approvals\n",
                "Reminded the approver of " + t.getTitle());
    }

    private void nudgeNewHire(OnboardingPacket p, List<OnboardingTask> list, LocalDate today, String base, Counter c) {
        if (p.getInviteSentAt() == null || p.portalEmail() == null) {
            return; // they haven't been invited to the portal yet
        }
        List<OnboardingTask> open = list.stream().filter(t -> t.getDoneBy() == OnboardingDoer.NEW_HIRE && !t.getStatus().finished()).toList();
        if (open.isEmpty() || (p.getJoiningDate() != null && ChronoUnit.DAYS.between(today, p.getJoiningDate()) > 14)) {
            return;
        }
        String ref = "newhire:" + p.getId() + ":" + (today.toEpochDay() / 3);
        StringBuilder b = new StringBuilder("Hi ").append(p.getNewHireName().strip().split("\\s+")[0])
                .append(",\n\nWe're looking forward to having you").append(p.getJoiningDate() != null ? " on " + DAY.format(p.getJoiningDate()) : "")
                .append("! A few things are still waiting for you in your onboarding portal:\n\n");
        open.forEach(t -> b.append("• ").append(t.getTitle()).append(t.getDueDate() != null ? " (by " + DAY.format(t.getDueDate()) + ")" : "").append('\n'));
        b.append("\nOpen ").append(base).append("welcome and sign in with Google using ").append(p.portalEmail())
                .append(".\n\nIf anything is unclear, just reply to this email.\n\nThanks!");
        send(c, p.getId(), "NUDGE_NEW_HIRE", ref, p.portalEmail(), "A few onboarding steps are waiting for you", b.toString(),
                "Nudged " + p.getNewHireName() + " about " + open.size() + " portal step" + (open.size() == 1 ? "" : "s"));
    }

    private void inductionFollowUp(AppUser owner, OnboardingPacket p, Map<UUID, AppUser> people, String base, Counter c) {
        List<InductionSession> list = sessions.findByPacketIdOrderByPositionAsc(p.getId());
        boolean accepted = false;
        for (InductionSession s : list) {
            if (s.getAcceptedSlot() != null && s.getCalendarEventId() == null) {
                accepted = true;
            }
            if (StringUtils.hasText(s.getProposedSlots()) && s.getAcceptedSlot() == null && s.getProposedAt() != null
                    && s.getProposedAt().isBefore(Instant.now().minus(Duration.ofDays(1))) && s.getTrainerId() != null
                    && people.get(s.getTrainerId()) != null) {
                AppUser trainer = people.get(s.getTrainerId());
                send(c, p.getId(), "INDUCTION", "pick:" + s.getId() + ":" + s.getProposedAt().toEpochMilli(), trainer.getEmail(),
                        "Please pick a time: " + s.getTitle() + " for " + p.getNewHireName(),
                        "Hi " + first(trainer) + ",\n\nHR proposed times for the induction session \"" + s.getTitle() + "\" with "
                                + p.getNewHireName() + " and they're still waiting for you to pick one.\n\nPick a time (or say none work): "
                                + base + "onboarding/packets/" + p.getId() + "\n\nThanks!",
                        "Reminded " + name(trainer) + " to pick a time for " + s.getTitle());
            }
        }
        if (accepted) {
            String ref = "invites:" + p.getId() + ":" + LocalDate.now(INDIA);
            if (actions.existsByRefKey(ref)) {
                return;
            }
            try {
                var r = engine.asAccount(() -> induction.sendAccepted(owner, p.getId()));
                if (r.sent() > 0) {
                    record(p.getId(), "INDUCTION", ref, OnboardingAutopilotAction.DONE, r.message());
                    c.done += r.sent();
                }
            } catch (RuntimeException e) {
                record(p.getId(), "INDUCTION", ref, OnboardingAutopilotAction.FAILED, "Meet invites not sent: " + e.getMessage());
                c.failed++;
            }
        }
    }

    private void day1Check(OnboardingAutopilot s, OnboardingPacket p, List<OnboardingTask> list, Map<UUID, AppUser> people, LocalDate today,
            String base, Counter c) {
        if (p.getJoiningDate() == null) {
            return;
        }
        long days = ChronoUnit.DAYS.between(today, p.getJoiningDate());
        if (days < 0 || days > s.getDay1Days()) {
            return;
        }
        List<OnboardingTask> open = list.stream().filter(t -> !t.getStatus().finished()).toList();
        long done = list.size() - open.size();
        StringBuilder b = new StringBuilder("Hi,\n\n").append(p.getNewHireName()).append(" joins ")
                .append(days == 0 ? "today" : "on " + DAY.format(p.getJoiningDate())).append(". Onboarding is ")
                .append(done).append(" of ").append(list.size()).append(" done.\n");
        if (open.isEmpty()) {
            b.append("\nEverything is ready. ✅ Sign off Day 1 on the packet when you're happy.\n");
        } else {
            b.append("\nStill open (at risk for Day 1):\n");
            for (OnboardingTask t : open) {
                AppUser o = t.getAssigneeId() == null ? null : people.get(t.getAssigneeId());
                b.append("• ").append(t.getTitle()).append(" — ")
                        .append(t.getDoneBy() == OnboardingDoer.NEW_HIRE ? "the new hire" : o == null ? "no owner" : name(o))
                        .append(t.getDueDate() != null && t.getDueDate().isBefore(today) ? " (overdue)" : "")
                        .append(t.getStatus() == OnboardingTaskStatus.WAITING_APPROVAL ? " (waiting for approval)" : "").append('\n');
            }
        }
        b.append("\nOpen the packet: ").append(base).append("onboarding/packets/").append(p.getId()).append('\n');
        List<String> to = split(s.getNotifyEmails()).isEmpty() ? List.of(s.getOwnerEmail()) : split(s.getNotifyEmails());
        sendMany(c, p.getId(), "DAY1_CHECK", "day1:" + p.getId() + ":" + p.getJoiningDate(), to,
                "Day-1 check: " + p.getNewHireName() + (open.isEmpty() ? " is ready" : " — " + open.size() + " open"), b.toString(),
                "Day-1 check sent: " + (open.isEmpty() ? "all ready" : open.size() + " task" + (open.size() == 1 ? "" : "s") + " open"));
    }

    // ---------------------------------------------------------------- sending and the log

    private void send(Counter c, UUID packetId, String kind, String ref, String to, String subject, String body, String detail) {
        sendMany(c, packetId, kind, ref, List.of(to), subject, body, detail);
    }

    private void sendMany(Counter c, UUID packetId, String kind, String ref, List<String> to, String subject, String body, String detail) {
        if (actions.existsByRefKey(ref)) {
            return;
        }
        try {
            engine.asAccount(() -> {
                for (String t : to) {
                    mail.send(new MailClient.Email(t, subject, body));
                }
                return null;
            });
            record(packetId, kind, ref, OnboardingAutopilotAction.DONE, detail);
            c.done++;
        } catch (CalendarNotConnectedException | CalendarException e) {
            record(packetId, kind, ref + ":failed:" + LocalDate.now(INDIA), OnboardingAutopilotAction.FAILED,
                    detail + " — not sent: " + (e instanceof CalendarNotConnectedException ? "connect the Autopilot's Google account" : e.getMessage()));
            c.failed++;
        }
    }

    private void record(UUID packetId, String kind, String ref, String status, String detail) {
        if (actions.existsByRefKey(ref)) {
            return;
        }
        OnboardingAutopilotAction a = new OnboardingAutopilotAction();
        a.setPacketId(packetId);
        a.setKind(kind);
        a.setRefKey(ref.length() > 150 ? ref.substring(0, 150) : ref);
        a.setStatus(status);
        a.setDetail(detail);
        a.setCreatedAt(Instant.now());
        actions.save(a);
    }

    private void digest(OnboardingAutopilot s, String base, Instant runStart) {
        if (s.getLastDigestAt() != null && s.getLastDigestAt().isAfter(runStart.minus(Duration.ofHours(12)))) {
            return;
        }
        Instant since = s.getLastDigestAt() == null ? runStart.minus(Duration.ofDays(1)) : s.getLastDigestAt();
        List<OnboardingAutopilotAction> news = actions.findByCreatedAtAfterOrderByCreatedAtAsc(since);
        if (news.isEmpty()) {
            return;
        }
        Map<String, Long> counts = news.stream().collect(Collectors.groupingBy(a -> label(a.getKind()), LinkedHashMap::new, Collectors.counting()));
        StringBuilder b = new StringBuilder("Hi,\n\nThe Onboarding Autopilot since the last update:\n\n");
        counts.forEach((k, v) -> b.append("• ").append(k).append(": ").append(v).append('\n'));
        List<String> lines = new ArrayList<>();
        for (OnboardingAutopilotAction a : news) {
            String who = a.getPacketId() == null ? "" : packets.findById(a.getPacketId()).map(p -> p.getNewHireName() + ": ").orElse("");
            lines.add((OnboardingAutopilotAction.FAILED.equals(a.getStatus()) ? "⚠ " : "– ") + who + a.getDetail());
        }
        b.append('\n').append(String.join("\n", lines)).append("\n\nOpen onboarding: ").append(base).append("onboarding\n");
        try {
            engine.asAccount(() -> {
                for (String to : split(s.getNotifyEmails()).isEmpty() ? List.of(s.getOwnerEmail()) : split(s.getNotifyEmails())) {
                    mail.send(new MailClient.Email(to, "Onboarding Autopilot: " + news.size() + " update" + (news.size() == 1 ? "" : "s"), b.toString()));
                }
                return null;
            });
            s.setLastDigestAt(Instant.now());
            settings.save(s);
        } catch (RuntimeException e) {
            log.warn("Onboarding Autopilot digest not sent: {}", e.getMessage());
        }
    }

    private static String name(AppUser u) {
        return StringUtils.hasText(u.getName()) ? u.getName() : u.getEmail();
    }

    private static String first(AppUser u) {
        return name(u).strip().split("\\s+")[0];
    }

    /** Every 30 minutes, each company that has it on. */
    @org.springframework.stereotype.Component
    @EnableScheduling
    @ConditionalOnProperty(name = "ats.autopilot.schedule", havingValue = "true", matchIfMissing = true)
    @lombok.RequiredArgsConstructor
    static class Timer {
        private final OnboardingAutopilotService service;
        private final OnboardingAutopilotRepository settings;

        @Scheduled(fixedDelayString = "${ats.autopilot.interval-ms:1800000}", initialDelayString = "${ats.autopilot.initial-ms:300000}")
        public void tick() {
            for (OnboardingAutopilot s : CompanyContext.runAs(CompanyContext.ROOT, settings::findByEnabledTrue)) {
                try {
                    CompanyContext.runAs(s.getCompanyId(), () -> {
                        RunResult r = service.run(null);
                        if (r.sent() + r.failed() > 0) {
                            log.info("Onboarding Autopilot {}: {}", s.getCompanyId(), r.message());
                        }
                    });
                } catch (RuntimeException e) {
                    log.warn("Onboarding Autopilot for {} stopped: {}", s.getCompanyId(), e.getMessage());
                }
            }
        }
    }
}
