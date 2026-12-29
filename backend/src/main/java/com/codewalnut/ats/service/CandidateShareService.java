package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AiInterviewVerdict;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.SharedAnswer;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.CandidateSearchDtos.Colleague;
import com.codewalnut.ats.dto.CandidateSearchDtos.Colleagues;
import com.codewalnut.ats.dto.CandidateSearchDtos.Found;
import com.codewalnut.ats.dto.CandidateSearchDtos.Search;
import com.codewalnut.ats.dto.CandidateSearchDtos.ShareRequest;
import com.codewalnut.ats.dto.CandidateSearchDtos.ShareResult;
import com.codewalnut.ats.dto.CandidateSearchDtos.SharedAnswerView;
import com.codewalnut.ats.dto.CandidateSearchDtos.Status;
import com.codewalnut.ats.dto.CandidateSearchDtos.View;
import com.codewalnut.ats.dto.CandidateSearchDtos.ViewKind;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.repository.SharedAnswerRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * PIPE-63, PIPE-64: what you see on Candidates as a PDF, and the same by email to colleagues who can see candidates themselves. There is
 * no public link: whoever opens the one in the email signs in and sees what their role allows.
 */
@Service
@RequiredArgsConstructor
public class CandidateShareService {

    /** link: where it opens in the app, from the app's address on. */
    public record Sheet(String fileName, byte[] bytes, String title, String link) {}

    private final AccessPolicy accessPolicy;
    private final CandidateSearchService search;
    private final OpeningDashboardService dashboards;
    private final CodeReviewService codeReviews;
    private final ResumeIntelligenceService insights;
    private final InterviewFeedbackService feedback;
    private final AskService ask;
    private final CandidateSheets sheets;
    private final ApplicationRepository applications;
    private final JobOpeningRepository jobs;
    private final SharedAnswerRepository sharedAnswers;
    private final Members members;
    private final MailClient mail;
    private final AuditService audit;
    private final ObjectMapper json;

    @Transactional(readOnly = true)
    public Sheet download(AppUser actor, View view, String base) {
        Sheet sheet = sheet(actor, view, base, Set.of());
        audit.record(actor, AuditAction.DOCUMENT_DOWNLOADED, view.applicationId() == null ? null : "Application", view.applicationId(),
                Map.of("kind", "CANDIDATES_" + view.kind()));
        return sheet;
    }

