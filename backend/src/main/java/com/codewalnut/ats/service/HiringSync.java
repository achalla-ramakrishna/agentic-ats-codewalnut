package com.codewalnut.ats.service;

import com.codewalnut.ats.client.AutopilotGoogle;
import com.codewalnut.ats.client.CalendarClient;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MeetRecords;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AutopilotAccount;
import com.codewalnut.ats.domain.HiringCheck;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.dto.HiringSyncDtos.Change;
import com.codewalnut.ats.dto.HiringSyncDtos.SyncState;
import com.codewalnut.ats.repository.AutopilotAccountRepository;
import com.codewalnut.ats.repository.HiringCheckRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.CompanyContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * PIPE-60 (ADR-0053): the app keeps itself up to date from the connected Google account: its email (PIPE-50, ASMT-57), its calendar and
 * who joined its Google Meet calls (INT-55). It checks when someone on the hiring team opens the app and every hour of the working day, one check at
 * a time for a company. It records what happened; whether someone passes, is rejected or goes on hold stays for a person to say.
 */
@Slf4j
@Service
public class HiringSync {

    private static final Duration OPENED_AGAIN = Duration.ofMinutes(10);
    private static final Duration PRESSED_AGAIN = Duration.ofMinutes(1);
    /** Google keeps who joined a call for 30 days. */
    private static final Duration FIRST_LOOK_BACK = Duration.ofDays(30);
    private static final Duration LOOK_BACK = Duration.ofDays(7);
    private static final Duration LOOK_AHEAD = Duration.ofDays(60);
    private static final int SHOWN = 30;

    private final AutopilotGoogle google;
    private final AutopilotAccountRepository accounts;
    private final AutopilotInbox inbox;
    private final AutopilotEngine engine;
    private final CalendarClient calendar;
    private final CalendarInterviews calendarInterviews;
    private final MeetRecords meets;
    private final InterviewRepository interviews;
    private final HiringCheckRepository checks;
    private final AccessPolicy accessPolicy;
    private final ObjectMapper json;
    private final ExecutorService executor;
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();

