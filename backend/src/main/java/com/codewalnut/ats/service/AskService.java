package com.codewalnut.ats.service;

import com.codewalnut.ats.client.AskClient;
import com.codewalnut.ats.client.AskClient.ToolSpec;
import com.codewalnut.ats.client.AskClient.Turn;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.AskConversation;
import com.codewalnut.ats.domain.Company;
import com.codewalnut.ats.domain.JobStatus;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.AskDtos.ActionOutcome;
import com.codewalnut.ats.dto.AskDtos.AskStatus;
import com.codewalnut.ats.dto.AskDtos.ProposedAction;
import com.codewalnut.ats.dto.AskDtos.ChatMessage;
import com.codewalnut.ats.dto.AskDtos.Conversation;
import com.codewalnut.ats.dto.AskDtos.ConversationSummary;
import com.codewalnut.ats.dto.CandidateSearchDtos;
import com.codewalnut.ats.dto.CandidateSearchDtos.Found;
import com.codewalnut.ats.dto.CandidateSearchDtos.Search;
import com.codewalnut.ats.dto.CandidateSearchDtos.Status;
import com.codewalnut.ats.dto.CodeReviewDtos;
import com.codewalnut.ats.dto.HomeDtos.DayPerson;
import com.codewalnut.ats.dto.HomeDtos.Progress;
import com.codewalnut.ats.dto.InterviewDtos.InterviewResponse;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Step;
import com.codewalnut.ats.dto.TrackerDtos.ApplicationResponse;
import com.codewalnut.ats.dto.TrackerDtos.EventResponse;
import com.codewalnut.ats.dto.TrackerDtos.JobResponse;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AskConversationRepository;
import com.codewalnut.ats.repository.CompanyRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.CompanyContext;
import com.codewalnut.ats.security.Members;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Scout, the AI agent of ATS Grove (ASK-01…ASK-05, ASK-11, ADR-0021, ADR-0061): a chat where staff ask about openings, candidates, interviews,
 * feedback and tests. The AI looks things up through read-only tools that call the same services
 * as the screens, as the person asking, so an answer never shows more than they could see. Chats
 * are private to their owner.
 */
@Service
@RequiredArgsConstructor
public class AskService {

    static final int MAX_TURNS_SENT = 20;
    static final int MAX_LIST = 100;
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter NOW = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, h:mm a", Locale.ENGLISH);
    private static final int NOTES_A_STEP = 8;
    private static final int NOTE_LENGTH = 900;

    static final List<String> SUGGESTIONS = List.of(
            "Who should I call first today, and why?",
            "Who is waiting on us, and for what?",
            "Whose coding assignment scored 80 or more, and what happens next with each?",
            "Which openings are open, and how many candidates are in each?",
            "What interviews are coming up this week?",
            "Whose interview feedback is still pending?",
            "Who haven't we been in touch with for a week?",
            "How do I share a candidate with a client?");

    private final AskClient askClient;
    private final AskConversationRepository conversations;
    private final ApplicationRepository applicationRepository;
    private final TrackerService tracker;
    private final InterviewService interviews;
    private final InterviewFeedbackService feedback;
    private final AssessmentInviteService tests;
    private final ResumeIntelligenceService insights;
    private final WorkflowService workflow;
    private final CandidateSearchService search;
    private final OpeningDashboardService dashboards;
    private final CodeReviewService codeReviews;
    private final AskActionService actions;
    private final DayProgressService day;
    private final CompanyRepository companies;
    private final Members members;
    private final AccessPolicy accessPolicy;
    private final ObjectMapper objectMapper;
    private final String guide = resource("assistant/ats-guide.md");

    // ---- chats ----

    public AskStatus status(AppUser actor) {
        accessPolicy.require(actor, Capability.VIEW_DASHBOARD);
        return new AskStatus(askClient.available(), SUGGESTIONS);
    }

