package com.codewalnut.ats.service;

import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Candidate;
import com.codewalnut.ats.domain.DailyUpdate;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.domain.UpdateRecipient;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.dto.DailyUpdateDtos.Recipient;
import com.codewalnut.ats.dto.DailyUpdateDtos.RecipientRequest;
import com.codewalnut.ats.dto.DailyUpdateDtos.RowRequest;
import com.codewalnut.ats.dto.DailyUpdateDtos.SaveRequest;
import com.codewalnut.ats.dto.DailyUpdateDtos.Update;
import com.codewalnut.ats.dto.DailyUpdateDtos.UpdateRow;
import com.codewalnut.ats.dto.DailyUpdateDtos.Updates;
import com.codewalnut.ats.dto.HomeDtos.DayNote;
import com.codewalnut.ats.dto.HomeDtos.DayPerson;
import com.codewalnut.ats.dto.HomeDtos.Progress;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.CandidateRepository;
import com.codewalnut.ats.repository.DailyUpdateRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.TakeHomeRepository;
import com.codewalnut.ats.repository.UpdateRecipientRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * PIPE-68: the daily updates by email. Each reader has a draft made from the progress of the day; somebody of the hiring team changes
 * it, looks at the email and sends it from their own Gmail. Nothing goes out by itself. A colleague hears about everyone; an agency
 * hears only about the candidates it sent, which is checked again when the email goes out.
 */
@Service
@RequiredArgsConstructor
public class DailyUpdateService {

    private static final DateTimeFormatter LONG_DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final Pattern ADDRESS = Pattern.compile("^[^@\\s,;<>\"()\\\\]+@[^@\\s,;<>\"()\\\\]+\\.[^@\\s,;<>\"()\\\\]+$");
    private static final Pattern COMPANY_FORM = Pattern.compile("(?i)[\\s,]+(corporation|corp|inc|ltd|limited|llc|pvt|private|technologies|solutions)\\b\\.?");
    /** How far ahead a meeting is still news, and how long somebody who is out stays in an agency's first update. */
    private static final Duration WEEK = Duration.ofDays(7);
    private static final int MOST = 200;

    private final AccessPolicy accessPolicy;
    private final Members members;
    private final DayProgressService progress;
    private final OpeningDashboardService dashboards;
    private final CodeReviewService codeReviews;
    private final TrackerService tracker;
    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final AssessmentInviteRepository invites;
    private final TakeHomeRepository takeHomes;
    private final InterviewRepository interviews;
    private final CandidateRepository candidates;
    private final UpdateRecipientRepository recipients;
    private final DailyUpdateRepository updates;
    private final MailClient mail;
    private final AuditService audit;
    private final ObjectMapper json;

    /** What is kept of an update. own: what somebody wrote about a candidate themselves, for the candidate's record. */
    private record Content(String subject, String intro, String closing, List<Kept> rows) {}

    private record Kept(UUID applicationId, String status, String next, String notes, String own) {}

    // ---- reading ----

    @Transactional(readOnly = true)
    public Updates today(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        LocalDate day = day();
        Map<UUID, DailyUpdate> saved = updates.findByDay(day).stream().collect(Collectors.toMap(DailyUpdate::getRecipientId, u -> u));
        List<UpdateRecipient> all = recipients.findByActiveTrueOrderByCreatedAtAsc();
        Progress now = all.stream().anyMatch(r -> !saved.containsKey(r.getId())) ? progress.today(actor) : null;
        return new Updates(day, mail.status().connected(), accessPolicy.has(actor, Capability.MANAGE_USERS), all.stream()
                .map(r -> saved.containsKey(r.getId()) ? view(r, saved.get(r.getId())) : draft(r, now, day)).toList());
    }

    private Update draft(UpdateRecipient r, Progress now, LocalDate day) {
        String intro = r.isEveryone() ? "Today we held " + count(now.calls(), "call or interview", "calls and interviews") + ", sent " + count(now.assignmentsSent(),
                "coding assignment", "coding assignments") + " and got " + now.handedIn() + " back. The table shows where each candidate stands and what is next."
                : "Here is where your candidates stand today and what is next.";
        String closing = updates.findFirstByRecipientIdAndSentAtNotNullOrderByDayDesc(r.getId()).map(u -> read(u).closing())
                .orElse(r.isEveryone() ? "" : "Please continue to share good profiles.");
        return new Update(view(r), (r.isEveryone() ? "Hiring update | " : "CodeWalnut | Candidate update | ") + LONG_DAY.format(day), intro, closing,
                rows(r, r.isEveryone() ? everyone(now) : theirs(r), inTracker(now)), 0, null, null, null, null, null);
    }