    public HiringSync(AutopilotGoogle google, AutopilotAccountRepository accounts, AutopilotInbox inbox, AutopilotEngine engine,
            CalendarClient calendar, CalendarInterviews calendarInterviews, MeetRecords meets, InterviewRepository interviews,
            HiringCheckRepository checks, AccessPolicy accessPolicy, ObjectMapper json, @Value("${ats.hiring-sync.async:true}") boolean async) {
        this.google = google;
        this.accounts = accounts;
        this.inbox = inbox;
        this.engine = engine;
        this.calendar = calendar;
        this.calendarInterviews = calendarInterviews;
        this.meets = meets;
        this.interviews = interviews;
        this.checks = checks;
        this.accessPolicy = accessPolicy;
        this.json = json;
        this.executor = async ? Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "hiring-sync");
            t.setDaemon(true);
            return t;
        }) : null;
    }

    public SyncState state(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        AutopilotAccount account = accounts.findFirstByOrderByConnectedAtDesc().orElse(null);
        HiringCheck last = checks.findFirstByFinishedAtNotNullOrderByFinishedAtDesc().orElse(null);
        List<Change> changes = checks.findByStartedAtAfterOrderByStartedAtDesc(Instant.now().minus(Duration.ofDays(1))).stream()
                .flatMap(c -> read(c.getChangesJson()).stream()).toList();
        return new SyncState(account != null || google.configured(), account != null, account == null ? null : account.getEmail(),
                account != null && account.isCanRead(), account != null && account.isCanSeeMeets(),
                CompanyContext.current().map(running::contains).orElse(false), last == null ? null : last.getFinishedAt(),
                last == null ? null : last.getProblem(), changes.stream().limit(SHOWN).toList(), changes.size());
    }

    /** Starts a check unless one runs or the last one is recent. pressed: someone asked for it, instead of just opening the app. */
    public SyncState check(AppUser actor, boolean pressed) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        CompanyContext.current().ifPresent(company -> start(company, pressed ? "BUTTON" : "OPENED", pressed ? PRESSED_AGAIN : OPENED_AGAIN));
        return state(actor);
    }

    /** Run as the company. */
    private void start(UUID company, String how, Duration atLeast) {
        AutopilotAccount account = accounts.findFirstByOrderByConnectedAtDesc().orElse(null);
        if (account == null) {
            return;
        }
        // Someone who has just allowed more doesn't have to wait for it to be read.
        boolean recent = checks.findByStartedAtAfterOrderByStartedAtDesc(Instant.now().minus(atLeast)).stream()
                .anyMatch(c -> c.getStartedAt().isAfter(account.getConnectedAt()));
        if (recent || !running.add(company)) {
            return;
        }
        Runnable work = () -> {
            try {
                CompanyContext.runAs(company, () -> run(how));
            } catch (RuntimeException e) {
                log.warn("Hiring check for {} stopped: {}", company, e.getMessage());
            } finally {
                running.remove(company);
            }
        };
        if (executor == null) {
            work.run();
        } else {
            executor.submit(work);
        }
    }

    private void run(String how) {
        Instant now = Instant.now();
        AutopilotAccount account = accounts.findFirstByOrderByConnectedAtDesc().orElseThrow();
        Duration since = checks.findFirstByFinishedAtNotNullAndProblemIsNullOrderByFinishedAtDesc()
                .map(c -> Duration.between(c.getStartedAt(), now).plusDays(1)).orElse(null);
        HiringCheck check = new HiringCheck();
        check.setStartedAt(now);
        check.setStartedBy(how);
        check = checks.save(check);
        List<Change> changes = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (account.isCanRead()) {
            part("Emails", problems, () -> inbox.read(null, since == null ? 0 : (int) since.toDays(), changes));
        }
        AppUser owner = inbox.hiringOwner();
        if (owner == null) {
            problems.add(account.getConnectedBy() + " can't manage openings any more, so nothing can be recorded. Someone who can should connect the account again.");
        } else {
            Duration back = since == null || since.compareTo(FIRST_LOOK_BACK) > 0 ? FIRST_LOOK_BACK : since.compareTo(LOOK_BACK) > 0 ? since : LOOK_BACK;
            part("Meetings", problems, () -> engine.asAccount(() -> meetings(owner, now.minus(back), now, changes)));
            if (account.isCanSeeMeets()) {
                part("Who joined", problems, () -> engine.asAccount(() -> joined(account.getEmail(), now, changes)));
            }
        }
        check.setFinishedAt(Instant.now());
        check.setChangesJson(write(inShort(changes)));
        String problem = String.join(" ", problems);
        check.setProblem(problem.isEmpty() ? null : problem.length() > 2000 ? problem.substring(0, 2000) : problem);
        checks.save(check);
        checks.deleteAll(checks.findByStartedAtBefore(now.minus(Duration.ofDays(60))));
        log.info("Hiring check ({}): {} changes{}", how, changes.size(), problems.isEmpty() ? "" : ", " + problems.size() + " problems");
    }

    /** One part that fails doesn't stop the others. */
    private static void part(String name, List<String> problems, Supplier<?> work) {
        try {
            work.get();
        } catch (CalendarNotConnectedException e) {
            problems.add(name + ": Google doesn't allow it any more. Connect the account again.");
        } catch (RuntimeException e) {
            log.warn("Hiring check, {}: {}", name, e.getMessage());
            problems.add(name + ": " + (e instanceof com.codewalnut.ats.client.CalendarException ? e.getMessage() : "something went wrong. It tries again next time."));
        }
    }

    private Void meetings(AppUser owner, Instant from, Instant now, List<Change> changes) {
        for (CalendarClient.Meeting m : calendar.meetings(from, now.plus(LOOK_AHEAD))) {
            try {
                changes.addAll(calendarInterviews.apply(owner, m, now));
            } catch (RuntimeException e) {
                log.warn("Couldn't record calendar event {}: {}", m.id(), e.getMessage());
            }
        }
        changes.addAll(calendarInterviews.calls(owner));
        return null;
    }

    private Void joined(String account, Instant now, List<Change> changes) {
        List<Interview> held = interviews.findByStatusAndJoinedIsNullAndCalendarEventIdNotNullAndMeetLinkNotNullAndEndAtBetween(
                InterviewStatus.SCHEDULED, now.minus(Duration.ofDays(29)), now.minus(Duration.ofMinutes(30)));
        for (Interview i : held) {
            boolean ours = i.getOrganizerEmail().equalsIgnoreCase(account);
            if (!ours && i.getEndAt().isBefore(now.minus(Duration.ofDays(2)))) {
                continue; // Google never told us about a colleague's call; it won't now.
            }
            List<MeetRecords.Person> people = meets.joined(i.getMeetLink(), i.getStartAt().minus(Duration.ofHours(1)), i.getEndAt().plus(Duration.ofHours(3)));
            Change c = calendarInterviews.joined(i.getId(), people, ours);
            if (c != null) {
                changes.add(c);
            }
        }
        return null;
    }

    /** Many of the same kind become one line. */
    private static List<Change> inShort(List<Change> changes) {
        List<Change> sent = changes.stream().filter(c -> "CODING_SENT".equals(c.kind())).toList();
        List<Change> out = new ArrayList<>(changes);
        if (sent.size() > 5) {
            out.removeAll(sent);
            out.add(Change.of("CODING_SENT", sent.size() + " candidates were sent the coding assignment by email.", null));
        }
        out.sort(Comparator.comparing(Change::at).reversed());
        return out;
    }

    private List<Change> read(String stored) {
        try {
            return stored == null ? List.of() : json.readValue(stored, new TypeReference<List<Change>>() {});
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private String write(List<Change> changes) {
        try {
            return changes.isEmpty() ? null : json.writeValueAsString(changes);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Every hour of the working day, 9:30 am to 6:30 pm, for every company with a connected account. */
    @org.springframework.stereotype.Component
    @EnableScheduling
    @ConditionalOnProperty(name = "ats.autopilot.schedule", havingValue = "true", matchIfMissing = true)
    @lombok.RequiredArgsConstructor
    static class Timer {
        private final HiringSync sync;
        private final AutopilotAccountRepository accounts;

        @Scheduled(cron = "${ats.hiring-sync.cron:0 30 9-18 * * *}", zone = "Asia/Kolkata")
        public void tick() {
            List<UUID> companies = CompanyContext.runAs(CompanyContext.ROOT, () -> accounts.findAll().stream().map(AutopilotAccount::getCompanyId)
                    .distinct().toList());
            companies.forEach(company -> CompanyContext.runAs(company, () -> sync.start(company, "TIMER", PRESSED_AGAIN)));
        }
    }
}