    @Transactional(readOnly = true)
    public List<ConversationSummary> list(AppUser actor) {
        accessPolicy.require(actor, Capability.VIEW_DASHBOARD);
        return conversations.findByOwnerEmailOrderByUpdatedAtDesc(actor.getEmail(), PageRequest.of(0, 50)).stream()
                .map(c -> new ConversationSummary(c.getId(), c.getTitle(), c.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Conversation get(AppUser actor, UUID id) {
        accessPolicy.require(actor, Capability.VIEW_DASHBOARD);
        return view(own(actor, id));
    }

    @Transactional
    public void delete(AppUser actor, UUID id) {
        accessPolicy.require(actor, Capability.VIEW_DASHBOARD);
        conversations.delete(own(actor, id));
    }

    /** ASK-13: where a question was asked: what it is about, and what was said there before, for the AI only. */
    record About(String title, String context) {}

    /** Answers the question (in a new chat, or continuing one) and saves both. */
    @Transactional
    public Conversation ask(AppUser actor, UUID conversationId, String question) {
        return ask(actor, conversationId, question, null);
    }

    @Transactional
    Conversation ask(AppUser actor, UUID conversationId, String question, About about) {
        accessPolicy.require(actor, Capability.VIEW_DASHBOARD);
        String q = question.strip();
        AskConversation chat = conversationId == null ? null : own(actor, conversationId);
        List<ChatMessage> messages = chat == null ? new ArrayList<>() : new ArrayList<>(read(chat));
        List<Turn> history = new ArrayList<>();
        messages.stream().skip(Math.max(0, messages.size() - MAX_TURNS_SENT))
                .forEach(m -> history.add(new Turn("user".equals(m.role()), withActions(m))));
        // Who is asking (for signing messages), and when it is; sent to the model, not stored in the chat.
        history.add(new Turn(true, "[Asked by " + (Objects.requireNonNullElse(actor.getName(), actor.getEmail()) + " of " + company()).replace("]", ")")
                + ". It is " + NOW.format(Instant.now().atZone(INDIA)) + " in India]\n" + (about == null ? "" : "<chat>\n" + about.context() + "\n</chat>\n") + q));

        List<ProposedAction> proposed = new ArrayList<>();
        AskClient.Answer answer = askClient.answer(history, guide, ALL_TOOLS, (name, input) -> "propose_actions".equals(name)
                ? json(actions.propose(actor, input, proposed))
                : tool(actor, name, input));

        Instant now = Instant.now();
        messages.add(new ChatMessage("user", q, now));
        messages.add(new ChatMessage("assistant", answer.text(), Instant.now(), proposed.isEmpty() ? null : proposed));
        if (chat == null) {
            chat = AskConversation.builder().ownerEmail(actor.getEmail()).title(title(about == null ? q : about.title() + ": " + q)).createdAt(now).build();
        }
        chat.setMessagesJson(write(messages));
        chat.setUpdatedAt(Instant.now());
        return view(conversations.save(chat));
    }

    /** Does or skips one proposed action (ASK-07). Each runs at most once, as the person clicking. */
    @Transactional
    public ActionOutcome decide(AppUser actor, UUID conversationId, String actionId, String decision, String subject, String body,
            String portalUrl) {
        accessPolicy.require(actor, Capability.VIEW_DASHBOARD);
        // Locked, so a second click waits and then finds the action done.
        AskConversation chat = conversations.findForUpdate(conversationId, actor.getEmail()).orElseThrow(() -> new NotFoundException("Chat not found"));
        List<ChatMessage> messages = new ArrayList<>(read(chat));
        for (int i = 0; i < messages.size(); i++) {
            ChatMessage m = messages.get(i);
            if (m.actions() == null) {
                continue;
            }
            List<ProposedAction> list = new ArrayList<>(m.actions());
            for (int j = 0; j < list.size(); j++) {
                ProposedAction action = list.get(j);
                if (!action.id().equals(actionId)) {
                    continue;
                }
                if (!"PENDING".equals(action.status())) {
                    throw new ConflictException("This action was already " + action.status().toLowerCase(Locale.ROOT));
                }
                String link = null;
                if ("skip".equalsIgnoreCase(decision)) {
                    list.set(j, action.finish("SKIPPED", "Skipped", actor.getEmail()));
                } else if ("do".equalsIgnoreCase(decision)) {
                    try {
                        AskActionService.Done done = actions.execute(actor, action, subject, body, portalUrl);
                        link = done.whatsappLink();
                        list.set(j, action.finish("DONE", done.result(), actor.getEmail()));
                    } catch (CalendarNotConnectedException e) {
                        throw e; // nothing was done: the card waits until Google is connected
                    } catch (RuntimeException e) {
                        list.set(j, action.finish("FAILED", e.getMessage() == null ? "It didn't work" : e.getMessage(), actor.getEmail()));
                    }
                } else {
                    throw new IllegalArgumentException("decision: do or skip");
                }
                messages.set(i, m.withActions(list));
                chat.setMessagesJson(write(messages));
                chat.setUpdatedAt(Instant.now());
                return new ActionOutcome(view(conversations.save(chat)), link);
            }
        }
        throw new NotFoundException("Action not found");
    }

    /** What the assistant said, plus what became of its proposals, so follow-ups know. */
    private static String withActions(ChatMessage m) {
        if (m.actions() == null || m.actions().isEmpty()) {
            return m.text();
        }
        StringBuilder out = new StringBuilder(m.text()).append("\n\n[Proposed actions and what the person did with them:");
        m.actions().forEach(a -> out.append("\n- ").append(a.summary()).append(": ").append(a.status())
                .append(a.result() == null ? "" : " (" + a.result() + ")"));
        return out.append("]").toString();
    }

    // ---- tools ----

    private static Map<String, Object> str(String description) {
        return Map.of("type", "string", "description", description);
    }

    private static Map<String, Object> number(String description) {
        return Map.of("type", "integer", "description", description);
    }

    private static Map<String, Object> oneOf(String description, List<String> values) {
        return Map.of("type", "string", "description", description, "enum", values);
    }

    static final List<ToolSpec> TOOLS = List.of(
            new ToolSpec("list_openings",
                    "Openings (jobs) with their client, status, number of positions and how many candidates are at each stage.",
                    Map.of("status", oneOf("Which openings; default OPEN (open and on hold are both 'active').",
                            List.of("OPEN", "ON_HOLD", "CLOSED", "ALL"))),
                    List.of()),
            new ToolSpec("search_candidates",
                    "Candidates (one row per candidate per opening): what is happening with each at their hiring step, who has to act "
                            + "next, the AI's score of their coding assignment, and when we were last in touch. Every filter is optional and "
                            + "they add up. count is how many match; at most " + MAX_LIST + " are returned. "
                            + "Contact details are never returned: people open the candidate in the app for those.",
                    Map.of("query", str("Part of a name, email or phone; empty for all"),
                            "jobId", str("Only this opening (id from list_openings)"),
                            "step", oneOf("Only candidates at this hiring step", OpeningDashboardService.PLACES),
                            "waitingOn", oneOf("Who has to act next", List.of("US", "CANDIDATE")),
                            "status", oneOf("ACTIVE: in the process. Default: ANY with a query or a stage, otherwise ACTIVE",
                                    java.util.Arrays.stream(Status.values()).map(Enum::name).toList()),
                            "minScore", number("Coding assignment score of at least this, out of 100; highest first"),
                            "quietDays", number("Nobody was in touch for at least this many days; longest first"),
                            "stage", oneOf("Only candidates at this tracker stage", Stage.inUse().stream().map(Enum::name).toList())),
                    List.of()),
            new ToolSpec("get_candidate",
                    "Everything about one candidate in one opening: what is happening now, every hiring step with its result, links, "
                            + "calls, notes and emails, the coding assignment's score by area, interviews with who joined and the feedback, "
                            + "stage history, other openings, test results and the AI reading of their résumé (skills, experience, fit).",
                    Map.of("applicationId", str("The applicationId from search_candidates")),
                    List.of("applicationId")),
            new ToolSpec("opening_profiles",
                    "For one opening: each candidate's résumé profile (fit %, headline, skills, experience in months, "
                            + "graduation year). Use it for skill or experience questions across an opening.",
                    Map.of("jobId", str("The opening's id")),
                    List.of("jobId")),
            new ToolSpec("list_interviews",
                    "Interviews: upcoming (scheduled from now on), recent (started in the last 30 days, with how many of "
                            + "the panel have given feedback), or feedback_due (the asker's own interviews still waiting for their feedback).",
                    Map.of("when", oneOf("Which interviews", List.of("upcoming", "recent", "feedback_due"))),
                    List.of("when")),
            new ToolSpec("test_results",
                    "Online test results. With jobId: every test sent for that opening (status, score, pass). "
                            + "Without: submitted results nobody has looked at yet.",
                    Map.of("jobId", str("The opening's id (optional)")),
                    List.of()),
            new ToolSpec("follow_ups",
                    "The workflow view: for each candidate, the last contact (when, how, by whom), whether they wrote and are "
                            + "waiting for our reply, test, interview and client status, and the suggested next step. "
                            + "Use it for 'who haven't we contacted', 'who is waiting on us', 'what should I do next'.",
                    Map.of("filter", oneOf("Which candidates; default active",
                                    List.of("active", "urgent", "reply", "never", "quiet", "closed")),
                            "jobId", str("Only this opening (optional)")),
                    List.of()),
            new ToolSpec("day_table",
                    "The table on Home, in its order, the closest to an offer first: everyone on the way to an offer and everyone something happened "
                            + "with today, each with how they stand, the action that is needed, who has to act, the coding score, what happened and the last "
                            + "note. Use it for 'who should I call first', 'what do I do today', 'who is closest to an offer'.",
                    Map.of("whoActs", oneOf("Who has to act; default US", List.of("US", "CANDIDATE", "BOOKED", "OUT", "ALL")),
                            "jobId", str("Only this opening (optional)")),
                    List.of()),
            new ToolSpec("colleagues",
                    "The people of the team, with their email and whether they interview. Use it to find who takes an interview or who a message is for.",
                    Map.of(),
                    List.of()),
            new ToolSpec("recent_activity",
                    "The latest changes across all openings: stage moves, notes, candidates added (newest first, up to 25).",
                    Map.of(),
                    List.of()));

    static final List<ToolSpec> ALL_TOOLS = java.util.stream.Stream.concat(TOOLS.stream(), java.util.stream.Stream.of(AskActionService.TOOL)).toList();

    /** Every lookup passes here, so pay never reaches the AI (ASK-10). */
    String tool(AppUser actor, String name, Map<String, Object> input) {
        String found = lookup(actor, name, input);
        try {
            return objectMapper.writeValueAsString(PayWords.leaveOut(objectMapper.readTree(found)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private String lookup(AppUser actor, String name, Map<String, Object> input) {
        return switch (name) {
            case "list_openings" -> listOpenings(actor, text(input, "status"));
            case "search_candidates" -> searchCandidates(actor, input);
            case "get_candidate" -> getCandidate(actor, uuid(input, "applicationId"));
            case "opening_profiles" -> openingProfiles(actor, uuid(input, "jobId"));
            case "list_interviews" -> listInterviews(actor, Objects.requireNonNullElse(text(input, "when"), "upcoming"));
            case "test_results" -> testResults(actor, text(input, "jobId"));
            case "follow_ups" -> followUps(actor, Objects.requireNonNullElse(text(input, "filter"), "active"), text(input, "jobId"));
            case "day_table" -> dayTable(actor, Objects.requireNonNullElse(text(input, "whoActs"), "US").toUpperCase(Locale.ROOT), text(input, "jobId"));
            case "colleagues" -> colleagues(actor);
            case "recent_activity" -> recentActivity(actor);
            default -> throw new IllegalArgumentException("Unknown lookup " + name);
        };
    }

    private String listOpenings(AppUser actor, String status) {
        allow(actor, Capability.VIEW_JOBS, "openings");
        String s = status == null ? "OPEN" : status.toUpperCase(Locale.ROOT);
        List<Map<String, Object>> rows = tracker.listJobs(actor).stream()
                .filter(j -> switch (s) {
                    case "ALL" -> true;
                    case "OPEN" -> j.status() != JobStatus.CLOSED;
                    default -> j.status().name().equals(s);
                })
                .map(AskService::opening)
                .toList();
        return json(Map.of("count", rows.size(), "openings", rows));
    }

    private static Map<String, Object> opening(JobResponse j) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("jobId", j.id());
        m.put("title", j.title());
        m.put("client", j.client() == null ? "CodeWalnut (internal)" : j.client().name());
        m.put("status", j.status());
        m.put("positions", j.openings());
        m.put("location", j.location());
        m.put("candidates", j.total());
        Map<String, Long> stages = new LinkedHashMap<>();
        j.stageCounts().forEach((stage, n) -> {
            if (n > 0) {
                stages.put(stage.getLabel(), n);
            }
        });
        m.put("byStage", stages);
        return m;
    }

    private String searchCandidates(AppUser actor, Map<String, Object> input) {
        allow(actor, Capability.VIEW_CANDIDATES, "candidates");
        String query = text(input, "query");
        Stage stage = choice(Stage.class, input, "stage");
        Status status = choice(Status.class, input, "status");
        Search s = new Search(query, text(input, "jobId") == null ? null : uuid(input, "jobId"), text(input, "step"), choice(CandidateSearchDtos.Turn.class, input, "waitingOn"),
                status != null ? status : query != null || stage != null ? Status.ANY : Status.ACTIVE, whole(input, "minScore"), whole(input, "quietDays"));
        CandidateSearchService.First found = search.first(actor, s, stage, MAX_LIST);
        return json(Map.of("count", found.total(), "shown", found.rows().size(), "candidates", found.rows().stream().map(AskService::candidate).toList()));
    }

    private static Map<String, Object> candidate(Found f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("applicationId", f.applicationId());
        m.put("jobId", f.jobId());
        m.put("name", f.name());
        m.put("opening", f.jobTitle());
        m.put("client", f.clientName());
        m.put("stage", f.stage());
        m.put("happening", f.happening());
        m.put("waitingOn", f.waitingOn());
        if (f.score() != null) {
            m.put("codingScore", CodeReviewDtos.total(f.score(), f.scoreOf()));
        }
        m.put("lastContact", f.lastContact() == null ? "never" : f.lastContact());
        return m;
    }

    /** PIPE-54, PIPE-61: how each step stands, where it can be opened, and what was said, sent or noted at it. */
    private static Map<String, Object> step(Step s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("step", s.label());
        m.put("stands", CandidateSheets.stands(s));
        if (s.who() != null) {
            m.put("who", s.who());
        }
        if (s.at() != null) {
            m.put("at", s.at());
        }
        if (!s.links().isEmpty()) {
            m.put("links", s.links());
        }
        if (!s.notes().isEmpty()) {
            m.put("notes", s.notes().stream().limit(NOTES_A_STEP).map(n -> {
                Map<String, Object> note = new LinkedHashMap<>();
                note.put("at", n.at());
                note.put("how", n.how() + (n.in() ? " from the candidate" : ""));
                note.put("text", cut(n.text(), NOTE_LENGTH));
                return note;
            }).toList());
            if (s.notes().size() > NOTES_A_STEP) {
                m.put("olderNotes", s.notes().size() - NOTES_A_STEP);
            }
        }
        return m;
    }

    private static String cut(String s, int most) {
        return s == null || s.length() <= most ? s : s.substring(0, most).stripTrailing() + "…";
    }

    private String getCandidate(AppUser actor, UUID applicationId) {
        allow(actor, Capability.VIEW_CANDIDATES, "candidates");
        Application a = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("No candidate with that applicationId"));
        Map<String, Object> m = new LinkedHashMap<>(candidate(search.one(actor, applicationId)));
        m.put("source", a.getSource());
        m.put("steps", dashboards.journey(actor, applicationId).steps().stream().map(AskService::step).toList());
        TakeHome work = OpeningDashboardService.coding(dashboards.load(Set.of(applicationId)), a);
        CodeReviewDtos.Summary code = work == null || !accessPolicy.has(actor, Capability.MANAGE_JOBS) ? null : codeReviews.summaries(List.of(work)).get(work.getId());
        if (code != null && code.score() != null) {
            m.put("codingReview", Map.of("total", code.total(), "summary", Objects.requireNonNullElse(code.summary(), ""), "warnings", code.warnings(),
                    "areas", code.scores().stream().map(x -> x.label() + ": " + x.points() + "/" + x.most() + ". " + x.reason()).toList()));
        }
        // Notes and logged contacts are under their steps already.
        m.put("history", tracker.history(actor, applicationId).stream()
                .filter(e -> e.type() != ApplicationEventType.NOTE && e.type() != ApplicationEventType.CONTACT_LOGGED).limit(20).map(AskService::event).toList());
        m.put("otherOpenings", tracker.openings(actor, applicationId));
        if (accessPolicy.has(actor, Capability.VIEW_INTERVIEWS)) {
            Map<UUID, Object> summaries = new LinkedHashMap<>();
            feedback.summaries(actor, applicationId).forEach(s -> summaries.put(s.interviewId(), s.visible()
                    ? Map.of("feedbackGiven", s.submitted(), "panel", s.panelSize(), "recommendations", s.recommendations())
                    : Map.of("feedbackGiven", s.submitted(), "panel", s.panelSize(), "recommendations", "hidden until you give yours")));
            m.put("interviews", interviews.forApplication(actor, applicationId).stream()
                    .map(i -> {
                        Map<String, Object> row = interview(i);
                        row.put("feedback", summaries.get(i.id()));
                        row.put("whoJoined", i.joined());
                        return row;
                    })
                    .toList());
        }
        m.put("tests", tests.latestSubmitted(List.of(applicationId)).stream()
                .map(t -> Map.of("test", t.title(), "percent", Objects.requireNonNullElse(t.percent(), 0),
                        "passed", Boolean.TRUE.equals(t.passed()), "passMark", t.passPercent(),
                        "submittedAt", String.valueOf(t.submittedAt())))
                .toList());
        try {
            var insight = insights.insight(actor, applicationId);
            Map<String, Object> resume = new LinkedHashMap<>();
            resume.put("status", insight.status());
            resume.put("fitPercent", insight.fitPercent());
            resume.put("headline", insight.headline());
            if (insight.profile() != null) {
                var p = insight.profile();
                resume.put("currentRole", p.currentRole());
                resume.put("experienceMonths", p.experienceMonths());
                resume.put("education", p.education());
                resume.put("graduationYear", p.graduationYear());
                resume.put("skills", p.skills());
                resume.put("strengths", p.strengths());
                resume.put("gaps", p.gaps());
                resume.put("requirements", p.requirements());
            }
            m.put("resume", resume);
        } catch (RuntimeException e) {
            m.put("resume", "No résumé reading");
        }
        return json(m);
    }

    private static Map<String, Object> event(EventResponse e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("at", e.createdAt());
        m.put("type", e.type());
        if (e.fromStage() != null) {
            m.put("from", e.fromStage().getLabel());
        }
        if (e.toStage() != null) {
            m.put("to", e.toStage().getLabel());
        }
        if (e.note() != null) {
            m.put("note", e.note());
        }
        m.put("by", e.actorEmail());
        return m;
    }

    private String openingProfiles(AppUser actor, UUID jobId) {
        allow(actor, Capability.VIEW_CANDIDATES, "candidates");
        Map<UUID, ApplicationResponse> byId = new LinkedHashMap<>();
        tracker.listApplications(actor, jobId).forEach(a -> byId.put(a.id(), a));
        var response = insights.insights(actor, jobId);
        List<Map<String, Object>> rows = response.insights().stream().map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            ApplicationResponse a = byId.get(s.applicationId());
            m.put("applicationId", s.applicationId());
            m.put("name", a == null ? null : a.name());
            m.put("stage", a == null ? null : a.stageLabel());
            m.put("fitPercent", s.fitPercent());
            m.put("headline", s.headline());
            m.put("skills", s.skills());
            m.put("experienceMonths", s.experienceMonths());
            m.put("graduationYear", s.graduationYear());
            m.put("requirementsMet", s.met() + " of " + s.total());
            return m;
        }).toList();
        return json(Map.of("jobId", jobId, "aiReading", response.available(), "profiles", rows,
                "candidatesWithoutProfile", Math.max(0, byId.size() - rows.size())));
    }

    private String listInterviews(AppUser actor, String when) {
        allow(actor, Capability.VIEW_INTERVIEWS, "interviews");
        Object rows = switch (when) {
            case "recent" -> feedback.recent(actor).stream().map(r -> {
                Map<String, Object> m = interview(r.interview());
                m.put("feedbackGiven", r.submitted());
                m.put("panel", r.panelSize());
                m.put("yoursDue", r.canSubmit() && !r.mineSubmitted());
                return m;
            }).toList();
            case "feedback_due" -> feedback.due(actor).stream().map(AskService::interview).toList();
            default -> interviews.upcoming(actor).stream().map(AskService::interview).toList();
        };
        return json(Map.of("when", when, "interviews", rows));
    }

    private static Map<String, Object> interview(InterviewResponse i) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("interviewId", i.id());
        m.put("applicationId", i.applicationId());
        m.put("jobId", i.jobId());
        m.put("candidate", i.candidateName());
        m.put("opening", i.jobTitle());
        m.put("startAt", i.startAt());
        m.put("endAt", i.endAt());
        m.put("interviewers", i.interviewers());
        m.put("status", i.status());
        if (i.cancelReason() != null) {
            m.put("cancelReason", i.cancelReason());
        }
        return m;
    }

    private String testResults(AppUser actor, String jobId) {
        allow(actor, Capability.MANAGE_JOBS, "tests");
        if (jobId == null) {
            return json(Map.of("newResults", tests.newResults(actor).stream().map(r -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("candidate", r.candidateName());
                m.put("applicationId", r.invite().applicationId());
                m.put("jobId", r.jobId());
                m.put("opening", r.jobTitle());
                m.put("test", r.invite().title());
                m.put("percent", r.invite().percent());
                m.put("passed", r.invite().passed());
                m.put("submittedAt", r.invite().submittedAt());
                return m;
            }).toList()));
        }
        UUID job = UUID.fromString(jobId);
        Map<UUID, String> names = new LinkedHashMap<>();
        tracker.listApplications(actor, job).forEach(a -> names.put(a.id(), a.name()));
        return json(Map.of("tests", tests.forJob(actor, job).stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("candidate", names.get(t.applicationId()));
            m.put("applicationId", t.applicationId());
            m.put("test", t.title());
            m.put("status", t.status());
            m.put("percent", t.percent());
            m.put("passed", t.passed());
            m.put("passMark", t.passPercent());
            m.put("sentAt", t.sentAt());
            m.put("submittedAt", t.submittedAt());
            return m;
        }).toList()));
    }

    private String followUps(AppUser actor, String filter, String jobId) {
        allow(actor, Capability.VIEW_CANDIDATES, "candidates");
        var board = workflow.board(actor, jobId == null ? null : UUID.fromString(jobId));
        var predicate = WorkflowService.FILTERS.getOrDefault(filter, WorkflowService.FILTERS.get("active"));
        List<Map<String, Object>> rows = board.rows().stream().filter(predicate).limit(MAX_LIST).map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("applicationId", r.applicationId());
            m.put("jobId", r.jobId());
            m.put("name", r.candidateName());
            m.put("opening", r.jobTitle());
            m.put("stage", r.stageLabel());
            m.put("inStageSince", r.inStageSince());
            m.put("lastContact", r.lastContact() == null ? "never contacted" : r.lastContact());
            m.put("contacts", r.contacts());
            m.put("waitingForOurReply", r.awaitingReply());
            m.put("test", r.test());
            m.put("interview", r.interview());
            m.put("sharedWithClient", r.client());
            m.put("documentsPending", r.documentsPending());
            m.put("nextStep", r.nextStep());
            return m;
        }).toList();
        return json(Map.of("filter", filter, "counts", board.counts(), "candidates", rows));
    }

    /** ASK-11: the same people in the same order as the table on Home (PIPE-72). */
    private String dayTable(AppUser actor, String whoActs, String jobId) {
        allow(actor, Capability.MANAGE_JOBS, "the progress of the day");
        Progress p = day.today(actor);
        List<DayPerson> found = java.util.stream.Stream.of(p.waiting(), p.others(), p.closest()).flatMap(x -> x.people().stream())
                .filter(x -> "ALL".equals(whoActs) || whoActs.equals(x.turn()))
                .filter(x -> jobId == null || jobId.equals(x.jobId().toString()))
                .sorted(NEAREST).toList();
        List<Map<String, Object>> rows = found.stream().limit(MAX_LIST).map(x -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("applicationId", x.applicationId());
            m.put("name", x.name());
            m.put("opening", x.jobTitle());
            m.put("status", x.status());
            m.put("action", x.next());
            m.put("whoActs", x.turn());
            if (x.step() != null) {
                m.put("step", x.step());
            }
            if (x.score() != null) {
                m.put("codingScore", x.score());
            }
            if (x.asked()) {
                m.put("wroteToUs", true);
            }
            if (!x.what().isEmpty()) {
                m.put("happened", x.what());
            }
            if (x.outcome() != null) {
                m.put("result", x.outcome());
            }
            if (x.starts() != null) {
                m.put("canStart", x.starts());
            }
            if (x.note() != null) {
                m.put("lastNote", cut(x.note().text(), 300));
            }
            m.put("since", x.since());
            return m;
        }).toList();
        return json(Map.of("day", p.day(), "count", found.size(), "people", rows, "today", Map.of("callsAndInterviewsHeld", p.calls(), "aiInterviewsTaken", p.aiInterviews(),
                "assignmentsSent", p.assignmentsSent(), "assignmentsHandedIn", p.handedIn(), "rejected", p.rejected())));
    }

    private static final Comparator<DayPerson> NEAREST = Comparator.comparingInt(DayPerson::distance)
            .thenComparing(x -> !"US".equals(x.turn())).thenComparing(x -> !x.asked())
            .thenComparing(DayPerson::score, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(DayPerson::since, Comparator.nullsLast(Comparator.naturalOrder()));

    private String colleagues(AppUser actor) {
        allow(actor, Capability.VIEW_CANDIDATES, "the team");
        return json(Map.of("colleagues", members.activeUsers().stream().filter(u -> !members.capabilitiesOf(u).isEmpty())
                .map(u -> Map.of("name", Objects.requireNonNullElse(u.getName(), u.getEmail()), "email", u.getEmail(),
                        "interviews", accessPolicy.has(u, Capability.VIEW_INTERVIEWS), "you", u.getEmail().equalsIgnoreCase(actor.getEmail()))).toList()));
    }

    private String recentActivity(AppUser actor) {
        allow(actor, Capability.VIEW_CANDIDATES, "candidates");
        return json(Map.of("activity", tracker.dashboard(actor).recentActivity().stream().map(e -> {
            Map<String, Object> m = event(e);
            m.put("candidate", e.candidateName());
            m.put("opening", e.jobTitle());
            m.put("applicationId", e.applicationId());
            return m;
        }).toList()));
    }

    // ---- helpers ----

    private String company() {
        return companies.findById(CompanyContext.resolve()).map(Company::getName).orElse("the company");
    }

    /** A lookup the asker can't do comes back as a plain message, not an audited denial. */
    private void allow(AppUser actor, Capability capability, String what) {
        if (!accessPolicy.has(actor, capability)) {
            throw new IllegalArgumentException("Not allowed: this person can't see " + what + " in the ATS.");
        }
    }

    private static <E extends Enum<E>> E choice(Class<E> of, Map<String, Object> input, String key) {
        String v = text(input, key);
        try {
            return v == null ? null : Enum.valueOf(of, v.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(key + ": unknown value " + v);
        }
    }

    private static Integer whole(Map<String, Object> input, String key) {
        String v = text(input, key);
        try {
            return v == null ? null : (int) Double.parseDouble(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " must be a number");
        }
    }

    private static String text(Map<String, Object> input, String key) {
        Object v = input.get(key);
        return v == null || !StringUtils.hasText(v.toString()) ? null : v.toString().strip();
    }

    private static UUID uuid(Map<String, Object> input, String key) {
        String v = text(input, key);
        if (v == null) {
            throw new IllegalArgumentException(key + " is required");
        }
        try {
            return UUID.fromString(v);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(key + " must be an id returned by another lookup");
        }
    }

    private AskConversation own(AppUser actor, UUID id) {
        return conversations.findByIdAndOwnerEmail(id, actor.getEmail())
                .orElseThrow(() -> new NotFoundException("Chat not found"));
    }

    private Conversation view(AskConversation c) {
        return new Conversation(c.getId(), c.getTitle(), read(c), c.getUpdatedAt());
    }

    static String title(String question) {
        String t = question.replaceAll("\\s+", " ").strip();
        return t.length() <= 60 ? t : t.substring(0, 57).replaceAll("\\s\\S*$", "") + "…";
    }

    private List<ChatMessage> read(AskConversation c) {
        try {
            return objectMapper.readValue(c.getMessagesJson(), new TypeReference<List<ChatMessage>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private String json(Object value) {
        return write(value);
    }

    private static String resource(String path) {
        try (InputStream in = AskService.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Missing " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