    /** to: the colleagues who get it too. */
    private Sheet sheet(AppUser actor, View v, String base, Set<AppUser> to) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        return switch (v.kind()) {
            case LIST -> list(actor, v.search() == null ? new Search(null, null, null, null, null, null, null) : v.search());
            case CANDIDATE -> candidate(actor, required(v.applicationId(), "applicationId"), to);
            case ANSWER -> answer(actor, v, base);
        };
    }

    private static UUID required(UUID id, String what) {
        if (id == null) {
            throw new IllegalArgumentException(what + " is required");
        }
        return id;
    }

    private Sheet list(AppUser actor, Search s) {
        String opening = s.jobId() == null ? null : jobs.findById(s.jobId()).orElseThrow(() -> new NotFoundException("Opening not found")).getTitle();
        UriComponentsBuilder link = UriComponentsBuilder.fromPath("candidates");
        Map<String, Object> asked = new LinkedHashMap<>();
        asked.put("q", s.q());
        asked.put("jobId", s.jobId());
        asked.put("step", s.step());
        asked.put("waitingOn", s.waitingOn());
        asked.put("status", s.status() == Status.ACTIVE ? null : s.status());
        asked.put("minScore", s.minScore());
        asked.put("quietDays", s.quietDays());
        asked.values().removeIf(java.util.Objects::isNull);
        asked.keySet().forEach(k -> link.queryParam(k, "{" + k + "}"));
        CandidateSearchService.First found = search.first(actor, s, null, CandidateSheets.MOST_ROWS);
        return new Sheet("Candidates.pdf", sheets.list(s, opening, found.rows(), found.total(), name(actor)), "Candidates: " + CandidateSheets.asked(s, opening).replace(" | ", ", "),
                link.encode().buildAndExpand(asked).toUriString());
    }

    private Sheet candidate(AppUser actor, UUID id, Set<AppUser> to) {
        Found f = search.one(actor, id);
        Application a = applications.findById(id).orElseThrow(() -> new NotFoundException("Candidate not found"));
        OpeningDashboardService.Data d = dashboards.load(Set.of(id));
        TakeHome h = OpeningDashboardService.coding(d, a);
        Summary code = h == null || !accessPolicy.has(actor, Capability.MANAGE_JOBS) ? null : codeReviews.summaries(List.of(h)).get(h.getId());
        return new Sheet("Candidate-" + f.name().replaceAll("[^\\p{L}\\p{N}]+", "-") + ".pdf",
                sheets.candidate(f, dashboards.journey(actor, id), said(a, d, notYetFor(actor, to, id)), resume(actor, id), code, name(actor)), f.name() + ", " + f.jobTitle(), "candidates/" + id);
    }

    /** Interviews one of the readers still owes feedback on: nobody reads the others' before giving their own. */
    private Set<UUID> notYetFor(AppUser actor, Set<AppUser> to, UUID id) {
        Set<UUID> out = new HashSet<>();
        Stream.concat(Stream.of(actor), to.stream()).flatMap(u -> feedback.summaries(u, id).stream()).filter(s -> !s.visible()).forEach(s -> out.add(s.interviewId()));
        return out;
    }

    private static List<CandidateSheets.Said> said(Application a, OpeningDashboardService.Data d, Set<UUID> notYet) {
        List<CandidateSheets.Said> all = new ArrayList<>();
        for (AssessmentInvite i : d.invites().getOrDefault(a.getId(), List.of())) {
            for (AiInterviewVerdict v : d.verdicts().getOrDefault(i.getId(), List.of())) {
                all.add(new CandidateSheets.Said(StringUtils.hasText(v.getReviewerName()) ? v.getReviewerName() : v.getReviewerEmail(), "AI interview", v.getDecision().label(),
                        v.getFeedback(), null, null, v.getCreatedAt()));
            }
        }
        d.coding().getOrDefault(a.getId(), List.of()).stream().filter(h -> h.getReviewedAt() != null).forEach(h -> all.add(new CandidateSheets.Said(
                h.getReviewedBy(), "Coding assignment", h.verdictLabel(), h.getReviewNotes(), null, null, h.getReviewedAt())));
        for (Interview i : d.interviews().values()) {
            for (InterviewFeedback f : notYet.contains(i.getId()) ? List.<InterviewFeedback>of() : d.feedback().getOrDefault(i.getId(), List.of())) {
                all.add(CandidateSheets.Said.of(f, i.getRound() == null ? "Interview" : i.getRound().getLabel()));
            }
        }
        all.sort(Comparator.comparing(CandidateSheets.Said::at, Comparator.nullsLast(Comparator.naturalOrder())));
        return all;
    }

    private CandidateSheets.Resume resume(AppUser actor, UUID id) {
        try {
            var read = insights.insight(actor, id);
            return !StringUtils.hasText(read.headline()) ? null
                    : new CandidateSheets.Resume(read.fitPercent(), read.headline(), read.profile() == null || read.profile().skills() == null ? List.of() : read.profile().skills());
        } catch (NotFoundException e) {
            return null; // no résumé was read
        }
    }

    private Sheet answer(AppUser actor, View v, String base) {
        SharedAnswerView a = v.sharedAnswerId() != null ? shared(actor, v.sharedAnswerId()) : latest(actor, required(v.conversationId(), "conversationId"));
        return new Sheet("Ask-AI-answer.pdf", sheets.answer(a.question(), a.answer(), a.sharedAt(), name(actor), base), "Ask AI: " + PayWords.leaveOutAmounts(a.question()), null);
    }

    /** The newest answer in one of your own chats; nobody else's can be opened. */
    private SharedAnswerView latest(AppUser actor, UUID conversationId) {
        var said = ask.get(actor, conversationId).messages();
        for (int i = said.size() - 1; i > 0; i--) {
            if ("assistant".equals(said.get(i).role())) {
                return new SharedAnswerView(null, said.get(i - 1).text(), said.get(i).text(), actor.getEmail(), said.get(i).at());
            }
        }
        throw new NotFoundException("There is no answer in this chat yet");
    }

    // ---- PIPE-64: sharing ----

    /** The people you can share with: active colleagues who can see candidates themselves. */
    @Transactional(readOnly = true)
    public Colleagues colleagues(AppUser actor) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        return new Colleagues(mayShareWith(actor).values().stream().map(u -> new Colleague(u.getEmail(), name(u)))
                .sorted(Comparator.comparing(Colleague::name, String.CASE_INSENSITIVE_ORDER)).toList(), mail.status().connected());
    }

    private Map<String, AppUser> mayShareWith(AppUser actor) {
        Map<String, AppUser> all = new LinkedHashMap<>();
        members.activeUsers().stream().filter(u -> u.isActive() && !u.getEmail().equalsIgnoreCase(actor.getEmail()) && accessPolicy.has(u, Capability.VIEW_CANDIDATES))
                .forEach(u -> all.put(u.getEmail().toLowerCase(Locale.ROOT), u));
        return all;
    }

    @Transactional
    public ShareResult share(AppUser actor, ShareRequest request, String base) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        Map<String, AppUser> allowed = mayShareWith(actor);
        Set<AppUser> to = new LinkedHashSet<>();
        for (String email : request.to()) {
            AppUser u = allowed.get(email.strip().toLowerCase(Locale.ROOT));
            if (u == null) {
                throw new IllegalArgumentException(email.strip() + " can't see candidates in ATS Grove, so nothing was sent. Choose someone from the list.");
            }
            to.add(u);
        }
        Sheet sheet = sheet(actor, request.view(), base, to);
        SharedAnswer copy = request.view().kind() == ViewKind.ANSWER ? keep(actor, request.view(), to.stream().map(AppUser::getEmail).toList()) : null;
        String link = base + (copy == null ? sheet.link() : "candidates?answer=" + copy.getId());
        var file = new MailClient.Attachment(sheet.fileName(), "application/pdf", sheet.bytes());
        List<String> sent = new ArrayList<>();
        List<String> notSent = new ArrayList<>();
        String problem = null;
        for (AppUser u : to) {
            try {
                mail.send(new MailClient.Email(u.getEmail(), subject(sheet.title()), body(actor, u, sheet.title(), link), List.of(file)));
                sent.add(u.getEmail());
            } catch (CalendarNotConnectedException e) {
                throw e; // the page asks to connect Google; nothing has gone yet
            } catch (CalendarException e) {
                notSent.add(u.getEmail());
                problem = e.getMessage();
            }
        }
        if (sent.isEmpty()) {
            throw new CalendarException(problem);
        }
        if (copy != null) {
            copy.setSharedWith(write(sent));
        }
        audit.record(actor, AuditAction.CANDIDATES_SHARED, request.view().applicationId() == null ? null : "Application", request.view().applicationId(),
                Map.of("kind", request.view().kind(), "with", sent));
        return new ShareResult(sent, notSent);
    }

    private SharedAnswer keep(AppUser actor, View v, List<String> with) {
        SharedAnswerView a = v.sharedAnswerId() != null ? shared(actor, v.sharedAnswerId()) : latest(actor, required(v.conversationId(), "conversationId"));
        return sharedAnswers.save(SharedAnswer.builder().question(PayWords.leaveOutAmounts(a.question())).answer(PayWords.leaveOutAmounts(a.answer())).sharedBy(actor.getEmail())
                .sharedWith(write(with)).createdAt(Instant.now()).build());
    }

    /** For those it was shared with and whoever shared it, while they can see candidates; for anyone else it doesn't exist. */
    @Transactional(readOnly = true)
    public SharedAnswerView shared(AppUser actor, UUID id) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        return sharedAnswers.findById(id)
                .filter(a -> a.getSharedBy().equalsIgnoreCase(actor.getEmail()) || read(a.getSharedWith()).stream().anyMatch(e -> e.equalsIgnoreCase(actor.getEmail())))
                .map(a -> new SharedAnswerView(a.getId(), a.getQuestion(), a.getAnswer(), members.activeUsers().stream()
                        .filter(u -> u.getEmail().equalsIgnoreCase(a.getSharedBy())).findFirst().map(CandidateShareService::name).orElse(a.getSharedBy()), a.getCreatedAt()))
                .orElseThrow(() -> new NotFoundException("This answer isn't there, or it wasn't shared with you"));
    }

    private static String subject(String title) {
        String one = title.replaceAll("\\s+", " ").strip();
        return one.length() <= 150 ? one : one.substring(0, 149).stripTrailing() + "…";
    }

    private static String body(AppUser from, AppUser to, String title, String link) {
        return "Hi " + name(to).split("\\s+")[0] + ",\n\n" + name(from) + " shared this with you from ATS Grove:\n" + title + "\n\nOpen it in ATS Grove: " + link
                + "\nSign in with Google as " + to.getEmail() + ".\n\nThe PDF with this email shows the same as it was on sending. It is for the hiring team only, so please don't forward it.\n\n"
                + "Regards,\n" + name(from) + "\n";
    }

    private static String name(AppUser u) {
        return StringUtils.hasText(u.getName()) ? u.getName().strip() : u.getEmail();
    }

    private String write(List<String> emails) {
        try {
            return json.writeValueAsString(emails);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<String> read(String emails) {
        try {
            return json.readValue(emails, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
