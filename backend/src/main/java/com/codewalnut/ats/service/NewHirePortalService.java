package com.codewalnut.ats.service;

import com.codewalnut.ats.client.NewHireAssistant;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Candidate;
import com.codewalnut.ats.domain.CandidateAccount;
import com.codewalnut.ats.domain.CandidateDocument;
import com.codewalnut.ats.domain.CompanyOwned;
import com.codewalnut.ats.domain.OnboardingArticle;
import com.codewalnut.ats.domain.OnboardingDoer;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.domain.OnboardingTask;
import com.codewalnut.ats.domain.OnboardingTaskStatus;
import com.codewalnut.ats.dto.NewHireDtos.AskAnswer;
import com.codewalnut.ats.dto.NewHireDtos.AskRequest;
import com.codewalnut.ats.dto.NewHireDtos.Contact;
import com.codewalnut.ats.dto.NewHireDtos.Portal;
import com.codewalnut.ats.dto.NewHireDtos.Proposed;
import com.codewalnut.ats.dto.NewHireDtos.Reading;
import com.codewalnut.ats.dto.NewHireDtos.SaveAnswersRequest;
import com.codewalnut.ats.dto.NewHireDtos.Source;
import com.codewalnut.ats.dto.NewHireDtos.TeamTask;
import com.codewalnut.ats.dto.NewHireDtos.Welcome;
import com.codewalnut.ats.dto.NewHireDtos.YourTask;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.repository.CandidateRepository;
import com.codewalnut.ats.repository.CompanyRepository;
import com.codewalnut.ats.repository.OnboardingArticleRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.repository.OnboardingTaskRepository;
import com.codewalnut.ats.security.CompanyContext;
import com.codewalnut.ats.security.CompanyScope;
import com.codewalnut.ats.security.ViewAs;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * The new hire's own portal (ONB-11, ONB-16, ADR-0037). A new hire signs in with the Google account of the email on
 * their packet and sees only that packet: their own tasks, which they answer by uploading a document or writing in
 * their own words (the AI reads it, they confirm), how the team is getting ready, and answers to their questions.
 * A packet belongs to the company that made it, so each call runs as that company (ADR-0034).
 */