    private static String count(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    private static Map<UUID, DayPerson> inTracker(Progress now) {
        return Stream.concat(now.waiting().people().stream(), now.others().people().stream()).collect(Collectors.toMap(DayPerson::applicationId, p -> p, (x, y) -> x));
    }

    /** Who is in the progress of the day, then who was sent something today, then who has a meeting in the next days. */
    private List<Application> everyone(Progress now) {
        Set<UUID> ids = new LinkedHashSet<>();
        now.waiting().people().forEach(p -> ids.add(p.applicationId()));
        now.others().people().forEach(p -> ids.add(p.applicationId()));
        Instant from = now.day().atStartOfDay(DayProgressService.INDIA).toInstant();
        Set<UUID> besides = new LinkedHashSet<>(takeHomes.sentSince(from));
        invites.findBySentAtGreaterThanEqual(from).stream().filter(i -> i.getAssessment().getCategory() == Assessment.Category.INTERVIEW
                && i.getStatus() != AssessmentInvite.Status.CANCELLED).forEach(i -> besides.add(i.getApplication().getId()));
        Instant until = Instant.now().plus(WEEK);
        interviews.findByStatusAndEndAtAfterOrderByStartAtAsc(InterviewStatus.SCHEDULED, Instant.now()).stream().filter(i -> i.getStartAt().isBefore(until))
                .forEach(i -> besides.add(i.getApplication().getId()));
        besides.removeAll(ids);
        List<Application> more = ordered(besides).stream().filter(a -> !a.getStage().isExit()).toList();
        return Stream.concat(ordered(ids).stream(), more.stream()).limit(MOST).toList();
    }

    /** Everyone the agency sent who is still in the process, and who left it since the last update they got. */
    private List<Application> theirs(UpdateRecipient r) {
        Instant since = updates.findFirstByRecipientIdAndSentAtNotNullOrderByDayDesc(r.getId()).map(DailyUpdate::getSentAt).orElse(Instant.now().minus(WEEK));
        Set<UUID> moved = events.happenedTo(Set.of(ApplicationEventType.STAGE_CHANGED), since);
        return applications.findByCandidateAgencyId(r.getId()).stream().filter(a -> !a.getStage().isExit() || a.getStage() == Stage.ON_HOLD || moved.contains(a.getId()))
                .sorted(Comparator.comparing((Application a) -> a.getStage().isExit()).thenComparing(a -> a.getCandidate().getName(), String.CASE_INSENSITIVE_ORDER))
                .limit(MOST).toList();
    }

    private List<Application> ordered(Collection<UUID> ids) {
        Map<UUID, Application> all = byId(ids);
        return ids.stream().map(all::get).filter(Objects::nonNull).toList();
    }

    private Map<UUID, Application> byId(Collection<UUID> ids) {
        return ids.isEmpty() ? Map.of() : applications.findAllById(ids).stream().collect(Collectors.toMap(Application::getId, Function.identity()));
    }

    private List<UpdateRow> rows(UpdateRecipient r, List<Application> people, Map<UUID, DayPerson> tracked) {
        if (people.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now();
        Data d = dashboards.load(people.stream().map(Application::getId).collect(Collectors.toSet()));
        Map<UUID, Summary> scores = codeReviews.summaries(people.stream().map(a -> OpeningDashboardService.coding(d, a)).filter(h -> h != null && h.getSubmittedAt() != null).toList());
        Map<UUID, NextStep.Closed> closed = progress.closed(people, d, scores);
        return people.stream().map(a -> {
            DayPerson p = r.isEveryone() ? tracked.get(a.getId()) : null; // the same words as in the tracker
            List<String> next = p != null ? p.next() : NextStep.of(a, d, null, closed.get(a.getId()), now);
            return row(r, a, UpdateWords.status(a, d, !r.isEveryone(), now), r.isEveryone() ? UpdateWords.nextForColleague(next) : UpdateWords.nextForAgency(next),
                    r.isEveryone() ? facts(a, d, scores, p == null ? null : p.note()) : "");
        }).toList();
    }

    private static UpdateRow row(UpdateRecipient r, Application a, String status, String next, String notes) {
        Candidate c = a.getCandidate();
        return new UpdateRow(a.getId(), c.getName(), r.isEveryone() ? c.getPhone() : null, r.isEveryone() ? a.getJob().getTitle() : null, status, next, notes);
    }

    /** For a colleague: the scores there are, and the last note somebody of the team wrote. Without pay. */
    private static String facts(Application a, Data d, Map<UUID, Summary> scores, DayNote note) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        TakeHome h = OpeningDashboardService.coding(d, a);
        Summary code = h == null ? null : scores.get(h.getId());
        return Stream.of(ai == null || ai.getAiScore() == null ? "" : "AI interview " + ai.getAiScore() + " out of 100.",
                        code == null || code.score() == null ? "" : "Code " + code.total() + ".",
                        note == null ? "" : PayWords.leaveOutAmounts(note.text()).strip()).filter(s -> !s.isEmpty()).collect(Collectors.joining(" "));
    }

    private Update view(UpdateRecipient r, DailyUpdate u) {
        Content c = read(u);
        Map<UUID, Application> people = byId(c.rows().stream().map(Kept::applicationId).toList());
        List<UpdateRow> rows = c.rows().stream().filter(k -> people.containsKey(k.applicationId())).map(k -> row(r, people.get(k.applicationId()), k.status(), k.next(), k.notes())).toList();
        return new Update(view(r), c.subject(), c.intro(), c.closing(), rows, u.getRevision(), u.getSavedBy(), u.getSavedAt(), u.getSentBy(), u.getSentAt(),
                email(r, u, c, rows).html());
    }

    private UpdateEmail email(UpdateRecipient r, DailyUpdate u, Content c, List<UpdateRow> rows) {
        String from = u.getSentBy() == null ? u.getSavedBy() : u.getSentBy();
        return new UpdateEmail(r.getName(), nameOf(from), c.intro(), rows, c.closing());
    }

    private String nameOf(String email) {
        return members.activeUsers().stream().filter(m -> m.getEmail().equalsIgnoreCase(email) && StringUtils.hasText(m.getName())).map(m -> m.getName().strip()).findFirst().orElse(email);
    }

    private static Recipient view(UpdateRecipient r) {
        return new Recipient(r.getId(), r.getName(), r.getEmail(), r.copies(), r.isEveryone());
    }

    // ---- writing ----

    /** Keeps the update as it was changed. The email it makes is in the answer; nothing is sent. */
    @Transactional
    public Update save(AppUser actor, UUID recipientId, SaveRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        UpdateRecipient r = locked(recipientId);
        DailyUpdate u = updates.findByRecipientIdAndDay(r.getId(), day()).orElse(null);
        notSent(r, u);
        List<UUID> ids = request.rows().stream().map(RowRequest::applicationId).toList();
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("Somebody is in it twice");
        }
        Map<UUID, Application> people = byId(ids);
        if (people.size() != ids.size()) {
            throw new NotFoundException("Candidate not found");
        }
        Map<UUID, String> made = r.isEveryone() ? rows(r, List.copyOf(people.values()), inTracker(progress.today(actor))).stream()
                .collect(Collectors.toMap(UpdateRow::applicationId, UpdateRow::notes)) : Map.of();
        Content c = new Content(request.subject().strip(), text(request.intro()), text(request.closing()), request.rows().stream()
                .map(k -> new Kept(k.applicationId(), text(k.status()), text(k.next()), text(k.notes()), own(text(k.notes()), made.get(k.applicationId())))).toList());
        allowed(r, c, people);
        if (u == null) {
            u = DailyUpdate.builder().recipientId(r.getId()).day(day()).build();
        }
        u.setContent(write(c));
        u.setRevision(u.getRevision() + 1);
        u.setSavedBy(actor.getEmail());
        u.setSavedAt(Instant.now());
        return view(r, updates.save(u));
    }

