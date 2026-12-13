package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.OnboardingCategory;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.domain.OnboardingTask;
import com.codewalnut.ats.dto.OnboardingDashboardDtos.Bottleneck;
import com.codewalnut.ats.dto.OnboardingDashboardDtos.ClientProgress;
import com.codewalnut.ats.dto.OnboardingDashboardDtos.Dashboard;
import com.codewalnut.ats.dto.OnboardingDashboardDtos.HireProgress;
import com.codewalnut.ats.dto.OnboardingDashboardDtos.Overall;
import com.codewalnut.ats.dto.OnboardingDashboardDtos.OwnerLoad;
import com.codewalnut.ats.dto.OnboardingDashboardDtos.TimeToOnboard;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.repository.OnboardingTaskRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The onboarding dashboard (ONB-15): one read over the current company's packets and tasks. Percent complete is
 * finished tasks (done or not needed) over all tasks, the same as on each packet.
 */
@Service
public class OnboardingDashboardService {

    static final int JOINING_SOON_DAYS = 14;
    static final int RISK_WINDOW_DAYS = 7;
    static final int RISK_PERCENT = 70;

    private final OnboardingPacketRepository packetRepository;
    private final OnboardingTaskRepository taskRepository;
    private final AppUserRepository userRepository;
    private final AccessPolicy accessPolicy;
    private final Clock clock;
    private final InductionService inductionService;

    @org.springframework.beans.factory.annotation.Autowired
    public OnboardingDashboardService(OnboardingPacketRepository packetRepository, OnboardingTaskRepository taskRepository,
            AppUserRepository userRepository, AccessPolicy accessPolicy, InductionService inductionService) {
        this(packetRepository, taskRepository, userRepository, accessPolicy, Clock.system(ZoneId.of("Asia/Kolkata")),
                inductionService);
    }

    OnboardingDashboardService(OnboardingPacketRepository packetRepository, OnboardingTaskRepository taskRepository,
            AppUserRepository userRepository, AccessPolicy accessPolicy, Clock clock, InductionService inductionService) {
        this.inductionService = inductionService;
        this.packetRepository = packetRepository;
        this.taskRepository = taskRepository;
        this.userRepository = userRepository;
        this.accessPolicy = accessPolicy;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        LocalDate today = LocalDate.now(clock);
        Instant now = clock.instant();
        List<OnboardingPacket> packets = packetRepository.findAllByOrderByCreatedAtDesc();
        Map<UUID, List<OnboardingTask>> tasksByPacket = taskRepository.findByPacketIdIn(
                        packets.stream().map(OnboardingPacket::getId).toList())
                .stream().collect(Collectors.groupingBy(OnboardingTask::getPacketId));
        List<OnboardingPacket> active = packets.stream().filter(p -> p.getStatus() == OnboardingPacketStatus.ACTIVE).toList();
        List<OnboardingTask> activeTasks = active.stream()
                .flatMap(p -> tasksByPacket.getOrDefault(p.getId(), List.of()).stream()).toList();

        int finished = (int) activeTasks.stream().filter(t -> t.getStatus().finished()).count();
        int overdue = (int) activeTasks.stream().filter(t -> overdue(t, today)).count();
        int unassigned = (int) activeTasks.stream().filter(t -> !t.getStatus().finished() && t.getAssigneeId() == null
                && t.getDoneBy() == com.codewalnut.ats.domain.OnboardingDoer.STAFF).count();
        int completedRecently = (int) packets.stream()
                .filter(p -> p.getStatus() == OnboardingPacketStatus.COMPLETED && p.getCompletedAt() != null
                        && p.getCompletedAt().isAfter(now.minus(Duration.ofDays(30))))
                .count();
        Overall overall = new Overall(active.size(), activeTasks.size(), finished, percent(finished, activeTasks.size()),
                overdue, unassigned, completedRecently);

        List<HireProgress> hires = active.stream()
                .map(p -> progress(p, tasksByPacket.getOrDefault(p.getId(), List.of()), today))
                .toList();
        List<HireProgress> joiningSoon = hires.stream()
                .filter(h -> h.joiningDate() != null && h.daysToJoin() >= 0 && h.daysToJoin() <= JOINING_SOON_DAYS)
                .sorted(Comparator.comparing(HireProgress::joiningDate))
                .toList();
        List<HireProgress> atRisk = hires.stream()
                .filter(h -> h.reason() != null)
                .sorted(Comparator.comparing(HireProgress::daysToJoin))
                .toList();

        return new Dashboard(overall, joiningSoon, atRisk, timeToOnboard(packets, tasksByPacket, now),
                byCategory(activeTasks, packets, tasksByPacket, today), byOwner(activeTasks, today),
                byClient(active, tasksByPacket, today), induction(active, today));
    }

