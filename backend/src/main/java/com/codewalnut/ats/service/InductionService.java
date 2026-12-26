package com.codewalnut.ats.service;

import com.codewalnut.ats.client.BuiltInOnboardingWorkAssistant;
import com.codewalnut.ats.client.CalendarClient;
import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.OnboardingWorkAssistant;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.InductionSession;
import com.codewalnut.ats.domain.OnboardingCategory;
import com.codewalnut.ats.domain.OnboardingDoer;
import com.codewalnut.ats.domain.OnboardingFile;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.domain.OnboardingTask;
import com.codewalnut.ats.domain.OnboardingTaskStatus;
import com.codewalnut.ats.dto.InductionDtos.AddInductionRequest;
import com.codewalnut.ats.dto.InductionDtos.AddSessionRequest;
import com.codewalnut.ats.dto.InductionDtos.Check;
import com.codewalnut.ats.dto.InductionDtos.EarlierRecording;
import com.codewalnut.ats.dto.InductionDtos.HireExercise;
import com.codewalnut.ats.dto.InductionDtos.HireInduction;
import com.codewalnut.ats.dto.InductionDtos.HireQuestion;
import com.codewalnut.ats.dto.InductionDtos.HireQuiz;
import com.codewalnut.ats.dto.InductionDtos.HireSession;
import com.codewalnut.ats.dto.InductionDtos.InductionView;
import com.codewalnut.ats.dto.InductionDtos.MyInduction;
import com.codewalnut.ats.dto.InductionDtos.MySession;
import com.codewalnut.ats.dto.InductionDtos.Question;
import com.codewalnut.ats.dto.InductionDtos.QuestionInput;
import com.codewalnut.ats.dto.InductionDtos.QuizDraft;
import com.codewalnut.ats.dto.InductionDtos.QuizResult;
import com.codewalnut.ats.dto.InductionDtos.Review;
import com.codewalnut.ats.dto.InductionDtos.ScheduleRequest;
import com.codewalnut.ats.dto.InductionDtos.SessionView;
import com.codewalnut.ats.dto.InductionDtos.SubmitExerciseRequest;
import com.codewalnut.ats.dto.InductionDtos.UpdateSessionRequest;
import com.codewalnut.ats.dto.OnboardingDtos.Person;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.InductionSessionRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.repository.OnboardingTaskRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * The Induction Program (ONB-29..33, ADR-0042). One task in a packet is the induction; its sessions are run by
 * trainers over Google Meet, with materials, the Fathom recording, a quiz and an exercise. The packet's mentor and a
 * session's trainer work on it alongside coordinators. The task is done when every session is done.
 */
@Service
@RequiredArgsConstructor
public class InductionService {

    public static final String STEP = "Induction program";
    public static final String TITLE = "Induction program";
    public static final List<String> DEFAULT_SESSIONS = List.of("Agentic engineering", "Great pull requests",
            "Tech stack training", "Client induction", "Domain training", "Project architecture");

    static final int MAX_SESSIONS = 20;
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final ObjectMapper JSON = new ObjectMapper();

    /** What a standard session covers and asks, when no earlier session of the same name exists to copy. */
    private record Default(String description, String exercise, String good) {}

    private static final Map<String, Default> DEFAULTS = withAliases(Map.of(
            "agentic engineering", new Default(
                    "How CodeWalnut builds software with coding agents: Claude Code, CLAUDE.md, plan mode, and "
                            + "reviewing and owning what the agent writes.",
                    "Use a coding agent to make a small change in the training repo, starting with a plan. Share the "
                            + "link to your branch or pull request and say in a few lines what you checked before "
                            + "accepting the agent's work.",
                    "Links to a branch or pull request\nMentions the plan or plan mode\nSays how the change was tested"),
            "great pull requests", new Default(
                    "Raising pull requests reviewers can merge quickly: small and focused, Conventional Commits, a "
                            + "clear description, tests, and answering review comments.",
                    "Raise a practice pull request on the training repo following the standards and share the link.",
                    "Links to a pull request\nThe description says why and what changed\nSays how it was tested"),
            "tech stack training", new Default(
                    "The project's stack at the depth needed for the first tickets: front end, back end, data, build "
                            + "and deployment.",
                    "Run the project locally and describe how one feature flows from the screen to the database.",
                    "Describes the front end part\nDescribes the back end part\nDescribes where the data is stored"),
            "client culture and stakeholders", new Default(
                    "How the client works (hours, ceremonies, rules) and who is who: sponsor, product owner, tech lead "
                            + "and the people to go to for what.",
                    "Write the client's stakeholder map: who decides, who you update and who you ask, with one line "
                            + "each.",
                    "Names who decides\nNames who to update\nNames who to ask for help"),
            "domain training", new Default(
                    "The client's business: the words they use, the main users and journeys, and why the product "
                            + "matters.",
                    "Explain the client's domain in your own words: the main users, one main journey and three terms "
                            + "you learned.",
                    "Names the main users\nDescribes a business journey\nExplains domain terms"),
            "architecture walkthrough", new Default(
                    "How the system is built: services, data, integrations and environments, traced end to end with "
                            + "the tech lead.",
                    "Trace one request end to end through the system and list the services and data stores it "
                            + "touches.",
                    "Names the services involved\nNames the data stores\nDescribes the request flow")));

    /** ONB-36 renamed two standard sessions; both names keep the standard content. */
    private static Map<String, Default> withAliases(Map<String, Default> defaults) {
        Map<String, Default> all = new HashMap<>(defaults);
        all.put("client induction", defaults.get("client culture and stakeholders"));
        all.put("project architecture", defaults.get("architecture walkthrough"));
        return Map.copyOf(all);
    }

    private final InductionSessionRepository sessionRepository;
    private final OnboardingPacketRepository packetRepository;
    private final OnboardingTaskRepository taskRepository;
    private final AppUserRepository userRepository;
    private final AccessPolicy accessPolicy;
    private final Members members;
    private final AuditService auditService;
    private final OnboardingApprovalService approvals;
    private final OnboardingFileService fileService;
    private final OnboardingTypeService typeService;
    private final OnboardingWorkAssistant assistant;
    private final CalendarClient calendarClient;
    private final InductionReminders reminders;
    private final com.codewalnut.ats.client.MailClient mailClient;

    // ------------------------------------------------------------------ creating

    /**
     * Gives an induction task its sessions (ONB-29), copying what an earlier session of the same name had (its
     * trainer, materials, quiz and exercise), from the same client first: each hire builds on the last.
     */
    public void seed(OnboardingPacket packet, OnboardingTask task, List<String> titles) {
        List<String> names = titles == null || titles.isEmpty() ? DEFAULT_SESSIONS : titles;
        seedSessions(packet, task, names.stream().map(t -> new TemplateSessions.Session(t, null, List.of())).toList());
    }

    /**
     * ONB-36: sessions from the template, each with what it covers and the materials every new hire gets. The rest
     * (trainer, quiz, exercise, earlier materials) comes from the last hire's same session, or the standard one.
     */
    public void seedSessions(OnboardingPacket packet, OnboardingTask task, List<TemplateSessions.Session> defs) {
        if (defs == null || defs.isEmpty()) {
            seed(packet, task, null);
            return;
        }
        Map<String, TemplateSessions.Session> byTitle = new HashMap<>();
        defs.forEach(d -> byTitle.putIfAbsent(d.title().strip().toLowerCase(Locale.ROOT), d));
        List<String> names = defs.stream().map(TemplateSessions.Session::title).toList();
        int position = sessionRepository.findByTaskIdOrderByPositionAsc(task.getId()).size();
        Set<UUID> eligible = null;
        List<InductionSession> created = new ArrayList<>();
        for (String raw : names.stream().filter(StringUtils::hasText).map(String::strip).distinct().limit(MAX_SESSIONS)
                .toList()) {
            String title = cut(raw, 200);
            InductionSession earlier = earlier(title, packet);
            InductionSession s = InductionSession.builder()
                    .packetId(packet.getId())
                    .taskId(task.getId())
                    .position(++position)
                    .title(title)
                    .build();
            Default d = DEFAULTS.get(title.toLowerCase(Locale.ROOT));
            if (earlier != null) {
                s.setDescription(earlier.getDescription());
                s.setDurationMinutes(earlier.getDurationMinutes());
                s.setMaterialsJson(earlier.getMaterialsJson());
                s.setQuizJson(earlier.getQuizJson());
                s.setPassMark(earlier.getPassMark());
                s.setExercisePrompt(earlier.getExercisePrompt());
                s.setExerciseGood(earlier.getExerciseGood());
                if (earlier.getTrainerId() != null) {
                    if (eligible == null) {
                        eligible = eligible();
                    }
                    if (eligible.contains(earlier.getTrainerId())) {
                        s.setTrainerId(earlier.getTrainerId());
                    }
                }
            } else {
                if (d != null) {
                    s.setDescription(d.description());
                    s.setExercisePrompt(d.exercise());
                    s.setExerciseGood(d.good());
                }
                List<OnboardingWorkAssistant.QuizQuestion> starter = BuiltInOnboardingWorkAssistant.starterQuiz(title);
                if (!starter.isEmpty()) {
                    s.setQuizJson(writeQuiz(starter.stream().map(q -> new Question(UUID.randomUUID(), q.question(),
                            q.options(), q.answer())).toList()));
                }
            }
            TemplateSessions.Session def = byTitle.get(title.toLowerCase(Locale.ROOT));
            if (def != null && StringUtils.hasText(def.description())) {
                s.setDescription(def.description());
            }
            if (def != null && def.files() != null && !def.files().isEmpty()) {
                List<OnboardingFiles.Ref> files = new ArrayList<>(def.files());
                OnboardingFiles.parse(s.getMaterialsJson()).stream()
                        .filter(f -> files.stream().noneMatch(x -> x.id().equals(f.id()))).forEach(files::add);
                s.setMaterialsJson(OnboardingFiles.write(files));
            }
            created.add(s);
        }
        sessionRepository.saveAll(created);
        plan(packet, sessionRepository.findByTaskIdOrderByPositionAsc(task.getId()));
        task.setSubtasksJson(null); // sessions take the place of a checklist
    }