    /** What was added to the notes the tracker gave; null: nothing, or it is an agency's. */
    private static String own(String notes, String made) {
        if (made == null || notes.isEmpty() || notes.equals(made)) {
            return null;
        }
        String more = notes.startsWith(made) ? notes.substring(made.length()).strip() : notes;
        return more.isEmpty() ? null : more;
    }

    /** Forgets what was changed, so the update is made from the tracker again. */
    @Transactional
    public void startAgain(AppUser actor, UUID recipientId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        UpdateRecipient r = locked(recipientId);
        updates.findByRecipientIdAndDay(r.getId(), day()).ifPresent(u -> {
            notSent(r, u);
            updates.delete(u);
        });
    }

    /** Sends the update that was looked at, once. What somebody wrote about a candidate for a colleague is also kept on the candidate's record. */
    @Transactional
    public Update send(AppUser actor, UUID recipientId, int revision) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        UpdateRecipient r = locked(recipientId);
        DailyUpdate u = updates.findByRecipientIdAndDay(r.getId(), day()).orElseThrow(() -> new ConflictException("Look at the email first, then send it."));
        notSent(r, u);
        if (u.getRevision() != revision) {
            throw new ConflictException("Somebody changed this update in the meantime. Nothing was sent; look at it again.");
        }
        Content c = read(u);
        Map<UUID, Application> people = byId(c.rows().stream().map(Kept::applicationId).toList());
        readers(r);
        allowed(r, c, people);
        u.setSentBy(actor.getEmail());
        u.setSentAt(Instant.now());
        List<UpdateRow> rows = c.rows().stream().filter(k -> people.containsKey(k.applicationId())).map(k -> row(r, people.get(k.applicationId()), k.status(), k.next(), k.notes())).toList();
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Nobody is in this update, so nothing was sent.");
        }
        UpdateEmail email = email(r, u, c, rows);
        c.rows().stream().filter(k -> r.isEveryone() && k.own() != null && people.containsKey(k.applicationId())).forEach(k -> tracker.addNote(actor, k.applicationId(), k.own()));
        updates.saveAndFlush(u);
        mail.send(new MailClient.Email(r.getEmail(), c.subject(), email.text(), List.of(), r.copies(), email.html()));
        audit.record(actor, AuditAction.DAILY_UPDATE_SENT, "UpdateRecipient", r.getId(), Map.of("candidates", rows.size(), "everyone", r.isEveryone()));
        return view(r, u);
    }

    private static void notSent(UpdateRecipient r, DailyUpdate u) {
        if (u != null && u.getSentAt() != null) {
            throw new ConflictException("Today's update already went to " + r.getName() + ".");
        }
    }

    /** An agency reads about its own candidates only, and neither about pay nor who the client is. */
    private static void allowed(UpdateRecipient r, Content c, Map<UUID, Application> people) {
        if (r.isEveryone()) {
            return;
        }
        for (Application a : people.values()) {
            if (!r.getId().equals(a.getCandidate().getAgencyId())) {
                throw new ConflictException(a.getCandidate().getName() + " didn't come from " + r.getName() + ". Leave them out of this update.");
            }
        }
        String all = Stream.concat(Stream.of(c.subject(), c.intro(), c.closing()), c.rows().stream().flatMap(k -> Stream.of(k.status(), k.next(), k.notes())))
                .collect(Collectors.joining("\n"));
        if (PayWords.in(all)) {
            throw new IllegalArgumentException("This says something about pay. Take it out: an agency doesn't read about pay.");
        }
        people.values().stream().map(a -> a.getJob().getClient()).filter(Objects::nonNull).map(client -> COMPANY_FORM.matcher(client.getName()).replaceAll("").strip())
                .filter(name -> !name.isEmpty() && Pattern.compile("(?<!\\w)" + Pattern.quote(name) + "(?!\\w)", Pattern.CASE_INSENSITIVE).matcher(all).find()).findFirst().ifPresent(name -> {
                    throw new IllegalArgumentException("This names the client, " + name + ". Take it out: an agency doesn't hear who the client is.");
                });
    }

    // ---- who gets one ----

    @Transactional
    public Recipient addReader(AppUser actor, RecipientRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_USERS);
        String email = address(request.email());
        if (recipients.findByActiveTrueOrderByCreatedAtAsc().stream().anyMatch(r -> r.getEmail().equals(email))) {
            throw new ConflictException(email + " gets an update already.");
        }
        UpdateRecipient r = UpdateRecipient.builder().everyone(request.everyone()).active(true).createdBy(actor.getEmail()).createdAt(Instant.now()).build();
        return save(actor, r, request, email);
    }

    /** Whether they hear about everyone stays as it was: a colleague never turns into an agency, nor the other way round. */
    @Transactional
    public Recipient changeReader(AppUser actor, UUID id, RecipientRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_USERS);
        UpdateRecipient r = locked(id);
        String email = address(request.email());
        if (r.isEveryone() != request.everyone()) {
            throw new IllegalArgumentException("Remove them and add them again to change which candidates they hear about.");
        }
        if (recipients.findByActiveTrueOrderByCreatedAtAsc().stream().anyMatch(o -> !o.getId().equals(id) && o.getEmail().equals(email))) {
            throw new ConflictException(email + " gets an update already.");
        }
        return save(actor, r, request, email);
    }

    private Recipient save(AppUser actor, UpdateRecipient r, RecipientRequest request, String email) {
        r.setName(request.name().strip());
        r.setEmail(email);
        List<String> cc = request.cc() == null ? List.of() : request.cc().stream().filter(StringUtils::hasText).map(DailyUpdateService::address).filter(a -> !a.equals(email)).distinct().toList();
        r.setCopyTo(cc.isEmpty() ? null : String.join(",", cc));
        readers(r);
        UpdateRecipient saved = recipients.save(r);
        audit.record(actor, AuditAction.UPDATE_READER_SAVED, "UpdateRecipient", saved.getId(), Map.of("everyone", saved.isEveryone()));
        return view(saved);
    }

    /** Their candidates stay marked as sent by them. */
    @Transactional
    public void removeReader(AppUser actor, UUID id) {
        accessPolicy.require(actor, Capability.MANAGE_USERS);
        UpdateRecipient r = locked(id);
        r.setActive(false);
        audit.record(actor, AuditAction.UPDATE_READER_REMOVED, "UpdateRecipient", id, Map.of());
    }

    /** An update about everyone has names, phones and scores: only colleagues who can see candidates get or are copied on it. */
    private void readers(UpdateRecipient r) {
        if (!r.isEveryone()) {
            return;
        }
        Set<String> may = members.activeUsers().stream().filter(m -> m.isActive() && accessPolicy.has(m, Capability.VIEW_CANDIDATES)).map(m -> m.getEmail().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        Stream.concat(Stream.of(r.getEmail()), r.copies().stream()).filter(e -> !may.contains(e)).findFirst().ifPresent(e -> {
            throw new IllegalArgumentException(e + " can't see candidates in ATS Grove, so they can't get an update about everyone.");
        });
    }

    private static String address(String email) {
        String one = email.strip().toLowerCase(Locale.ROOT);
        if (one.length() > 254 || !ADDRESS.matcher(one).matches()) {
            throw new IllegalArgumentException(one + " isn't an email address");
        }
        return one;
    }

    /** This agency sent the candidate. They belong to one agency only, so nobody hears about somebody else's. */
    @Transactional
    public UpdateRow addCandidate(AppUser actor, UUID recipientId, UUID applicationId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        UpdateRecipient r = locked(recipientId);
        Application a = applications.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found"));
        if (!r.isEveryone()) {
            Candidate c = a.getCandidate();
            if (c.getAgencyId() != null && !c.getAgencyId().equals(r.getId())) {
                String other = recipients.findById(c.getAgencyId()).map(UpdateRecipient::getName).orElse("another agency");
                throw new ConflictException(c.getName() + " came from " + other + ". Press “Not theirs” in that update first.");
            }
            agency(actor, c, r.getId());
        }
        return rows(r, List.of(a), r.isEveryone() ? inTracker(progress.today(actor)) : Map.of()).getFirst();
    }

    @Transactional
    public void removeCandidate(AppUser actor, UUID recipientId, UUID applicationId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        UpdateRecipient r = locked(recipientId);
        Candidate c = applications.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found")).getCandidate();
        if (r.getId().equals(c.getAgencyId())) {
            agency(actor, c, null);
        }
    }

    private void agency(AppUser actor, Candidate c, UUID agency) {
        if (!Objects.equals(c.getAgencyId(), agency)) {
            c.setAgencyId(agency);
            candidates.save(c);
            audit.record(actor, AuditAction.CANDIDATE_AGENCY_SET, "Candidate", c.getId(), agency == null ? Map.of() : Map.of("agency", agency));
        }
    }

    private UpdateRecipient locked(UUID id) {
        return recipients.findForChange(id).filter(UpdateRecipient::isActive).orElseThrow(() -> new NotFoundException("Nobody gets this update"));
    }

    private static LocalDate day() {
        return LocalDate.now(DayProgressService.INDIA);
    }

    private static String text(String s) {
        return s == null ? "" : s.replace("\r\n", "\n").strip();
    }

    private String write(Content c) {
        try {
            return json.writeValueAsString(c);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private Content read(DailyUpdate u) {
        try {
            return json.readValue(u.getContent(), Content.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