    /** ONB-33: how far each hire's Induction Program is, and which sessions people struggle with. */
    private com.codewalnut.ats.dto.OnboardingDashboardDtos.Induction induction(List<OnboardingPacket> active,
            LocalDate today) {
        Map<UUID, List<com.codewalnut.ats.domain.InductionSession>> byPacket = inductionService.sessionsOf(
                active.stream().map(OnboardingPacket::getId).toList());
        java.time.format.DateTimeFormatter when = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, HH:mm",
                java.util.Locale.ENGLISH).withZone(java.time.ZoneId.of("Asia/Kolkata"));
        List<com.codewalnut.ats.dto.OnboardingDashboardDtos.HireInduction> people = new ArrayList<>();
        List<com.codewalnut.ats.domain.InductionSession> all = new ArrayList<>();
        for (OnboardingPacket p : active) {
            List<com.codewalnut.ats.domain.InductionSession> sessions = byPacket.getOrDefault(p.getId(), List.of())
                    .stream().sorted(java.util.Comparator.comparingInt(
                            com.codewalnut.ats.domain.InductionSession::getPosition)).toList();
            if (sessions.isEmpty()) {
                continue;
            }
            all.addAll(sessions);
            int held = (int) sessions.stream().filter(s -> "HELD".equals(s.getStatus())).count();
            int done = (int) sessions.stream().filter(com.codewalnut.ats.domain.InductionSession::done).count();
            int quizzes = (int) sessions.stream().filter(com.codewalnut.ats.domain.InductionSession::hasQuiz).count();
            int passed = (int) sessions.stream().filter(s -> s.hasQuiz() && s.getQuizPassedAt() != null).count();
            int exercises = (int) sessions.stream().filter(com.codewalnut.ats.domain.InductionSession::hasExercise)
                    .count();
            int accepted = (int) sessions.stream().filter(s -> "ACCEPTED".equals(s.getExerciseStatus())).count();
            String next = sessions.stream()
                    .filter(s -> "SCHEDULED".equals(s.getStatus()) && s.getStartsAt() != null)
                    .min(java.util.Comparator.comparing(com.codewalnut.ats.domain.InductionSession::getStartsAt))
                    .map(s -> s.getTitle() + " · " + when.format(s.getStartsAt()))
                    .orElse(null);
            long unscheduled = sessions.stream().filter(s -> "PLANNED".equals(s.getStatus())).count();
            if (next == null) {
                next = done == sessions.size() ? "All sessions done"
                        : unscheduled > 0 ? unscheduled + (unscheduled == 1 ? " session" : " sessions") + " to schedule"
                        : "Quizzes and exercises to finish";
            }
            long workdaysLeft = p.getJoiningDate() == null ? Long.MAX_VALUE
                    : today.datesUntil(p.getJoiningDate()).filter(d -> d.getDayOfWeek().getValue() <= 5).count();
            boolean behind = sessions.size() - done > workdaysLeft;
            people.add(new com.codewalnut.ats.dto.OnboardingDashboardDtos.HireInduction(p.getId(), p.getNewHireName(),
                    p.getClientName(), p.getJoiningDate(), sessions.size(), held, done, passed, quizzes, accepted,
                    exercises, percent(done, sessions.size()), next, behind));
        }
        people.sort(java.util.Comparator.comparing(
                com.codewalnut.ats.dto.OnboardingDashboardDtos.HireInduction::joiningDate,
                java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));
        Map<String, List<com.codewalnut.ats.domain.InductionSession>> byTitle = all.stream().collect(
                Collectors.groupingBy(s -> s.getTitle().strip(), java.util.LinkedHashMap::new, Collectors.toList()));
        List<com.codewalnut.ats.dto.OnboardingDashboardDtos.ModuleStat> modules = byTitle.entrySet().stream()
                .map(e -> {
                    List<com.codewalnut.ats.domain.InductionSession> ss = e.getValue();
                    List<Integer> scores = ss.stream().map(com.codewalnut.ats.domain.InductionSession::getQuizScore)
                            .filter(java.util.Objects::nonNull).toList();
                    return new com.codewalnut.ats.dto.OnboardingDashboardDtos.ModuleStat(e.getKey(), ss.size(),
                            (int) ss.stream().filter(com.codewalnut.ats.domain.InductionSession::done).count(),
                            scores.isEmpty() ? null
                                    : (int) Math.round(scores.stream().mapToInt(Integer::intValue).average().orElse(0)),
                            ss.stream().mapToInt(s -> Math.max(0, s.getQuizAttempts() - 1)).sum(),
                            (int) ss.stream().filter(s -> "SENT_BACK".equals(s.getExerciseStatus())).count(),
                            (int) ss.stream().filter(s -> "SUBMITTED".equals(s.getExerciseStatus())).count());
                })
                .toList();
        List<Integer> scores = all.stream().map(com.codewalnut.ats.domain.InductionSession::getQuizScore)
                .filter(java.util.Objects::nonNull).toList();
        int done = (int) all.stream().filter(com.codewalnut.ats.domain.InductionSession::done).count();
        return new com.codewalnut.ats.dto.OnboardingDashboardDtos.Induction(people.size(), all.size(),
                (int) all.stream().filter(s -> "HELD".equals(s.getStatus())).count(), done, percent(done, all.size()),
                (int) all.stream().filter(s -> s.hasQuiz() && s.getQuizPassedAt() != null).count(),
                (int) all.stream().filter(com.codewalnut.ats.domain.InductionSession::hasQuiz).count(),
                scores.isEmpty() ? null
                        : (int) Math.round(scores.stream().mapToInt(Integer::intValue).average().orElse(0)),
                (int) all.stream().filter(s -> "ACCEPTED".equals(s.getExerciseStatus())).count(),
                (int) all.stream().filter(com.codewalnut.ats.domain.InductionSession::hasExercise).count(),
                (int) all.stream().filter(s -> "SUBMITTED".equals(s.getExerciseStatus())).count(),
                (int) all.stream().filter(s -> "PLANNED".equals(s.getStatus())).count(), people, modules);
    }

    private HireProgress progress(OnboardingPacket p, List<OnboardingTask> tasks, LocalDate today) {
        int done = (int) tasks.stream().filter(t -> t.getStatus().finished()).count();
        int pct = percent(done, tasks.size());
        int overdue = (int) tasks.stream().filter(t -> overdue(t, today)).count();
        long daysToJoin = p.getJoiningDate() == null ? Long.MAX_VALUE : ChronoUnit.DAYS.between(today, p.getJoiningDate());
        boolean behind = behind(p, pct, today);
        List<String> reasons = new ArrayList<>();
        if (overdue > 0) {
            reasons.add(overdue + (overdue == 1 ? " task is" : " tasks are") + " overdue");
        }
        if (p.getJoiningDate() != null && daysToJoin <= RISK_WINDOW_DAYS && pct < RISK_PERCENT) {
            reasons.add(daysToJoin < 0 ? "joined " + (-daysToJoin) + " days ago at " + pct + "%"
                    : daysToJoin == 0 ? "joins today at " + pct + "%" : "joins in " + daysToJoin + " days at " + pct + "%");
        }
        long unassigned = tasks.stream().filter(t -> !t.getStatus().finished() && t.getAssigneeId() == null
                && t.getDoneBy() == com.codewalnut.ats.domain.OnboardingDoer.STAFF).count();
        if (unassigned > 0 && !reasons.isEmpty()) {
            reasons.add(unassigned + " not assigned");
        }
        return new HireProgress(p.getId(), p.getNewHireName(), p.getJobTitle(), p.getClientName(), p.getJoiningDate(),
                daysToJoin == Long.MAX_VALUE ? 0 : daysToJoin, pct, tasks.size() - done, overdue, behind,
                reasons.isEmpty() ? null : capitalise(String.join("; ", reasons)));
    }

    /** Below a straight line from 0% when the packet started to 100% the day before joining. */
    private boolean behind(OnboardingPacket p, int pct, LocalDate today) {
        if (p.getJoiningDate() == null || p.getCreatedAt() == null) {
            return false;
        }
        LocalDate start = LocalDate.ofInstant(p.getCreatedAt(), clock.getZone());
        long span = Math.max(1, ChronoUnit.DAYS.between(start, p.getJoiningDate().minusDays(1)));
        long elapsed = Math.max(0, ChronoUnit.DAYS.between(start, today));
        int expected = (int) Math.min(100, Math.round(100.0 * elapsed / span));
        return pct < expected;
    }

    private TimeToOnboard timeToOnboard(List<OnboardingPacket> packets, Map<UUID, List<OnboardingTask>> tasksByPacket, Instant now) {
        List<Double> days = packets.stream()
                .filter(p -> p.getStatus() == OnboardingPacketStatus.COMPLETED && p.getCompletedAt() != null
                        && p.getCompletedAt().isAfter(now.minus(Duration.ofDays(90))))
                .map(p -> Duration.between(p.getCreatedAt(), p.getCompletedAt()).toMinutes() / 1440.0)
                .sorted()
                .toList();
        if (days.isEmpty()) {
            return new TimeToOnboard(0, null, null, null);
        }
        int n = days.size();
        double median = n % 2 == 1 ? days.get(n / 2) : (days.get(n / 2 - 1) + days.get(n / 2)) / 2;
        return new TimeToOnboard(n, round(median), round(days.get(0)), round(days.get(n - 1)));
    }

    private List<Bottleneck> byCategory(List<OnboardingTask> activeTasks, List<OnboardingPacket> packets,
            Map<UUID, List<OnboardingTask>> tasksByPacket, LocalDate today) {
        // Average days to finish, over every finished task in the last 90 days (any packet).
        Instant since = clock.instant().minus(Duration.ofDays(90));
        Map<OnboardingCategory, List<Double>> finishDays = new HashMap<>();
        packets.forEach(p -> tasksByPacket.getOrDefault(p.getId(), List.of()).stream()
                .filter(t -> t.getStatus().finished() && t.getCompletedAt() != null && t.getCompletedAt().isAfter(since)
                        && t.getCreatedAt() != null)
                .forEach(t -> finishDays.computeIfAbsent(t.getCategory(), c -> new ArrayList<>())
                        .add(Duration.between(t.getCreatedAt(), t.getCompletedAt()).toMinutes() / 1440.0)));
        List<Bottleneck> result = new ArrayList<>();
        for (OnboardingCategory category : OnboardingCategory.values()) {
            List<OnboardingTask> open = activeTasks.stream()
                    .filter(t -> t.getCategory() == category && !t.getStatus().finished()).toList();
            List<Double> finishedDays = finishDays.getOrDefault(category, List.of());
            if (open.isEmpty() && finishedDays.isEmpty()) {
                continue;
            }
            Double average = finishedDays.isEmpty() ? null
                    : round(finishedDays.stream().mapToDouble(Double::doubleValue).average().orElse(0));
            result.add(new Bottleneck(category.name(), category.label(), open.size(),
                    (int) open.stream().filter(t -> overdue(t, today)).count(), average));
        }
        result.sort(Comparator.comparing(Bottleneck::overdueTasks).reversed()
                .thenComparing(Comparator.comparing(Bottleneck::openTasks).reversed()));
        return result;
    }

    private List<OwnerLoad> byOwner(List<OnboardingTask> activeTasks, LocalDate today) {
        Map<UUID, List<OnboardingTask>> open = activeTasks.stream()
                .filter(t -> !t.getStatus().finished() && t.getAssigneeId() != null)
                .collect(Collectors.groupingBy(OnboardingTask::getAssigneeId));
        Set<UUID> ids = open.keySet();
        Map<UUID, AppUser> users = new HashMap<>();
        if (!ids.isEmpty()) {
            userRepository.findAllById(ids).forEach(u -> users.put(u.getId(), u));
        }
        List<OwnerLoad> result = new java.util.ArrayList<>(open.entrySet().stream()
                .map(e -> {
                    AppUser u = users.get(e.getKey());
                    return new OwnerLoad(e.getKey(), u == null ? null : u.getName(), u == null ? null : u.getEmail(),
                            e.getValue().size(), (int) e.getValue().stream().filter(t -> overdue(t, today)).count());
                })
                .toList());
        // Tasks the new hires do themselves (ONB-11), as one row, so waiting on them is visible too.
        List<OnboardingTask> newHire = activeTasks.stream()
                .filter(t -> !t.getStatus().finished() && t.getDoneBy() == com.codewalnut.ats.domain.OnboardingDoer.NEW_HIRE)
                .toList();
        if (!newHire.isEmpty()) {
            result.add(new OwnerLoad(null, "New hires", null, newHire.size(),
                    (int) newHire.stream().filter(t -> overdue(t, today)).count()));
        }
        return result.stream()
                .sorted(Comparator.comparing(OwnerLoad::overdueTasks).reversed()
                        .thenComparing(Comparator.comparing(OwnerLoad::openTasks).reversed()))
                .toList();
    }

    private List<ClientProgress> byClient(List<OnboardingPacket> active, Map<UUID, List<OnboardingTask>> tasksByPacket, LocalDate today) {
        Map<String, List<OnboardingPacket>> byClient = active.stream()
                .collect(Collectors.groupingBy(p -> p.getClientName() == null ? "" : p.getClientName()));
        return byClient.entrySet().stream()
                .map(e -> {
                    List<OnboardingTask> tasks = e.getValue().stream()
                            .flatMap(p -> tasksByPacket.getOrDefault(p.getId(), List.of()).stream()).toList();
                    int done = (int) tasks.stream().filter(t -> t.getStatus().finished()).count();
                    return new ClientProgress(e.getKey().isEmpty() ? null : e.getKey(), e.getValue().size(),
                            percent(done, tasks.size()), (int) tasks.stream().filter(t -> overdue(t, today)).count());
                })
                .sorted(Comparator.comparing(ClientProgress::clientName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();
    }

    private static boolean overdue(OnboardingTask t, LocalDate today) {
        return !t.getStatus().finished() && t.getDueDate() != null && t.getDueDate().isBefore(today);
    }

    private static int percent(int part, int whole) {
        return whole == 0 ? 0 : (int) Math.floor(100.0 * part / whole);
    }

    private static Double round(double days) {
        return Math.round(days * 10) / 10.0;
    }

    private static String capitalise(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

}