    /** Adds the Induction Program to a packet that has none (ONB-29), before the self-study steps. */
    @Transactional
    public InductionView addTo(AppUser actor, UUID packetId, AddInductionRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = openPacket(packetId);
        List<OnboardingTask> tasks = taskRepository.findByPacketIdOrderByPositionAsc(packetId);
        if (tasks.stream().anyMatch(OnboardingTask::isInduction)) {
            throw new ConflictException("This packet already has an induction program");
        }
        int at = tasks.stream().filter(t -> "Agentic engineering".equalsIgnoreCase(t.getStep())
                        || "Day 1".equalsIgnoreCase(t.getStep()))
                .mapToInt(OnboardingTask::getPosition).min().orElse(tasks.size() + 1);
        tasks.stream().filter(t -> t.getPosition() >= at).forEach(t -> t.setPosition(t.getPosition() + 1));
        taskRepository.saveAll(tasks);
        OnboardingTask task = newInductionTask(packet, at);
        seed(packet, task, request == null ? null : request.sessions());
        taskRepository.saveAndFlush(task);
        auditService.record(actor, AuditAction.INDUCTION_UPDATED, "OnboardingPacket", packetId,
                Map.of("added", "induction"));
        return view(actor, packet, task);
    }

    /** An empty Induction program task at a position (the caller makes room). */
    public OnboardingTask newInductionTask(OnboardingPacket packet, int position) {
        return taskRepository.saveAndFlush(OnboardingTask.builder()
                .packetId(packet.getId())
                .position(position)
                .step(STEP)
                .title(TITLE)
                .description("Live sessions with CodeWalnut trainers before Day 1, each with materials, the "
                        + "recording, a quiz and an exercise.")
                .category(OnboardingCategory.TRAINING)
                .typeId(typeService.resolve(null, OnboardingCategory.TRAINING).getId())
                .induction(true)
                .doneBy(OnboardingDoer.STAFF)
                .dueDate(packet.getJoiningDate() == null ? null : packet.getJoiningDate().minusDays(1))
                .build());
    }

    /**
     * ONB-36: sessions planned for this hire. One with the same title as a session already there gives it its
     * description; others are added, and take the place of the standard session they replace.
     */
    public void addPlanned(OnboardingPacket packet, OnboardingTask task,
            List<com.codewalnut.ats.dto.OnboardingDtos.InductionSessionInput> planned) {
        List<InductionSession> existing = new ArrayList<>(sessionRepository.findByTaskIdOrderByPositionAsc(task.getId()));
        List<TemplateSessions.Session> toAdd = new ArrayList<>();
        Set<String> replaced = new HashSet<>();
        // New session title -> the title of the session it takes the place of.
        java.util.Map<String, String> takesPlaceOf = new java.util.HashMap<>();
        List<String> order = new ArrayList<>(existing.stream().map(s -> s.getTitle().toLowerCase(Locale.ROOT)).toList());
        for (var p : planned) {
            String title = cut(p.title().strip(), 200);
            InductionSession same = existing.stream().filter(s -> s.getTitle().equalsIgnoreCase(title)).findFirst()
                    .orElse(null);
            if (same != null) {
                if (StringUtils.hasText(p.description())) {
                    same.setDescription(cut(p.description().strip(), 4000));
                }
            } else {
                toAdd.add(new TemplateSessions.Session(title, blankToNull(p.description()), List.of()));
                if (StringUtils.hasText(p.replaces())) {
                    String old = p.replaces().strip().toLowerCase(Locale.ROOT);
                    replaced.add(old);
                    takesPlaceOf.put(title.toLowerCase(Locale.ROOT), old);
                }
            }
        }
        sessionRepository.saveAll(existing);
        List<InductionSession> gone = existing.stream()
                .filter(s -> replaced.contains(s.getTitle().toLowerCase(Locale.ROOT))).toList();
        sessionRepository.deleteAll(gone);
        sessionRepository.flush();
        if (!toAdd.isEmpty()) {
            seedSessions(packet, task, toAdd);
        }
        // A session that replaces another takes its place; the rest follow the existing ones.
        List<InductionSession> all = new ArrayList<>(sessionRepository.findByTaskIdOrderByPositionAsc(task.getId()));
        java.util.function.ToDoubleFunction<InductionSession> rank = s -> {
            String key = s.getTitle().toLowerCase(Locale.ROOT);
            int at = order.indexOf(key);
            if (at >= 0) {
                return at;
            }
            int place = order.indexOf(takesPlaceOf.getOrDefault(key, ""));
            return place >= 0 ? place + 0.5 : order.size() + s.getPosition() / 1000.0;
        };
        all.sort(java.util.Comparator.comparingDouble(rank));
        // Planned dates follow the new order, so the schedule still reads day by day.
        List<java.time.LocalDate> dates = all.stream().map(InductionSession::getPlannedDate)
                .filter(java.util.Objects::nonNull).sorted().toList();
        boolean allDated = dates.size() == all.size();
        int n = 0;
        for (InductionSession s : all) {
            if (allDated && s.getStartsAt() == null) {
                s.setPlannedDate(dates.get(n));
            }
            s.setPosition(++n);
        }
        sessionRepository.saveAll(all);
        taskRepository.saveAndFlush(task);
    }

    /** Spreads sessions without a time over the working days before joining, one a day, ending the day before. */
    void plan(OnboardingPacket packet, List<InductionSession> sessions) {
        List<InductionSession> open = sessions.stream()
                .filter(s -> InductionSession.PLANNED.equals(s.getStatus())).toList();
        if (packet.getJoiningDate() == null || open.isEmpty()) {
            return;
        }
        List<LocalDate> days = new ArrayList<>();
        LocalDate day = packet.getJoiningDate().minusDays(1);
        LocalDate today = LocalDate.now(INDIA);
        while (days.size() < open.size() && !day.isBefore(today)) {
            if (day.getDayOfWeek() != DayOfWeek.SATURDAY && day.getDayOfWeek() != DayOfWeek.SUNDAY) {
                days.add(0, day);
            }
            day = day.minusDays(1);
        }
        while (days.size() < open.size()) { // joining too soon: the rest share the last day
            days.add(days.isEmpty() ? packet.getJoiningDate() : days.get(days.size() - 1));
        }
        for (int i = 0; i < open.size(); i++) {
            open.get(i).setPlannedDate(days.get(i));
        }
        sessionRepository.saveAll(open);
    }

    /** The joining date moved: sessions without a time are spread again (ONB-29). */
    public void joiningMoved(OnboardingPacket packet) {
        plan(packet, sessionRepository.findByPacketIdOrderByPositionAsc(packet.getId()));
    }

    // ------------------------------------------------------------------ staff: reading