@Slf4j
@Service
public class NewHirePortalService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);
    private static final long MAX_BYTES = 10L * 1024 * 1024;
    /** ID and account numbers are never kept as text (AGENTS.md): PAN, or a run of 9+ digits (Aadhaar, account). */
    private static final Pattern PAN = Pattern.compile("\\b[A-Za-z]{5}\\d{4}[A-Za-z]\\b");
    private static final Pattern LONG_NUMBER = Pattern.compile("(?<![+\\d])\\d(?:[\\s-]?\\d){8,}");

    static final List<String> SUGGESTED = List.of(
            "What happens in my first week?",
            "Which documents should I keep ready?",
            "Who will see my bank details?",
            "Who do I contact if I'm stuck?");

    private final OnboardingPacketRepository packetRepository;
    private final OnboardingTaskRepository taskRepository;
    private final com.codewalnut.ats.repository.InductionSessionRepository inductionSessionRepository;
    private final OnboardingArticleRepository articleRepository;
    private final AppUserRepository userRepository;
    private final ApplicationRepository applicationRepository;
    private final CandidateRepository candidateRepository;
    private final CandidateDocumentRepository documentRepository;
    private final CompanyRepository companyRepository;
    private final DocumentService documentService;
    private final OnboardingService onboardingService;
    private final OnboardingApprovalService approvals;
    private final AuditService auditService;
    private final CompanyScope companyScope;
    private final NewHireAssistant assistant;
    private final InductionService inductionService;
    private final TransactionTemplate tx;
    private final NewHireWorkEmail workEmail;
    private final Clock clock = Clock.system(INDIA);

    public NewHirePortalService(OnboardingPacketRepository packetRepository, OnboardingTaskRepository taskRepository,
            OnboardingArticleRepository articleRepository, AppUserRepository userRepository,
            ApplicationRepository applicationRepository, CandidateRepository candidateRepository,
            CandidateDocumentRepository documentRepository, CompanyRepository companyRepository,
            DocumentService documentService, OnboardingService onboardingService, OnboardingApprovalService approvals,
            AuditService auditService,
            CompanyScope companyScope, NewHireAssistant assistant, InductionService inductionService,
            com.codewalnut.ats.repository.InductionSessionRepository inductionSessionRepository,
            PlatformTransactionManager transactionManager, NewHireWorkEmail workEmail) {
        this.workEmail = workEmail;
        this.inductionService = inductionService;
        this.inductionSessionRepository = inductionSessionRepository;
        this.packetRepository = packetRepository;
        this.taskRepository = taskRepository;
        this.articleRepository = articleRepository;
        this.userRepository = userRepository;
        this.applicationRepository = applicationRepository;
        this.candidateRepository = candidateRepository;
        this.documentRepository = documentRepository;
        this.companyRepository = companyRepository;
        this.documentService = documentService;
        this.onboardingService = onboardingService;
        this.approvals = approvals;
        this.auditService = auditService;
        this.companyScope = companyScope;
        this.assistant = assistant;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------------ welcome page

    /** Every joining this person has, in any company; usually one. Marks them as seen (not while viewing as). */
    public Portal portal(CandidateAccount account) {
        String email = email(account);
        List<UUID> companies = CompanyContext.runAs(CompanyContext.ROOT, () -> tx.execute(s ->
                workEmail.portalPackets(email).stream().map(CompanyOwned::getCompanyId).distinct().toList()));
        List<Welcome> result = new ArrayList<>();
        for (UUID company : companies) {
            result.addAll(CompanyContext.runAs(company, () -> tx.execute(s -> {
                List<Welcome> welcomes = new ArrayList<>();
                for (OnboardingPacket packet : workEmail.portalPackets(email)) {
                    if (!ViewAs.active()) {
                        Instant now = Instant.now();
                        if (packet.getNewHireFirstSeenAt() == null) {
                            packet.setNewHireFirstSeenAt(now);
                        }
                        packet.setNewHireLastSeenAt(now);
                        packetRepository.save(packet);
                    }
                    welcomes.add(welcome(packet));
                }
                return welcomes;
            })));
        }
        // ONB-37: once the company email is set, the personal one opens nothing; say which to use instead.
        return new Portal(result, result.isEmpty() ? workEmail.movedTo(email) : List.of(),
                result.isEmpty() ? workEmail.newAddress(email) : null);
    }

    // ------------------------------------------------------------------ reading (nothing saved)

    /** Reads an upload or a message into the task's fields. Nothing is saved: the new hire confirms first. */
    public Reading read(CandidateAccount account, UUID taskId, MultipartFile file, String text) throws IOException {
        if ((file == null || file.isEmpty()) && !StringUtils.hasText(text)) {
            throw new IllegalArgumentException("text: upload a document or write something");
        }
        if (text != null && text.length() > 4000) {
            throw new IllegalArgumentException("text: please keep it under 4,000 characters");
        }
        NewHireAssistant.Upload upload = file == null || file.isEmpty() ? null : upload(file);
        OnboardingTask task = asCompanyOf(taskId, () -> tx.execute(s -> mine(account, taskId).task()));
        List<OnboardingAsks.Ask> asks = OnboardingAsks.parse(task.getAsksJson());
        List<NewHireAssistant.Field> fields = asks.stream()
                .filter(a -> a.type() != OnboardingAsks.Type.DOCUMENT)
                .map(a -> new NewHireAssistant.Field(a.key(), a.label(), a.hint(), a.type().name()))
                .toList();
        List<NewHireAssistant.DocumentSlot> documents = asks.stream()
                .filter(a -> a.type() == OnboardingAsks.Type.DOCUMENT)
                .map(a -> new NewHireAssistant.DocumentSlot(a.key(), a.label()))
                .toList();
        NewHireAssistant.Reading reading = assistant.read(task.getTitle(), fields, documents, upload, text);
        Map<String, OnboardingAsks.Ask> byKey = asks.stream()
                .filter(a -> a.type() != OnboardingAsks.Type.DOCUMENT)
                .collect(Collectors.toMap(OnboardingAsks.Ask::key, a -> a, (a, b) -> a));
        // An ID or account number the AI passed on anyway is dropped, never shown or kept.
        List<Proposed> values = reading.values().entrySet().stream()
                .filter(e -> byKey.containsKey(e.getKey()))
                .filter(e -> numbersAllowed(byKey.get(e.getKey())) || !idNumber(e.getValue()))
                .map(e -> new Proposed(e.getKey(), byKey.get(e.getKey()).label(), clip(e.getValue())))
                .toList();
        String documentKey = upload == null ? null : reading.documentKey();
        return new Reading(values, documentKey, reading.note(), assistant.usesAi());
    }

    // ------------------------------------------------------------------ saving

    /** Saves an uploaded document against one of the task's document asks. */
    public YourTask upload(CandidateAccount account, UUID taskId, String key, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file: please choose a file");
        }
        return asCompanyOf(taskId, () -> tx.execute(s -> {
            Mine mine = mine(account, taskId);
            OnboardingAsks.Ask ask = OnboardingAsks.parse(mine.task().getAsksJson()).stream()
                    .filter(a -> a.key().equals(key) && a.type() == OnboardingAsks.Type.DOCUMENT)
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("key: this task doesn't ask for that document"));
            Candidate candidate = candidateFor(mine.packet());
            CandidateDocument saved;
            try {
                saved = documentService.store(candidate.getId(), ask.documentKind(), file, email(account));
            } catch (IOException e) {
                throw new IllegalArgumentException("file: couldn't read the file; please try again");
            }
            Map<String, String> answers = OnboardingAsks.answers(mine.task().getAnswersJson());
            answers.put(ask.key(), saved.getId().toString());
            settle(mine, answers);
            auditService.recordAnonymous(email(account), AuditAction.NEW_HIRE_DOCUMENT_UPLOADED, Map.of(
                    "packetId", mine.packet().getId().toString(), "taskId", taskId.toString(),
                    "kind", ask.documentKind().name(), "documentId", saved.getId().toString()));
            return yourTask(mine.task(), taskRepository.findByPacketIdOrderByPositionAsc(mine.packet().getId()));
        }));
    }

    /** Saves confirmed values; a blank value clears one. The task is done once every required item is answered. */
    public YourTask saveAnswers(CandidateAccount account, UUID taskId, SaveAnswersRequest request) {
        return asCompanyOf(taskId, () -> tx.execute(s -> {
            Mine mine = mine(account, taskId);
            Map<String, OnboardingAsks.Ask> asks = OnboardingAsks.parse(mine.task().getAsksJson()).stream()
                    .filter(a -> a.type() != OnboardingAsks.Type.DOCUMENT)
                    .collect(Collectors.toMap(OnboardingAsks.Ask::key, a -> a, (a, b) -> a, LinkedHashMap::new));
            Map<String, String> answers = OnboardingAsks.answers(mine.task().getAnswersJson());
            List<String> changed = new ArrayList<>();
            for (Map.Entry<String, String> e : request.values().entrySet()) {
                OnboardingAsks.Ask ask = asks.get(e.getKey());
                if (ask == null) {
                    throw new IllegalArgumentException("values: this task doesn't ask for " + e.getKey());
                }
                String value = e.getValue() == null ? "" : e.getValue().trim();
                if (value.length() > OnboardingAsks.MAX_ANSWER) {
                    throw new IllegalArgumentException("values: " + ask.label() + " is too long");
                }
                if (!numbersAllowed(ask) && idNumber(value)) {
                    throw new IllegalArgumentException("values: please don't type ID or account numbers in \""
                            + ask.label() + "\"; they stay in the document you upload");
                }
                if (value.isEmpty()) {
                    answers.remove(ask.key());
                } else {
                    answers.put(ask.key(), value);
                }
                changed.add(ask.key());
            }
            settle(mine, answers);
            // Which items changed, never the values: they are personal data.
            auditService.recordAnonymous(email(account), AuditAction.NEW_HIRE_ANSWERED, Map.of(
                    "packetId", mine.packet().getId().toString(), "taskId", taskId.toString(),
                    "items", String.join(",", changed), "status", mine.task().getStatus().name()));
            return yourTask(mine.task(), taskRepository.findByPacketIdOrderByPositionAsc(mine.packet().getId()));
        }));
    }

    /** Ticks one item of the new hire's checklist; ticking the last one finishes the task (ONB-27). */
    public YourTask tick(CandidateAccount account, UUID taskId, UUID subtaskId, boolean done) {
        return asCompanyOf(taskId, () -> tx.execute(s -> {
            Mine mine = mine(account, taskId);
            OnboardingTask task = mine.task();
            if (task.getStatus().finished()) {
                throw new ConflictException("This step is already done");
            }
            task.setSubtasksJson(OnboardingSteps.tick(task.getSubtasksJson(), subtaskId, done,
                    firstWord(mine.packet().getNewHireName())));
            settle(mine, OnboardingAsks.answers(task.getAnswersJson()));
            auditService.recordAnonymous(email(account), AuditAction.NEW_HIRE_ANSWERED, Map.of(
                    "packetId", mine.packet().getId().toString(), "taskId", taskId.toString(),
                    "subtask", subtaskId.toString(), "done", done, "status", task.getStatus().name()));
            return yourTask(task, taskRepository.findByPacketIdOrderByPositionAsc(mine.packet().getId()));
        }));
    }

    /** "I've done this", for a task with nothing to give and no checklist, such as reading a guide. */
    public YourTask markDone(CandidateAccount account, UUID taskId) {
        return asCompanyOf(taskId, () -> tx.execute(s -> {
            Mine mine = mine(account, taskId);
            OnboardingTask task = mine.task();
            if (!OnboardingAsks.parse(task.getAsksJson()).isEmpty() || !OnboardingSteps.parse(task.getSubtasksJson()).isEmpty()) {
                throw new ConflictException("Finish the items in this step first");
            }
            if (!doneForThem(task)) {
                approvals.submit(task, mine.packet(), null);
                taskRepository.saveAndFlush(task);
                onboardingService.refreshPacketStatus(mine.packet());
            }
            auditService.recordAnonymous(email(account), AuditAction.NEW_HIRE_ANSWERED, Map.of(
                    "packetId", mine.packet().getId().toString(), "taskId", taskId.toString(),
                    "status", task.getStatus().name()));
            return yourTask(task, taskRepository.findByPacketIdOrderByPositionAsc(mine.packet().getId()));
        }));
    }

    // ------------------------------------------------------------------ induction (ONB-29..33)

    private record MySession(OnboardingPacket packet, com.codewalnut.ats.domain.InductionSession session) {}

    /** The session, if it is in an open packet of this person; otherwise not found. */
    private MySession mySession(CandidateAccount account, UUID sessionId) {
        com.codewalnut.ats.domain.InductionSession session = inductionSessionRepository.findById(sessionId)
                .orElseThrow(() -> new NotFoundException("Session not found"));
        OnboardingPacket packet = packetRepository.findById(session.getPacketId())
                .filter(p -> ownedBy(p, account))
                .orElseThrow(() -> new NotFoundException("Session not found"));
        return new MySession(packet, session);
    }

    private <T> T asCompanyOfSession(UUID sessionId, Supplier<T> work) {
        UUID company = companyScope.ownerOf(com.codewalnut.ats.domain.InductionSession.class, sessionId);
        if (company == null) {
            throw new NotFoundException("Session not found");
        }
        return CompanyContext.runAs(company, work);
    }

    public com.codewalnut.ats.dto.InductionDtos.QuizResult takeQuiz(CandidateAccount account, UUID sessionId,
            List<Integer> answers) {
        return asCompanyOfSession(sessionId, () -> tx.execute(s -> {
            MySession mine = mySession(account, sessionId);
            return inductionService.takeQuiz(email(account), mine.packet(), mine.session(), answers);
        }));
    }

    public com.codewalnut.ats.dto.InductionDtos.HireSession submitExercise(CandidateAccount account, UUID sessionId,
            com.codewalnut.ats.dto.InductionDtos.SubmitExerciseRequest request) {
        return asCompanyOfSession(sessionId, () -> tx.execute(s -> {
            MySession mine = mySession(account, sessionId);
            return inductionService.submitExercise(email(account), mine.packet(), mine.session(), request);
        }));
    }

    public com.codewalnut.ats.domain.OnboardingFile material(CandidateAccount account, UUID sessionId, UUID fileId) {
        return asCompanyOfSession(sessionId, () -> tx.execute(s -> {
            MySession mine = mySession(account, sessionId);
            return inductionService.hireMaterial(mine.session(), fileId);
        }));
    }

    // ------------------------------------------------------------------ questions

    /** Answers from the company's handbook and the new hire's own packet; says who to ask when it doesn't know. */
    public AskAnswer ask(CandidateAccount account, UUID packetId, AskRequest request) {
        UUID company = companyScope.ownerOf(OnboardingPacket.class, packetId);
        if (company == null) {
            throw new NotFoundException("Onboarding not found");
        }
        record Context(String facts, List<OnboardingArticle> articles, Contact contact) {}
        Context context = CompanyContext.runAs(company, () -> tx.execute(s -> {
            OnboardingPacket packet = packetRepository.findById(packetId)
                    .filter(p -> ownedBy(p, account))
                    .orElseThrow(() -> new NotFoundException("Onboarding not found"));
            List<OnboardingTask> tasks = taskRepository.findByPacketIdOrderByPositionAsc(packetId);
            return new Context(facts(packet, tasks), articleRepository.findAllByOrderByPositionAscTitleAsc(),
                    contact(packet));
        }));
        List<NewHireAssistant.Article> articles = context.articles().stream()
                .map(a -> new NewHireAssistant.Article(a.getId().toString(), a.getTitle(), a.getBody()))
                .toList();
        List<NewHireAssistant.Turn> history = request.history() == null ? List.of() : request.history().stream()
                .map(t -> new NewHireAssistant.Turn(t.fromNewHire(), t.text())).toList();
        NewHireAssistant.Answer answer = assistant.answer(context.facts(), articles, history, request.question().trim());
        Map<String, String> titles = new HashMap<>();
        context.articles().forEach(a -> titles.put(a.getId().toString(), a.getTitle()));
        titles.put("packet", "Your joining details");
        List<Source> sources = answer.sourceIds().stream().distinct()
                .filter(titles::containsKey)
                .map(id -> new Source(id, titles.get(id)))
                .toList();
        boolean confident = answer.confident() && (!sources.isEmpty() || !assistant.usesAi());
        CompanyContext.runAs(company, () -> tx.executeWithoutResult(s ->
                auditService.recordAnonymous(email(account), AuditAction.NEW_HIRE_ASKED, Map.of(
                        "packetId", packetId.toString(), "answered", confident, "ai", assistant.usesAi()))));
        return new AskAnswer(answer.text(), sources, confident, confident ? null : context.contact(), assistant.usesAi());
    }

    // ------------------------------------------------------------------ helpers

    private record Mine(OnboardingPacket packet, OnboardingTask task) {}

    /** The task, if it is a new-hire task in an open packet of this person; otherwise not found. */
    private Mine mine(CandidateAccount account, UUID taskId) {
        OnboardingTask task = taskRepository.findById(taskId)
                .filter(t -> t.getDoneBy() == OnboardingDoer.NEW_HIRE)
                .orElseThrow(() -> new NotFoundException("Task not found"));
        OnboardingPacket packet = packetRepository.findById(task.getPacketId())
                .filter(p -> ownedBy(p, account))
                .orElseThrow(() -> new NotFoundException("Task not found"));
        return new Mine(packet, task);
    }

    private static boolean ownedBy(OnboardingPacket packet, CandidateAccount account) {
        return packet.getStatus() != OnboardingPacketStatus.CANCELLED && packet.portalEmail() != null
                && packet.portalEmail().equalsIgnoreCase(email(account));
    }

    private <T> T asCompanyOf(UUID taskId, Supplier<T> work) {
        UUID company = companyScope.ownerOf(OnboardingTask.class, taskId);
        if (company == null) {
            throw new NotFoundException("Task not found");
        }
        return CompanyContext.runAs(company, work);
    }

    /** Stores the answers and moves the task: done when complete, in progress when started. */
    private void settle(Mine mine, Map<String, String> answers) {
        OnboardingTask task = mine.task();
        task.setAnswersJson(OnboardingAsks.writeAnswers(answers));
        // ONB-27: a task with a checklist is complete once everything asked is given and every item is ticked.
        boolean complete = OnboardingAsks.complete(OnboardingAsks.parse(task.getAsksJson()), answers)
                && OnboardingSteps.allDone(task.getSubtasksJson());
        boolean submitted = task.getStatus().finished() || task.getStatus() == OnboardingTaskStatus.WAITING_APPROVAL;
        if (complete && !submitted) {
            approvals.submit(task, mine.packet(), null); // ONB-20: checked, then done or waiting for a person
        } else if (complete && task.getStatus() == OnboardingTaskStatus.WAITING_APPROVAL) {
            approvals.submit(task, mine.packet(), null); // changed while waiting: check again
        } else if (!complete && submitted) {
            approvals.reopen(task, OnboardingTaskStatus.IN_PROGRESS);
        } else if (!complete && task.getStatus() == OnboardingTaskStatus.TODO
                && (!answers.isEmpty() || OnboardingSteps.anyDone(task.getSubtasksJson()))) {
            task.setStatus(OnboardingTaskStatus.IN_PROGRESS);
        }
        taskRepository.saveAndFlush(task);
        onboardingService.refreshPacketStatus(mine.packet());
    }

    /** The person in the ATS the documents belong to: the application's candidate, else by email, else a new one. */
    private Candidate candidateFor(OnboardingPacket packet) {
        if (packet.getApplicationId() != null) {
            var application = applicationRepository.findById(packet.getApplicationId());
            if (application.isPresent()) {
                return application.get().getCandidate();
            }
        }
        String email = packet.getNewHireEmail().trim().toLowerCase(Locale.ROOT);
        return candidateRepository.findByEmail(email).orElseGet(() -> candidateRepository.save(Candidate.builder()
                .name(packet.getNewHireName())
                .email(email)
                .build()));
    }

    private Welcome welcome(OnboardingPacket packet) {
        List<OnboardingTask> tasks = taskRepository.findByPacketIdOrderByPositionAsc(packet.getId());
        LocalDate today = LocalDate.now(clock);
        int done = (int) tasks.stream().filter(t -> t.getStatus().finished()).count();
        int percent = tasks.isEmpty() ? 0 : Math.round(100f * done / tasks.size());
        Map<UUID, AppUser> people = people(tasks);
        List<OnboardingTask> mineTasks = tasks.stream().filter(t -> t.getDoneBy() == OnboardingDoer.NEW_HIRE).toList();
        UUID next = mineTasks.stream()
                .filter(t -> !doneForThem(t))
                .min(Comparator.comparing(OnboardingTask::getDueDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(OnboardingTask::getPosition))
                .map(OnboardingTask::getId)
                .orElse(null);
        List<TeamTask> team = tasks.stream()
                .filter(t -> t.getDoneBy() == OnboardingDoer.STAFF && !t.isInduction())
                .map(t -> new TeamTask(t.getTitle(), t.getCategory().label(), firstName(people.get(t.getAssigneeId())),
                        t.getStatus().finished(), t.getStatus().label(), t.getDueDate()))
                .toList();
        String company = companyRepository.findById(packet.getCompanyId()).map(c -> c.getName()).orElse(null);
        return new Welcome(packet.getId(), company, firstWord(packet.getNewHireName()), packet.getJobTitle(),
                packet.getClientName(), packet.getJoiningDate(),
                packet.getJoiningDate() == null ? null : (int) ChronoUnit.DAYS.between(today, packet.getJoiningDate()),
                percent, packet.getStatus() == OnboardingPacketStatus.COMPLETED, contact(packet), next,
                mineTasks.stream().map(t -> yourTask(t, tasks)).toList(), team, SUGGESTED,
                inductionService.forHire(packet));
    }

    private YourTask yourTask(OnboardingTask t, List<OnboardingTask> all) {
        Map<UUID, AppUser> people = people(all);
        Set<String> owners = new LinkedHashSet<>();
        all.stream()
                .filter(o -> o.getDoneBy() == OnboardingDoer.STAFF && o.getCategory() == t.getCategory())
                .map(o -> firstName(people.get(o.getAssigneeId())))
                .filter(Objects::nonNull)
                .forEach(owners::add);
        String whoSees = "Seen only by HR" + (owners.isEmpty() ? "" : " and " + String.join(", ", owners)
                + " (" + t.getCategory().label().toLowerCase(Locale.ROOT) + ")") + ".";
        LocalDate today = LocalDate.now(clock);
        return new YourTask(t.getId(), t.getTitle(), t.getDescription(), t.getCategory().label(), t.getDueDate(),
                t.getDueDate() != null && !doneForThem(t) && t.getDueDate().isBefore(today),
                doneForThem(t), OnboardingAsks.views(OnboardingAsks.parse(t.getAsksJson())),
                OnboardingService.answerViews(t, onboardingService.documents(List.of(t))), whoSees,
                t.getStatus() == OnboardingTaskStatus.WAITING_APPROVAL,
                t.getStatus().finished() ? null : t.getSentBackReason(),
                OnboardingSteps.stepOf(t.getStep(), t.getCategory()), OnboardingService.subtaskViews(t));
    }

    /** The new hire's part is done once they have given everything, even while someone checks it (ONB-20). */
    private static boolean doneForThem(OnboardingTask t) {
        return t.getStatus().finished() || t.getStatus() == OnboardingTaskStatus.WAITING_APPROVAL;
    }

    /** The new hire's joining, in plain text for the assistant: only what they may see. */
    private String facts(OnboardingPacket packet, List<OnboardingTask> tasks) {
        Map<UUID, AppUser> people = people(tasks);
        Contact contact = contact(packet);
        StringBuilder b = new StringBuilder();
        b.append("Today: ").append(LocalDate.now(clock).format(DAY)).append('\n');
        companyRepository.findById(packet.getCompanyId()).ifPresent(c -> b.append("Company: ").append(c.getName()).append('\n'));
        b.append("New hire: ").append(packet.getNewHireName()).append('\n');
        if (packet.getJobTitle() != null) {
            b.append("Role: ").append(packet.getJobTitle()).append('\n');
        }
        if (packet.getClientName() != null) {
            b.append("Client they will work with: ").append(packet.getClientName()).append('\n');
        }
        b.append("Joining date: ").append(packet.getJoiningDate() == null ? "not set yet" : packet.getJoiningDate().format(DAY))
                .append('\n');
        if (contact != null) {
            b.append("Their onboarding contact: ").append(contact.name() == null ? "" : contact.name() + ", ")
                    .append(contact.email()).append('\n');
        }
        b.append("Onboarding steps:\n");
        for (OnboardingTask t : tasks) {
            b.append("- ").append(t.getTitle()).append(" (").append(t.getCategory().label()).append("): ")
                    .append(t.getDoneBy() == OnboardingDoer.NEW_HIRE ? "for the new hire to do" : "done by the team")
                    .append(", ").append(t.getStatus().label().toLowerCase(Locale.ROOT));
            if (t.getDueDate() != null) {
                b.append(", due ").append(t.getDueDate().format(DAY));
            }
            String owner = firstName(people.get(t.getAssigneeId()));
            if (owner != null) {
                b.append(", handled by ").append(owner);
            }
            b.append('\n');
        }
        return b.toString();
    }

    private Contact contact(OnboardingPacket packet) {
        return userRepository.findById(packet.getCreatedById())
                .map(u -> new Contact(u.getName(), u.getEmail()))
                .orElse(null);
    }

    private Map<UUID, AppUser> people(List<OnboardingTask> tasks) {
        Set<UUID> ids = tasks.stream().map(OnboardingTask::getAssigneeId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, AppUser> result = new HashMap<>();
        if (!ids.isEmpty()) {
            userRepository.findAllById(ids).forEach(u -> result.put(u.getId(), u));
        }
        return result;
    }

    private static NewHireAssistant.Upload upload(MultipartFile file) throws IOException {
        if (file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("file: must be 10 MB or smaller");
        }
        byte[] data = file.getBytes();
        String extension = DocumentService.extension(file.getOriginalFilename());
        if (!DocumentService.looksLike(extension, data)) {
            throw new IllegalArgumentException("file: please upload a PDF, Word (.docx), JPG or PNG file");
        }
        return new NewHireAssistant.Upload(DocumentService.safeFileName(file.getOriginalFilename()),
                DocumentService.contentType(extension), data);
    }

    static boolean idNumber(String value) {
        return value != null && (PAN.matcher(value).find() || LONG_NUMBER.matcher(value).find());
    }

    /** Phone numbers and the UAN are long numbers by nature, and aren't ID numbers. */
    private static boolean numbersAllowed(OnboardingAsks.Ask ask) {
        String l = (ask.key() + " " + ask.label()).toLowerCase(Locale.ROOT);
        return l.contains("phone") || l.contains("mobile") || l.contains("uan") || l.contains("emergency");
    }

    private static String clip(String value) {
        return value.length() > OnboardingAsks.MAX_ANSWER ? value.substring(0, OnboardingAsks.MAX_ANSWER) : value;
    }

    private static String email(CandidateAccount account) {
        return account.getEmail().trim().toLowerCase(Locale.ROOT);
    }

    private static String firstName(AppUser user) {
        if (user == null) {
            return null;
        }
        return firstWord(user.getName() != null ? user.getName() : user.getEmail().replaceAll("@.*", ""));
    }

    private static String firstWord(String name) {
        return name == null ? null : name.trim().split("\\s+")[0];
    }
}