    @Transactional(readOnly = true)
    public InductionView induction(AppUser actor, UUID packetId) {
        OnboardingPacket packet = packetRepository.findById(packetId)
                .orElseThrow(() -> new NotFoundException("Onboarding packet not found"));
        OnboardingTask task = inductionTask(packetId);
        requireSee(actor, packet, sessionRepository.findByPacketIdOrderByPositionAsc(packetId));
        return view(actor, packet, task);
    }

    /** Sessions the signed-in person trains, and new hires they mentor (ONB-33). */
    @Transactional(readOnly = true)
    public List<MyInduction> mine(AppUser actor) {
        if (!accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS)
                && !accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)) {
            return List.of();
        }
        Set<UUID> packetIds = new LinkedHashSet<>();
        Set<UUID> mentoring = new HashSet<>();
        packetRepository.findByMentorIdAndStatusNot(actor.getId(), OnboardingPacketStatus.CANCELLED)
                .forEach(p -> {
                    packetIds.add(p.getId());
                    mentoring.add(p.getId());
                });
        sessionRepository.findByTrainerId(actor.getId()).forEach(s -> packetIds.add(s.getPacketId()));
        if (packetIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<InductionSession>> byPacket = sessionRepository.findByPacketIdIn(packetIds).stream()
                .collect(Collectors.groupingBy(InductionSession::getPacketId));
        List<MyInduction> result = new ArrayList<>();
        for (OnboardingPacket p : packetRepository.findAllById(packetIds)) {
            if (p.getStatus() == OnboardingPacketStatus.CANCELLED) {
                continue;
            }
            List<InductionSession> all = byPacket.getOrDefault(p.getId(), List.of()).stream()
                    .sorted(java.util.Comparator.comparingInt(InductionSession::getPosition)).toList();
            boolean mentor = mentoring.contains(p.getId());
            List<MySession> lines = all.stream()
                    .filter(s -> mentor || actor.getId().equals(s.getTrainerId()))
                    .map(s -> new MySession(s.getId(), s.getTitle(), s.getStatus(), statusLabel(s), s.getStartsAt(),
                            s.getPlannedDate(), s.getMeetLink(), InductionSession.SUBMITTED.equals(s.getExerciseStatus()),
                            s.done()))
                    .toList();
            if (lines.isEmpty() && !mentor) {
                continue;
            }
            result.add(new MyInduction(p.getId(), p.getNewHireName(), p.getClientName(), p.getJoiningDate(), mentor,
                    (int) all.stream().filter(InductionSession::done).count(), all.size(), lines));
        }
        result.sort(java.util.Comparator.comparing(MyInduction::joiningDate,
                java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));
        return result;
    }

    // ------------------------------------------------------------------ staff: changing

    @Transactional
    public InductionView setMentor(AppUser actor, UUID packetId, UUID mentorId) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = openPacket(packetId);
        requireMentor(mentorId);
        packet.setMentorId(mentorId);
        packetRepository.saveAndFlush(packet);
        auditService.record(actor, AuditAction.INDUCTION_UPDATED, "OnboardingPacket", packetId,
                Map.of("mentor", mentorId == null ? "none" : mentorId.toString()));
        return view(actor, packet, inductionTask(packetId));
    }

    @Transactional
    public InductionView addSession(AppUser actor, UUID packetId, AddSessionRequest request) {
        OnboardingPacket packet = openPacket(packetId);
        OnboardingTask task = inductionTask(packetId);
        requirePlan(actor, packet);
        List<InductionSession> sessions = sessionRepository.findByTaskIdOrderByPositionAsc(task.getId());
        if (sessions.size() >= MAX_SESSIONS) {
            throw new IllegalArgumentException("title: an induction can have up to " + MAX_SESSIONS + " sessions");
        }
        seed(packet, task, List.of(request.title()));
        List<InductionSession> now = sessionRepository.findByTaskIdOrderByPositionAsc(task.getId());
        InductionSession added = now.get(now.size() - 1);
        if (StringUtils.hasText(request.description())) {
            added.setDescription(request.description().strip());
            sessionRepository.save(added);
        }
        settle(packet, task, actor);
        audit(actor, added, "added");
        return view(actor, packet, task);
    }

    @Transactional
    public InductionView removeSession(AppUser actor, UUID packetId, UUID sessionId) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession session = findSession(packetId, sessionId);
        requirePlan(actor, packet);
        if (session.getCalendarEventId() != null) {
            calendarClient.cancel(session.getCalendarEventId());
        }
        sessionRepository.delete(session);
        sessionRepository.flush();
        OnboardingTask task = inductionTask(packetId);
        List<InductionSession> rest = sessionRepository.findByTaskIdOrderByPositionAsc(task.getId());
        for (int i = 0; i < rest.size(); i++) {
            rest.get(i).setPosition(i + 1);
        }
        sessionRepository.saveAll(rest);
        settle(packet, task, actor);
        audit(actor, session, "removed");
        return view(actor, packet, task);
    }

    @Transactional
    public SessionView updateSession(AppUser actor, UUID packetId, UUID sessionId, UpdateSessionRequest r) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        requireEdit(actor, packet, s);
        List<String> changed = new ArrayList<>();
        if (r.title() != null) {
            if (!StringUtils.hasText(r.title())) {
                throw new IllegalArgumentException("title: give the session a name");
            }
            s.setTitle(r.title().strip());
            changed.add("title");
        }
        if (r.description() != null) {
            s.setDescription(blankToNull(r.description()));
            changed.add("description");
        }
        if (Boolean.TRUE.equals(r.clearTrainer())) {
            s.setTrainerId(null);
            changed.add("trainer");
        } else if (r.trainerId() != null) {
            if (!eligible().contains(r.trainerId())) {
                throw new IllegalArgumentException(
                        "trainerId: the trainer must be active staff of your company who can work onboarding tasks");
            }
            s.setTrainerId(r.trainerId());
            changed.add("trainer");
        }
        if (r.plannedDate() != null) {
            s.setPlannedDate(r.plannedDate());
            changed.add("plannedDate");
        }
        if (r.durationMinutes() != null) {
            s.setDurationMinutes(r.durationMinutes());
            changed.add("duration");
        }
        if (r.recordingUrl() != null) {
            String url = blankToNull(r.recordingUrl());
            if (url != null && !url.matches("(?i)^https://\\S+$")) {
                throw new IllegalArgumentException("recordingUrl: paste the recording's https:// share link");
            }
            s.setRecordingUrl(url);
            changed.add("recording");
        }
        if (r.transcript() != null) {
            String transcript = blankToNull(r.transcript());
            s.setTranscript(transcript);
            s.setRecordingSummary(transcript == null ? null : summarise(s.getTitle(), transcript));
            changed.add("transcript");
        }
        if (r.quiz() != null) {
            s.setQuizJson(r.quiz().isEmpty() ? null : writeQuiz(questions(r.quiz())));
            changed.add("quiz");
        }
        if (r.passMark() != null) {
            s.setPassMark(r.passMark());
            changed.add("passMark");
        }
        if (r.exercisePrompt() != null) {
            s.setExercisePrompt(blankToNull(r.exercisePrompt()));
            if (s.getExercisePrompt() == null) {
                clearExercise(s);
            }
            changed.add("exercise");
        }
        if (r.exerciseGood() != null) {
            s.setExerciseGood(blankToNull(r.exerciseGood()));
            changed.add("exerciseGood");
        }
        if (r.guestIds() != null) {
            Set<UUID> guests = new LinkedHashSet<>(r.guestIds());
            // Someone already on the list may stay after losing access; schedule() leaves inactive people out.
            Set<UUID> added = new HashSet<>(guests);
            added.removeAll(guestIds(s));
            if (!added.isEmpty() && !eligible().containsAll(added)) {
                throw new IllegalArgumentException(
                        "guestIds: guests must be active staff of your company who can work onboarding tasks");
            }
            s.setGuestIds(guests.isEmpty() ? null
                    : guests.stream().map(UUID::toString).collect(Collectors.joining(",")));
            changed.add("guests");
        }
        sessionRepository.saveAndFlush(s);
        settle(packet, inductionTask(packetId), actor);
        audit(actor, s, String.join(",", changed));
        return sessionView(s, people(List.of(s)), packet, actor, earlier(List.of(s), packet));
    }

    /**
     * ONB-45: an invite always reaches the new hire and whoever runs the session (the trainer, or the mentor when
     * there is no trainer). Says what is missing, or null when it can go.
     */
    private static String inviteProblem(OnboardingPacket packet, InductionSession s) {
        if (!StringUtils.hasText(packet.portalEmail())) {
            return "Add " + packet.getNewHireName() + "'s email to the packet first: the Meet invite goes to them";
        }
        if (s.getTrainerId() == null && packet.getMentorId() == null) {
            return "Choose who runs \"" + s.getTitle() + "\" first: the Meet invite goes to them too";
        }
        return null;
    }

    /** Sends (or moves) the Google Meet invite from the scheduler's Google account (ONB-30). */
    @Transactional
    public SessionView schedule(AppUser actor, UUID packetId, UUID sessionId, ScheduleRequest request) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        requireEdit(actor, packet, s);
        String problem = inviteProblem(packet, s);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        int minutes = request.durationMinutes() != null ? request.durationMinutes() : s.getDurationMinutes();
        Instant start = request.startsAt().atZone(INDIA).toInstant();
        Instant end = start.plus(Duration.ofMinutes(minutes));
        Map<UUID, AppUser> people = people(List.of(s));
        AppUser trainer = people.get(s.getTrainerId());
        AppUser mentor = packet.getMentorId() == null ? null : userRepository.findById(packet.getMentorId()).orElse(null);
        Set<String> attendees = new LinkedHashSet<>();
        if (StringUtils.hasText(packet.portalEmail())) {
            attendees.add(packet.portalEmail());
        }
        if (trainer != null) {
            attendees.add(trainer.getEmail());
        }
        if (mentor != null) {
            attendees.add(mentor.getEmail());
        }
        for (UUID id : guestIds(s)) {
            AppUser guest = people.get(id);
            if (guest != null && guest.isActive()) {
                attendees.add(guest.getEmail());
            }
        }
        String title = "Induction: " + s.getTitle() + " – " + packet.getNewHireName();
        String description = (s.getDescription() == null ? "" : s.getDescription() + "\n\n")
                + "Materials, the recording and the quiz are in the onboarding portal.";
        CalendarClient.Invite invite = new CalendarClient.Invite(title, description, start, end, INDIA.getId(),
                new ArrayList<>(attendees));
        CalendarClient.Event event = s.getCalendarEventId() == null
                ? calendarClient.create(invite)
                : calendarClient.update(s.getCalendarEventId(), invite);
        if (!start.equals(s.getStartsAt())) {
            s.setReminderDayAt(null);
            s.setReminderHourAt(null);
        }
        s.setStartsAt(start);
        s.setDurationMinutes(minutes);
        s.setPlannedDate(request.startsAt().toLocalDate());
        s.setCalendarEventId(event.id());
        s.setMeetLink(event.meetLink());
        s.setCalendarLink(event.htmlLink());
        s.setScheduledBy(actor.getEmail());
        if (!InductionSession.HELD.equals(s.getStatus())) {
            s.setStatus(InductionSession.SCHEDULED);
        }
        sessionRepository.saveAndFlush(s);
        settle(packet, inductionTask(packetId), actor);
        auditService.record(actor, AuditAction.INDUCTION_SESSION_SCHEDULED, "InductionSession", s.getId(),
                Map.of("packetId", packetId.toString(), "attendees", attendees.size()));
        return sessionView(s, people, packet, actor, earlier(List.of(s), packet));
    }

    @Transactional
    public SessionView unschedule(AppUser actor, UUID packetId, UUID sessionId) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        requireEdit(actor, packet, s);
        if (s.getCalendarEventId() != null) {
            calendarClient.cancel(s.getCalendarEventId());
        }
        s.setCalendarEventId(null);
        s.setMeetLink(null);
        s.setCalendarLink(null);
        s.setStartsAt(null);
        s.setScheduledBy(null);
        s.setReminderDayAt(null);
        s.setReminderHourAt(null);
        if (InductionSession.SCHEDULED.equals(s.getStatus())) {
            s.setStatus(InductionSession.PLANNED);
        }
        sessionRepository.saveAndFlush(s);
        audit(actor, s, "unscheduled");
        return sessionView(s, people(List.of(s)), packet, actor, earlier(List.of(s), packet));
    }

    /** Marks the session as held (or not): it took place, live or from an earlier recording. */
    @Transactional
    public SessionView held(AppUser actor, UUID packetId, UUID sessionId, boolean held) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        requireEdit(actor, packet, s);
        if (held) {
            s.setStatus(InductionSession.HELD);
            s.setHeldAt(s.getHeldAt() != null ? s.getHeldAt() : Instant.now());
        } else {
            s.setStatus(s.getStartsAt() != null ? InductionSession.SCHEDULED : InductionSession.PLANNED);
            s.setHeldAt(null);
        }
        sessionRepository.saveAndFlush(s);
        settle(packet, inductionTask(packetId), actor);
        audit(actor, s, held ? "held" : "not held");
        return sessionView(s, people(List.of(s)), packet, actor, earlier(List.of(s), packet));
    }

    @Transactional
    public SessionView addMaterials(AppUser actor, UUID packetId, UUID sessionId, List<UUID> fileIds) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        requireEdit(actor, packet, s);
        List<OnboardingFiles.Ref> files = OnboardingFiles.parse(s.getMaterialsJson());
        for (OnboardingFiles.Ref ref : fileService.refs(fileIds, OnboardingFiles.Kind.REFERENCE, actor, files)) {
            if (files.stream().noneMatch(f -> f.id().equals(ref.id()))) {
                files.add(ref);
            }
        }
        s.setMaterialsJson(OnboardingFiles.write(files));
        sessionRepository.saveAndFlush(s);
        audit(actor, s, "materials");
        return sessionView(s, people(List.of(s)), packet, actor, earlier(List.of(s), packet));
    }

    @Transactional
    public SessionView removeMaterial(AppUser actor, UUID packetId, UUID sessionId, UUID fileId) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        requireEdit(actor, packet, s);
        List<OnboardingFiles.Ref> files = OnboardingFiles.parse(s.getMaterialsJson());
        if (!files.removeIf(f -> f.id().equals(fileId))) {
            throw new NotFoundException("File not found");
        }
        s.setMaterialsJson(OnboardingFiles.write(files));
        sessionRepository.saveAndFlush(s);
        audit(actor, s, "materials");
        return sessionView(s, people(List.of(s)), packet, actor, earlier(List.of(s), packet));
    }

    @Transactional(readOnly = true)
    public OnboardingFile material(AppUser actor, UUID packetId, UUID sessionId, UUID fileId) {
        OnboardingPacket packet = packetRepository.findById(packetId)
                .orElseThrow(() -> new NotFoundException("Onboarding packet not found"));
        InductionSession s = findSession(packetId, sessionId);
        requireSee(actor, packet, sessionRepository.findByPacketIdOrderByPositionAsc(packetId));
        if (!OnboardingFiles.contains(s.getMaterialsJson(), fileId)) {
            throw new NotFoundException("File not found");
        }
        return fileService.load(fileId);
    }

    /** A quiz drafted by the AI from what the session covers (ONB-31); nothing is saved until the trainer saves. */
    @Transactional(readOnly = true)
    public QuizDraft draftQuiz(AppUser actor, UUID packetId, UUID sessionId) {
        OnboardingPacket packet = packetRepository.findById(packetId)
                .orElseThrow(() -> new NotFoundException("Onboarding packet not found"));
        InductionSession s = findSession(packetId, sessionId);
        requireEdit(actor, packet, s);
        StringBuilder source = new StringBuilder();
        append(source, "What the session covers", s.getDescription());
        append(source, "Summary of the recording", s.getRecordingSummary());
        append(source, "Transcript", s.getTranscript() == null ? null : cut(s.getTranscript(), 40_000));
        append(source, "Materials", OnboardingFiles.parse(s.getMaterialsJson()).stream()
                .map(OnboardingFiles.Ref::name).collect(Collectors.joining(", ")));
        append(source, "Client", packet.getClientName());
        List<OnboardingWorkAssistant.QuizQuestion> questions;
        boolean ai = assistant.usesAi();
        try {
            questions = assistant.quiz(s.getTitle(), source.toString());
        } catch (CalendarException e) {
            questions = new BuiltInOnboardingWorkAssistant().quiz(s.getTitle(), source.toString());
            ai = false;
        }
        return new QuizDraft(questions.stream()
                .map(q -> new Question(UUID.randomUUID(), q.question(), q.options(), q.answer())).toList(), ai);
    }

    /** The trainer's (or mentor's) decision on an exercise, after the AI's first review (ONB-32). */
    @Transactional
    public SessionView review(AppUser actor, UUID packetId, UUID sessionId, boolean accept, String comment) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        requireEdit(actor, packet, s);
        if (!InductionSession.SUBMITTED.equals(s.getExerciseStatus())
                && !InductionSession.ACCEPTED.equals(s.getExerciseStatus())) {
            throw new ConflictException("There is no exercise to review yet");
        }
        if (!accept && !StringUtils.hasText(comment)) {
            throw new IllegalArgumentException("comment: say what to change");
        }
        s.setExerciseStatus(accept ? InductionSession.ACCEPTED : InductionSession.SENT_BACK);
        s.setExerciseReviewedById(actor.getId());
        s.setExerciseReviewedAt(Instant.now());
        s.setExerciseComment(blankToNull(comment));
        sessionRepository.saveAndFlush(s);
        settle(packet, inductionTask(packetId), actor);
        auditService.record(actor, AuditAction.INDUCTION_EXERCISE_REVIEWED, "InductionSession", s.getId(),
                Map.of("packetId", packetId.toString(), "accepted", accept));
        return sessionView(s, people(List.of(s)), packet, actor, earlier(List.of(s), packet));
    }

    // ------------------------------------------------------------------ the new hire (portal)

    /** The new hire's induction: sessions with times, Meet links, materials, recordings, quizzes, exercises. */
    public HireInduction forHire(OnboardingPacket packet) {
        List<InductionSession> sessions = sessionRepository.findByPacketIdOrderByPositionAsc(packet.getId());
        if (sessions.isEmpty()) {
            return null;
        }
        Map<UUID, AppUser> people = people(sessions);
        AppUser mentor = packet.getMentorId() == null ? null : userRepository.findById(packet.getMentorId()).orElse(null);
        Map<UUID, List<EarlierRecording>> earlier = earlier(sessions, packet);
        return new HireInduction(mentor == null ? null : name(mentor), mentor == null ? null : mentor.getEmail(),
                sessions.stream().map(s -> hireSession(s, people, earlier)).toList(),
                (int) sessions.stream().filter(InductionSession::done).count(), sessions.size());
    }

    /** The session, if it belongs to this packet. */
    public InductionSession hireSessionOf(OnboardingPacket packet, UUID sessionId) {
        return sessionRepository.findById(sessionId).filter(s -> s.getPacketId().equals(packet.getId()))
                .orElseThrow(() -> new NotFoundException("Session not found"));
    }

    public HireSession hireView(OnboardingPacket packet, InductionSession s) {
        return hireSession(s, people(List.of(s)), earlier(List.of(s), packet));
    }

    /** Marks the new hire's answers; they may retry until they pass (ONB-31). */
    public QuizResult takeQuiz(String email, OnboardingPacket packet, InductionSession s, List<Integer> answers) {
        List<Question> quiz = readQuiz(s.getQuizJson());
        if (quiz.isEmpty()) {
            throw new ConflictException("This session has no quiz");
        }
        if (answers.size() != quiz.size() || answers.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("answers: answer every question");
        }
        List<UUID> wrong = new ArrayList<>();
        for (int i = 0; i < quiz.size(); i++) {
            if (!quiz.get(i).answer().equals(answers.get(i))) {
                wrong.add(quiz.get(i).id());
            }
        }
        int score = Math.round(100f * (quiz.size() - wrong.size()) / quiz.size());
        boolean passed = score >= s.getPassMark();
        s.setQuizAttempts(s.getQuizAttempts() + 1);
        s.setQuizScore(score);
        if (passed && s.getQuizPassedAt() == null) {
            s.setQuizPassedAt(Instant.now());
        }
        sessionRepository.saveAndFlush(s);
        settle(packet, taskRepository.findById(s.getTaskId()).orElseThrow(), null);
        auditService.recordAnonymous(email, AuditAction.INDUCTION_QUIZ_TAKEN, Map.of(
                "packetId", packet.getId().toString(), "sessionId", s.getId().toString(), "score", score,
                "passed", passed));
        return new QuizResult(score, passed, s.getPassMark(), wrong, hireView(packet, s));
    }

    /** Takes the new hire's exercise; the AI reviews it first, then the trainer accepts or sends it back (ONB-32). */
    public HireSession submitExercise(String email, OnboardingPacket packet, InductionSession s,
            SubmitExerciseRequest request) {
        if (!s.hasExercise()) {
            throw new ConflictException("This session has no exercise");
        }
        if (InductionSession.ACCEPTED.equals(s.getExerciseStatus())) {
            throw new ConflictException("Your exercise was already accepted");
        }
        String answer = blankToNull(request.answer());
        String link = blankToNull(request.link());
        if (answer == null && link == null) {
            throw new IllegalArgumentException("answer: write your answer or paste a link");
        }
        if (link != null && !link.matches("(?i)^https://\\S+$")) {
            throw new IllegalArgumentException("link: paste an https:// link");
        }
        s.setExerciseAnswer(answer);
        s.setExerciseLink(link);
        s.setExerciseSubmittedAt(Instant.now());
        s.setExerciseStatus(InductionSession.SUBMITTED);
        List<String> good = OnboardingChecks.lines(s.getExerciseGood());
        if (!good.isEmpty()) {
            String evidence = (answer == null ? "" : answer) + (link == null ? "" : "\nLink: " + link);
            OnboardingWorkAssistant.CheckResult result;
            boolean ai = assistant.usesAi();
            try {
                result = assistant.check(s.getTitle(), s.getExercisePrompt(), good,
                        new OnboardingWorkAssistant.Evidence(evidence, List.of(), List.of()));
            } catch (CalendarException e) {
                result = new BuiltInOnboardingWorkAssistant().check(s.getTitle(), s.getExercisePrompt(), good,
                        new OnboardingWorkAssistant.Evidence(evidence, List.of(), List.of()));
                ai = false;
            }
            s.setExerciseCheckJson(OnboardingChecks.write(new OnboardingChecks.Result(result.checks().stream()
                    .map(c -> new OnboardingChecks.Check(c.check(), c.passed(), c.reason())).toList(),
                    result.verdict(), ai, Instant.now())));
        }
        sessionRepository.saveAndFlush(s);
        settle(packet, taskRepository.findById(s.getTaskId()).orElseThrow(), null);
        auditService.recordAnonymous(email, AuditAction.INDUCTION_EXERCISE_SUBMITTED, Map.of(
                "packetId", packet.getId().toString(), "sessionId", s.getId().toString()));
        return hireView(packet, s);
    }

    public OnboardingFile hireMaterial(InductionSession s, UUID fileId) {
        if (!OnboardingFiles.contains(s.getMaterialsJson(), fileId)) {
            throw new NotFoundException("File not found");
        }
        return fileService.load(fileId);
    }

    // ------------------------------------------------------------------ dashboard

    /** The sessions of these packets, by packet (ONB-33's dashboard figures). */
    public Map<UUID, List<InductionSession>> sessionsOf(Collection<UUID> packetIds) {
        if (packetIds.isEmpty()) {
            return Map.of();
        }
        return sessionRepository.findByPacketIdIn(packetIds).stream()
                .collect(Collectors.groupingBy(InductionSession::getPacketId));
    }

    // ------------------------------------------------------------------ the task

    /** The induction task follows its sessions: done when all are done, in progress once one has started. */
    void settle(OnboardingPacket packet, OnboardingTask task, AppUser actor) {
        List<InductionSession> sessions = sessionRepository.findByTaskIdOrderByPositionAsc(task.getId());
        boolean allDone = !sessions.isEmpty() && sessions.stream().allMatch(InductionSession::done);
        boolean started = sessions.stream().anyMatch(s -> !InductionSession.PLANNED.equals(s.getStatus())
                || s.getQuizAttempts() > 0 || s.getExerciseStatus() != null);
        OnboardingTaskStatus status = task.getStatus();
        boolean finished = status.finished() || status == OnboardingTaskStatus.WAITING_APPROVAL;
        if (allDone && !finished) {
            approvals.submit(task, packet, actor);
        } else if (!allDone && status == OnboardingTaskStatus.DONE) {
            approvals.reopen(task, OnboardingTaskStatus.IN_PROGRESS);
        } else if (!allDone && status == OnboardingTaskStatus.TODO && started) {
            task.setStatus(OnboardingTaskStatus.IN_PROGRESS);
        } else {
            return;
        }
        taskRepository.saveAndFlush(task);
        approvals.refreshPacketStatus(packet);
    }

    // ------------------------------------------------------------------ views

    private InductionView view(AppUser actor, OnboardingPacket packet, OnboardingTask task) {
        List<InductionSession> sessions = sessionRepository.findByTaskIdOrderByPositionAsc(task.getId());
        Map<UUID, AppUser> people = people(sessions);
        if (packet.getMentorId() != null) {
            userRepository.findById(packet.getMentorId()).ifPresent(u -> people.put(u.getId(), u));
        }
        Map<UUID, List<EarlierRecording>> earlier = earlier(sessions, packet);
        int done = (int) sessions.stream().filter(InductionSession::done).count();
        boolean manager = accessPolicy.has(actor, Capability.MANAGE_ONBOARDING);
        // The address the invite goes to: the company email once there is one (ONB-37, ONB-45).
        return new InductionView(packet.getId(), task.getId(), packet.getNewHireName(), packet.portalEmail(),
                packet.getClientName(), packet.getJoiningDate(), person(people.get(packet.getMentorId())),
                sessions.stream().map(s -> sessionView(s, people, packet, actor, earlier)).toList(), done,
                sessions.size(), sessions.isEmpty() ? 0 : Math.round(100f * done / sessions.size()),
                manager || actor.getId().equals(packet.getMentorId()), manager, assistant.usesAi(), null);
    }

    private SessionView sessionView(InductionSession s, Map<UUID, AppUser> people, OnboardingPacket packet,
            AppUser viewer, Map<UUID, List<EarlierRecording>> earlier) {
        OnboardingChecks.Result check = OnboardingChecks.parse(s.getExerciseCheckJson());
        return new SessionView(s.getId(), s.getPosition(), s.getTitle(), s.getDescription(),
                person(people.get(s.getTrainerId())), s.getPlannedDate(), s.getDurationMinutes(), s.getStatus(),
                statusLabel(s), s.getStartsAt(), s.getMeetLink(), s.getCalendarLink(), s.getScheduledBy(),
                s.getHeldAt(), OnboardingFileService.views(s.getMaterialsJson()), s.getRecordingUrl(),
                StringUtils.hasText(s.getTranscript()), s.getRecordingSummary(),
                earlier.getOrDefault(s.getId(), List.of()), readQuiz(s.getQuizJson()), s.getPassMark(),
                s.getQuizScore(), s.getQuizAttempts(), s.getQuizPassedAt(), s.getExercisePrompt(),
                s.getExerciseGood(), s.getExerciseStatus(), s.getExerciseAnswer(), s.getExerciseLink(),
                s.getExerciseSubmittedAt(), check == null ? null : new Review(check.checks().stream()
                        .map(c -> new Check(c.check(), c.passed(), c.reason())).toList(), check.verdict(), check.ai()),
                person(people.get(s.getExerciseReviewedById())), s.getExerciseReviewedAt(), s.getExerciseComment(),
                s.done(), canEdit(viewer, packet, s),
                canEdit(viewer, packet, s) ? reminders.view(s, packet, people.get(s.getRemindedById())) : null,
                proposal(s, viewer),
                guestIds(s).stream().map(people::get).filter(Objects::nonNull).map(InductionService::person).toList());
    }

    /** ONB-47: the colleagues also invited to this session's Meet, in the order they were added. */
    private static Set<UUID> guestIds(InductionSession s) {
        Set<UUID> ids = new LinkedHashSet<>();
        if (StringUtils.hasText(s.getGuestIds())) {
            for (String id : s.getGuestIds().split(",")) {
                ids.add(UUID.fromString(id));
            }
        }
        return ids;
    }

    // ------------------------------------------------------------------ ONB-39: HR proposes, the trainer picks

    private static final java.time.format.DateTimeFormatter SLOT =
            java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", java.util.Locale.ENGLISH);

    private com.codewalnut.ats.dto.InductionDtos.Proposal proposal(InductionSession s, AppUser viewer) {
        List<java.time.LocalDateTime> slots = slots(s);
        boolean coordinator = viewer != null && accessPolicy.has(viewer, Capability.MANAGE_ONBOARDING);
        boolean trainer = viewer != null && viewer.getId().equals(s.getTrainerId());
        if (slots.isEmpty() && s.getAcceptedSlot() == null && !coordinator) {
            return null;
        }
        return new com.codewalnut.ats.dto.InductionDtos.Proposal(slots, s.getProposedBy(), s.getProposedAt(), s.getAcceptedSlot(),
                s.getProposalReply(), waitingForInvite(s), coordinator, trainer || (coordinator && s.getTrainerId() == null));
    }

    private static boolean waitingForInvite(InductionSession s) {
        return s.getAcceptedSlot() != null && (s.getCalendarEventId() == null
                || !s.getAcceptedSlot().atZone(INDIA).toInstant().equals(s.getStartsAt()));
    }

    private List<java.time.LocalDateTime> slots(InductionSession s) {
        if (!StringUtils.hasText(s.getProposedSlots())) {
            return List.of();
        }
        List<java.time.LocalDateTime> out = new ArrayList<>();
        for (String v : s.getProposedSlots().split(",")) {
            if (!v.isBlank()) {
                out.add(java.time.LocalDateTime.parse(v.strip()));
            }
        }
        return out;
    }

    /**
     * HR proposes up to three times; the trainer is emailed (from HR's Gmail) a link to pick one. Proposing again
     * replaces the earlier times and clears an earlier answer.
     */
    @Transactional
    public com.codewalnut.ats.dto.InductionDtos.PlanResult propose(AppUser actor, UUID packetId, UUID sessionId,
            com.codewalnut.ats.dto.InductionDtos.ProposeRequest request, String baseUrl) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        if (s.getTrainerId() == null) {
            throw new IllegalArgumentException("Choose who runs this session first");
        }
        java.time.LocalDateTime now = java.time.LocalDateTime.now(INDIA);
        List<java.time.LocalDateTime> slots = request.slots().stream().distinct().sorted().toList();
        if (slots.stream().anyMatch(t -> t.isBefore(now))) {
            throw new IllegalArgumentException("slots: pick times in the future");
        }
        s.setProposedSlots(String.join(",", slots.stream().map(java.time.LocalDateTime::toString).toList()));
        s.setProposedBy(actor.getEmail());
        s.setProposedAt(Instant.now());
        s.setAcceptedSlot(null);
        s.setProposalReply(null);
        if (request.durationMinutes() != null) {
            s.setDurationMinutes(request.durationMinutes());
        }
        sessionRepository.saveAndFlush(s);
        audit(actor, s, "proposed " + slots.size() + " times");
        AppUser trainer = userRepository.findById(s.getTrainerId()).orElse(null);
        String message;
        if (trainer == null || trainer.getEmail().equalsIgnoreCase(actor.getEmail())) {
            message = "Times proposed.";
        } else {
            StringBuilder b = new StringBuilder("Hi ").append(firstName(trainer)).append(",\n\n")
                    .append(name(actor)).append(" would like you to run the induction session \"").append(s.getTitle())
                    .append("\" (").append(s.getDurationMinutes()).append(" minutes) for ").append(packet.getNewHireName());
            if (packet.getJoiningDate() != null) {
                b.append(", who joins on ").append(packet.getJoiningDate().format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.ENGLISH)));
            }
            b.append(". Which time works for you (India time)?\n\n");
            slots.forEach(t -> b.append("  • ").append(SLOT.format(t)).append('\n'));
            b.append("\nPick one, or tell us none work: ").append(baseUrl).append("onboarding/induction/").append(packetId)
                    .append("\n\nOnce you pick, the Google Meet invite goes to you, ").append(packet.getNewHireName())
                    .append(" and the mentor. You can also add your materials there.\n\nThanks,\n").append(name(actor));
            message = mail(new com.codewalnut.ats.client.MailClient.Email(trainer.getEmail(), "Pick a time: " + s.getTitle() + " for " + packet.getNewHireName(),
                    b.toString()), "Emailed " + name(trainer) + " to pick a time.");
        }
        return new com.codewalnut.ats.dto.InductionDtos.PlanResult(sessionView(s, people(List.of(s)), packet, actor, earlier(List.of(s), packet)), message);
    }

    /**
     * The trainer (or HR for them) accepts one of the proposed times. With their Google account connected the Meet
     * invite goes at once from their calendar; otherwise HR sends it with "Send Meet invites".
     */
    @Transactional
    public com.codewalnut.ats.dto.InductionDtos.PlanResult accept(AppUser actor, UUID packetId, UUID sessionId, java.time.LocalDateTime slot) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        boolean coordinator = accessPolicy.has(actor, Capability.MANAGE_ONBOARDING);
        if (!actor.getId().equals(s.getTrainerId()) && !coordinator) {
            throw new AccessDeniedException("Only the session's trainer picks its time");
        }
        if (!slots(s).contains(slot)) {
            throw new IllegalArgumentException("slot: pick one of the proposed times");
        }
        s.setAcceptedSlot(slot);
        s.setProposalReply(null);
        sessionRepository.saveAndFlush(s);
        audit(actor, s, "accepted " + slot);
        String message;
        String problem = inviteProblem(packet, s);
        try {
            if (problem == null) {
                schedule(actor, packetId, sessionId, new com.codewalnut.ats.dto.InductionDtos.ScheduleRequest(slot, null));
                message = "Accepted " + SLOT.format(slot) + ". The Google Meet invite has gone to you, the new hire and the mentor.";
            } else {
                // ONB-45: the time is kept; HR sends the invite once the packet has what it needs.
                message = "Accepted " + SLOT.format(slot) + ". HR will send the Meet invite once this is done: " + problem + ".";
            }
        } catch (com.codewalnut.ats.client.CalendarNotConnectedException e) {
            message = "Accepted " + SLOT.format(slot) + ". HR will send the Google Meet invite (connect Google to send it yourself next time).";
        } catch (com.codewalnut.ats.client.CalendarException e) {
            message = "Accepted " + SLOT.format(slot) + ". The Meet invite didn't go (" + e.getMessage() + "); HR will send it.";
        }
        return new com.codewalnut.ats.dto.InductionDtos.PlanResult(sessionView(s, people(List.of(s)), packet, actor, earlier(List.of(s), packet)), message);
    }

    /** None of the times work: the trainer says why or suggests another; HR sees it and proposes again. */
    @Transactional
    public com.codewalnut.ats.dto.InductionDtos.PlanResult decline(AppUser actor, UUID packetId, UUID sessionId, String note) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        if (!actor.getId().equals(s.getTrainerId()) && !accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)) {
            throw new AccessDeniedException("Only the session's trainer answers");
        }
        String reply = note == null || note.isBlank() ? "None of these times work." : note.strip();
        s.setProposalReply(reply);
        s.setAcceptedSlot(null);
        sessionRepository.saveAndFlush(s);
        String message = "Told HR none of the times work.";
        if (s.getProposedBy() != null && !s.getProposedBy().equalsIgnoreCase(actor.getEmail())) {
            message = mail(new com.codewalnut.ats.client.MailClient.Email(s.getProposedBy(), "Another time needed: " + s.getTitle() + " for " + packet.getNewHireName(),
                    name(actor) + " can't make the proposed times for \"" + s.getTitle() + "\" (" + packet.getNewHireName() + "):\n\n"
                            + reply + "\n\nPropose other times on the packet's Induction program.\n\n" + name(actor)),
                    "Told HR none of the times work.");
        }
        return new com.codewalnut.ats.dto.InductionDtos.PlanResult(sessionView(s, people(List.of(s)), packet, actor, earlier(List.of(s), packet)), message);
    }

    /** HR sends the Meet invites for every accepted time that hasn't got one yet, from their Google calendar. */
    @Transactional
    public com.codewalnut.ats.dto.InductionDtos.SendAcceptedResult sendAccepted(AppUser actor, UUID packetId) {
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
        OnboardingPacket packet = openPacket(packetId);
        int sent = 0;
        List<UUID> scheduled = new ArrayList<>();
        Set<String> problems = new LinkedHashSet<>();
        for (InductionSession s : sessionRepository.findByPacketIdOrderByPositionAsc(packetId)) {
            if (!waitingForInvite(s)) {
                continue;
            }
            String problem = inviteProblem(packet, s);
            if (problem != null) {
                problems.add(problem);
                continue;
            }
            try {
                schedule(actor, packetId, s.getId(), new com.codewalnut.ats.dto.InductionDtos.ScheduleRequest(s.getAcceptedSlot(), null));
                sent++;
                scheduled.add(s.getId());
            } catch (com.codewalnut.ats.client.CalendarNotConnectedException e) {
                return new com.codewalnut.ats.dto.InductionDtos.SendAcceptedResult(sent,
                        "Your Google account isn't connected, so the invites didn't go. Connect Google, then try again.", scheduled);
            }
        }
        String message = sent > 0 ? "Sent " + sent + " Google Meet invite" + (sent == 1 ? "" : "s") + "."
                : problems.isEmpty() ? "No accepted times are waiting for an invite." : "No invites sent.";
        if (!problems.isEmpty()) {
            message += " Still to send: " + String.join(". ", problems) + ".";
        }
        return new com.codewalnut.ats.dto.InductionDtos.SendAcceptedResult(sent, message, scheduled);
    }

    private String mail(com.codewalnut.ats.client.MailClient.Email email, String ok) {
        try {
            mailClient.send(email);
            return ok;
        } catch (com.codewalnut.ats.client.CalendarNotConnectedException e) {
            return ok.replace("Emailed", "Saved, but couldn't email").replace("Told HR", "Saved; HR sees it on the packet (Google isn't connected, so no email went):")
                    + (ok.startsWith("Emailed") ? " Connect Google so the email goes." : "");
        } catch (com.codewalnut.ats.client.CalendarException e) {
            return "Saved, but the email didn't go: " + e.getMessage();
        }
    }

    private static String firstName(AppUser u) {
        return name(u).strip().split("\\s+")[0];
    }

    /** ONB-34: the open packet and session, after checking the actor may run it. */
    public InductionSession editable(AppUser actor, UUID packetId, UUID sessionId) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        requireEdit(actor, packet, s);
        return s;
    }

    /** ONB-34: the session as the actor sees it, after a reminder. */
    public SessionView sessionView(AppUser actor, UUID packetId, UUID sessionId) {
        OnboardingPacket packet = openPacket(packetId);
        InductionSession s = findSession(packetId, sessionId);
        return sessionView(s, people(List.of(s)), packet, actor, earlier(List.of(s), packet));
    }

    private HireSession hireSession(InductionSession s, Map<UUID, AppUser> people,
            Map<UUID, List<EarlierRecording>> earlier) {
        List<Question> quiz = readQuiz(s.getQuizJson());
        HireQuiz hireQuiz = quiz.isEmpty() ? null : new HireQuiz(
                quiz.stream().map(q -> new HireQuestion(q.id(), q.question(), q.options())).toList(), s.getPassMark(),
                s.getQuizScore(), s.getQuizAttempts(), s.getQuizPassedAt() != null);
        OnboardingChecks.Result check = OnboardingChecks.parse(s.getExerciseCheckJson());
        HireExercise exercise = !s.hasExercise() ? null : new HireExercise(s.getExercisePrompt(),
                s.getExerciseStatus(), exerciseLabel(s.getExerciseStatus()), s.getExerciseAnswer(), s.getExerciseLink(),
                s.getExerciseComment(), check == null ? null : check.verdict());
        AppUser trainer = people.get(s.getTrainerId());
        return new HireSession(s.getId(), s.getTitle(), s.getDescription(), trainer == null ? null : name(trainer),
                s.getPlannedDate(), s.getStartsAt(), s.getDurationMinutes(), s.getMeetLink(), s.getStatus(),
                statusLabel(s), s.done(), OnboardingFileService.views(s.getMaterialsJson()), s.getRecordingUrl(),
                s.getRecordingSummary(), earlier.getOrDefault(s.getId(), List.of()), hireQuiz, exercise);
    }

    static String statusLabel(InductionSession s) {
        if (s.done()) {
            return "Done";
        }
        return switch (s.getStatus()) {
            case InductionSession.SCHEDULED -> "Scheduled";
            case InductionSession.HELD -> s.hasQuiz() && s.getQuizPassedAt() == null ? "Held · quiz to pass"
                    : "Held · exercise to finish";
            default -> "Not scheduled";
        };
    }

    private static String exerciseLabel(String status) {
        if (status == null) {
            return "Not submitted";
        }
        return switch (status) {
            case InductionSession.SUBMITTED -> "Submitted · being reviewed";
            case InductionSession.ACCEPTED -> "Accepted";
            case InductionSession.SENT_BACK -> "Sent back";
            default -> status;
        };
    }

    /** Earlier recordings of sessions with the same names, by session: same client first, at most 3. */
    private Map<UUID, List<EarlierRecording>> earlier(List<InductionSession> sessions, OnboardingPacket packet) {
        Map<UUID, List<EarlierRecording>> result = new HashMap<>();
        Map<String, List<InductionSession>> byTitle = new HashMap<>();
        for (InductionSession s : sessions) {
            byTitle.computeIfAbsent(s.getTitle().toLowerCase(Locale.ROOT), k ->
                    sessionRepository.findTop20ByTitleIgnoreCaseAndRecordingUrlIsNotNullOrderByHeldAtDesc(s.getTitle()));
        }
        Set<UUID> packetIds = byTitle.values().stream().flatMap(List::stream).map(InductionSession::getPacketId)
                .collect(Collectors.toSet());
        Map<UUID, OnboardingPacket> packets = new HashMap<>();
        packetRepository.findAllById(packetIds).forEach(p -> packets.put(p.getId(), p));
        String client = packet.getClientName() == null ? "" : packet.getClientName().strip().toLowerCase(Locale.ROOT);
        for (InductionSession s : sessions) {
            List<InductionSession> found = byTitle.get(s.getTitle().toLowerCase(Locale.ROOT)).stream()
                    .filter(e -> !e.getPacketId().equals(packet.getId()))
                    .sorted(java.util.Comparator.comparing((InductionSession e) -> !sameClient(packets.get(e.getPacketId()), client)))
                    .limit(3).toList();
            result.put(s.getId(), found.stream().map(e -> new EarlierRecording(
                    packets.get(e.getPacketId()) == null ? null : packets.get(e.getPacketId()).getClientName(),
                    e.getHeldAt(), e.getRecordingUrl(), e.getRecordingSummary())).toList());
        }
        return result;
    }

    private static boolean sameClient(OnboardingPacket p, String client) {
        return p != null && p.getClientName() != null && !client.isEmpty()
                && p.getClientName().strip().toLowerCase(Locale.ROOT).equals(client);
    }

    /** The newest earlier session with this name, from the same client if there is one. */
    private InductionSession earlier(String title, OnboardingPacket packet) {
        List<InductionSession> found = sessionRepository.findTop20ByTitleIgnoreCaseAndPacketIdNotOrderByCreatedAtDesc(
                title, packet.getId());
        if (found.isEmpty()) {
            return null;
        }
        String client = packet.getClientName() == null ? "" : packet.getClientName().strip().toLowerCase(Locale.ROOT);
        if (!client.isEmpty()) {
            Map<UUID, OnboardingPacket> packets = new HashMap<>();
            packetRepository.findAllById(found.stream().map(InductionSession::getPacketId).collect(Collectors.toSet()))
                    .forEach(p -> packets.put(p.getId(), p));
            for (InductionSession s : found) {
                if (sameClient(packets.get(s.getPacketId()), client)) {
                    return s;
                }
            }
        }
        return found.get(0);
    }

    // ------------------------------------------------------------------ access

    private boolean canEdit(AppUser actor, OnboardingPacket packet, InductionSession s) {
        if (actor == null) {
            return false;
        }
        if (accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)) {
            return true;
        }
        return accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS)
                && (actor.getId().equals(packet.getMentorId()) || actor.getId().equals(s.getTrainerId()));
    }

    private void requireEdit(AppUser actor, OnboardingPacket packet, InductionSession s) {
        if (!canEdit(actor, packet, s)) {
            requireSee(actor, packet, List.of(s));
            throw new AccessDeniedException("Only the trainer, the mentor or a coordinator can change this session");
        }
    }

    /** Adding or removing sessions: coordinators and the mentor. */
    private void requirePlan(AppUser actor, OnboardingPacket packet) {
        if (accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)) {
            return;
        }
        if (accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS) && actor.getId().equals(packet.getMentorId())) {
            return;
        }
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
    }

    private void requireSee(AppUser actor, OnboardingPacket packet, List<InductionSession> sessions) {
        if (accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)) {
            return;
        }
        if (accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS) && (actor.getId().equals(packet.getMentorId())
                || sessions.stream().anyMatch(s -> actor.getId().equals(s.getTrainerId())))) {
            return;
        }
        accessPolicy.require(actor, Capability.MANAGE_ONBOARDING);
    }

    /** ONB-35: a mentor must hold the Onboarding mentor role (or be an admin). Null is fine: no mentor. */
    public void requireMentor(UUID mentorId) {
        if (mentorId == null) {
            return;
        }
        boolean ok = members.activeUsers().stream().anyMatch(u -> u.getId().equals(mentorId)
                && accessPolicy.has(u, Capability.MENTOR_NEW_HIRES));
        if (!ok) {
            throw new IllegalArgumentException(
                    "mentorId: the mentor must be active staff of your company with the Onboarding mentor role");
        }
    }

    /** ONB-35: who can be named a mentor. */
    public List<Person> mentorChoices() {
        return members.activeUsers().stream().filter(u -> accessPolicy.has(u, Capability.MENTOR_NEW_HIRES))
                .sorted(java.util.Comparator.comparing(u -> u.getName() == null ? u.getEmail() : u.getName()))
                .map(InductionService::person).toList();
    }

    private Set<UUID> eligible() {
        Set<UUID> result = new HashSet<>();
        for (AppUser user : members.activeUsers()) {
            if (accessPolicy.has(user, Capability.WORK_ONBOARDING_TASKS)) {
                result.add(user.getId());
            }
        }
        return result;
    }

    // ------------------------------------------------------------------ lookups

    private OnboardingPacket openPacket(UUID id) {
        OnboardingPacket packet = packetRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Onboarding packet not found"));
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            throw new ConflictException(OnboardingService.closed(packet));
        }
        return packet;
    }

    private OnboardingTask inductionTask(UUID packetId) {
        return taskRepository.findByPacketIdOrderByPositionAsc(packetId).stream().filter(OnboardingTask::isInduction)
                .findFirst().orElseThrow(() -> new NotFoundException("This packet has no induction program"));
    }

    private InductionSession findSession(UUID packetId, UUID sessionId) {
        return sessionRepository.findById(sessionId).filter(s -> s.getPacketId().equals(packetId))
                .orElseThrow(() -> new NotFoundException("Session not found"));
    }

    private Map<UUID, AppUser> people(List<InductionSession> sessions) {
        Set<UUID> ids = new HashSet<>();
        sessions.forEach(s -> {
            ids.add(s.getTrainerId());
            ids.add(s.getExerciseReviewedById());
            ids.add(s.getRemindedById());
            ids.addAll(guestIds(s));
        });
        ids.remove(null);
        Map<UUID, AppUser> result = new HashMap<>();
        if (!ids.isEmpty()) {
            userRepository.findAllById(ids).forEach(u -> result.put(u.getId(), u));
        }
        return result;
    }

    private void audit(AppUser actor, InductionSession s, String what) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("packetId", s.getPacketId().toString());
        details.put("session", s.getTitle());
        details.put("change", what);
        auditService.record(actor, AuditAction.INDUCTION_UPDATED, "InductionSession", s.getId(), details);
    }

    private String summarise(String title, String transcript) {
        try {
            return assistant.summarise(title, transcript);
        } catch (CalendarException e) {
            return new BuiltInOnboardingWorkAssistant().summarise(title, transcript);
        }
    }

    private static void clearExercise(InductionSession s) {
        s.setExerciseGood(null);
        s.setExerciseStatus(null);
        s.setExerciseAnswer(null);
        s.setExerciseLink(null);
        s.setExerciseSubmittedAt(null);
        s.setExerciseCheckJson(null);
        s.setExerciseReviewedById(null);
        s.setExerciseReviewedAt(null);
        s.setExerciseComment(null);
    }

    // ------------------------------------------------------------------ the quiz as JSON

    private static List<Question> questions(List<QuestionInput> inputs) {
        List<Question> result = new ArrayList<>();
        for (QuestionInput q : inputs) {
            List<String> options = q.options().stream().map(String::strip).toList();
            if (q.answer() >= options.size()) {
                throw new IllegalArgumentException("quiz: mark which option is right in \"" + q.question() + "\"");
            }
            result.add(new Question(UUID.randomUUID(), q.question().strip(), options, q.answer()));
        }
        return result;
    }

    static String writeQuiz(List<Question> questions) {
        try {
            return JSON.writeValueAsString(questions);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<Question> readQuiz(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return JSON.readValue(json, new TypeReference<List<Question>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable induction quiz", e);
        }
    }

    // ------------------------------------------------------------------ small helpers

    private static void append(StringBuilder sb, String label, String value) {
        if (StringUtils.hasText(value)) {
            sb.append(label).append(":\n").append(value.strip()).append("\n\n");
        }
    }

    private static Person person(AppUser user) {
        return user == null ? null : new Person(user.getId(), user.getName(), user.getEmail());
    }

    private static String name(AppUser user) {
        return StringUtils.hasText(user.getName()) ? user.getName() : user.getEmail();
    }

    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.strip() : null;
    }

    private static String cut(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }
}
