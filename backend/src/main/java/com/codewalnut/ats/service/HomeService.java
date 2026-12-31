package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.OfferStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.FeedbackDtos.RecentInterview;
import com.codewalnut.ats.dto.HomeDtos.Group;
import com.codewalnut.ats.dto.HomeDtos.Home;
import com.codewalnut.ats.dto.HomeDtos.Todo;
import com.codewalnut.ats.dto.InterviewDtos.InterviewResponse;
import com.codewalnut.ats.dto.MessageDtos.InboxItem;
import com.codewalnut.ats.dto.OfferDtos.OfferList;
import com.codewalnut.ats.dto.OfferDtos.OfferRow;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * PIPE-56: "What needs you today": the work waiting for this person, by what their roles let them do, most urgent first.
 * Each part comes from the service that owns it, so nobody sees more here than on the page it links to. No pay.
 */
@Service
@RequiredArgsConstructor
public class HomeService {

    private static final int SHOWN = 5;
    /** Decisions about people the hiring team already sees one by one at the start of their day (PIPE-59). */
    private static final Set<String> SEEN_BY_PERSON = Set.of("SELECT_NOT_MOVED", "WINDOWS_GIVEN", "CODING_TO_REVIEW");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);

    private final AccessPolicy accessPolicy;
    private final InterviewService interviews;
    private final InterviewFeedbackService feedback;
    private final HrRounds hrRounds;
    private final AiReviewService aiReviews;
    private final TakeHomeService takeHomes;
    private final OfferService offers;
    private final HiringBriefService briefs;
    private final MessageService messages;

    @Transactional(readOnly = true)
    public Home home(AppUser actor) {
        accessPolicy.require(actor, Capability.VIEW_DASHBOARD);
        List<Group> groups = new ArrayList<>();
        List<RecentInterview> held = accessPolicy.has(actor, Capability.MANAGE_JOBS) && accessPolicy.has(actor, Capability.VIEW_INTERVIEWS)
                ? feedback.recent(actor) : List.of();
        if (accessPolicy.has(actor, Capability.VIEW_INTERVIEWS)) {
            boolean team = accessPolicy.has(actor, Capability.MANAGE_JOBS);
            add(groups, "INTERVIEWS", (team ? "Interviews" : "Your interviews") + " today and tomorrow", interviews(actor, team), "/interviews");
            // PIPE-65: the hiring team says how these went in the progress of the day.
            Set<UUID> tracked = held.stream()
                    .filter(r -> r.submitted() == 0 && !r.settled() && DayProgressService.tracked(r.interview().endAt(), Instant.now()))
                    .map(r -> r.interview().id()).collect(Collectors.toSet());
            add(groups, "FEEDBACK", "Your feedback is due", feedback.due(actor).stream().filter(i -> !tracked.contains(i.id())).map(i -> new Todo(i.candidateName(), about(i),
                    "/interviews/" + i.id() + "/feedback", "Give feedback")).toList(), "/interviews");
        }
        if (!held.isEmpty()) {
            // INT-55: they took place, and nobody said how they went; what waits for this person's own feedback is above, and the last days' in the progress of the day.
            add(groups, "RESULTS", "How did these go? Nobody has said yet", held.stream()
                    .filter(r -> r.submitted() < r.panelSize() && !r.settled() && !(r.onPanel() && !r.mineSubmitted())
                            && r.interview().endAt().isBefore(Instant.now()) && !DayProgressService.tracked(r.interview().endAt(), Instant.now()))
                    .map(r -> new Todo(r.interview().candidateName(), about(r.interview()), "/interviews", "Say how it went")).toList(), "/interviews");
        }
        if (accessPolicy.has(actor, Capability.APPROVE_OFFERS) || accessPolicy.has(actor, Capability.MANAGE_OFFERS)) {
            offers(actor, groups);
        }
        if (accessPolicy.has(actor, Capability.RUN_HR_ROUNDS)) {
            add(groups, "HR_ROUNDS", "Book the HR round", hrRounds.toBook(actor).stream().map(r -> new Todo(r.candidateName(),
                    r.jobTitle() + " · accepted by " + String.join(", ", r.acceptedBy()), "/interviews", "Book it")).toList(), "/interviews");
        }
        if (accessPolicy.has(actor, Capability.REVIEW_AI_INTERVIEWS)) {
            add(groups, "AI_REVIEWS", "AI interviews to review", aiReviews.queue(actor).interviews().stream()
                    .filter(r -> r.assignedToMe() && r.mine() == null)
                    .map(r -> new Todo(r.candidateName(), r.jobTitle(), "/ai-reviews/" + r.inviteId(), "Review")).toList(), "/reviews");
        }
        add(groups, "CODING_REVIEWS", "Coding assignments to review", takeHomes.waitingFor(actor), codingPage(actor));
        if (accessPolicy.has(actor, Capability.MESSAGE_CANDIDATES)) {
            add(groups, "REPLIES", "Waiting for a reply", messages.inbox(actor).stream().filter(InboxItem::awaitingReply)
                    .map(m -> new Todo(m.candidateName(), m.jobTitle() + " · " + m.preview(), "/candidates/" + m.applicationId() + "?tab="
                            + m.channel().name().toLowerCase(Locale.ROOT), "Reply")).toList(), "/messages");
        }
        if (accessPolicy.has(actor, Capability.MANAGE_JOBS) && accessPolicy.has(actor, Capability.VIEW_REPORTS)) {
            add(groups, "DECISIONS", "Decisions for the hiring team", briefs.brief(actor).decisions().stream()
                    .filter(d -> !SEEN_BY_PERSON.contains(d.kind())).map(d -> new Todo(d.title(), d.detail(), d.link(), "Open")).toList(), "/reports");
        }
        return new Home(groups);
    }

    /** The hiring team sees everyone's, with who holds them; other people only their own. */
    private List<Todo> interviews(AppUser actor, boolean team) {
        String me = actor.getEmail().toLowerCase(Locale.ROOT);
        LocalDate today = LocalDate.now(INDIA);
        return interviews.upcoming(actor).stream()
                .filter(i -> team || i.interviewers().stream().anyMatch(me::equalsIgnoreCase))
                .filter(i -> !i.startAt().atZone(INDIA).toLocalDate().isAfter(today.plusDays(1)))
                .map(i -> new Todo(i.candidateName(), (i.startAt().atZone(INDIA).toLocalDate().isAfter(today) ? "Tomorrow, " : "Today, ")
                        + TIME.format(i.startAt().atZone(INDIA)) + " · " + kind(i) + " · " + i.jobTitle()
                        + (team && !i.interviewers().isEmpty() ? " · with " + with(i, me) : ""), "/interviews/" + i.id() + "/feedback", "Open"))
                .toList();
    }

    private static String with(InterviewResponse i, String me) {
        return i.interviewers().stream().map(e -> me.equalsIgnoreCase(e) ? "you" : e.split("@")[0]).collect(Collectors.joining(", "));
    }

    private void offers(AppUser actor, List<Group> groups) {
        OfferList all = offers.list(actor);
        add(groups, "OFFER_APPROVALS", "Offers to approve", all.offers().stream().filter(OfferRow::canDecide)
                .map(o -> offer(o, "Review the offer")).toList(), "/offers");
        if (all.canMake()) {
            List<Todo> mine = new ArrayList<>(all.toMake().stream()
                    .map(m -> new Todo(m.candidateName(), m.openingTitle() + " · HR round accepted", "/offers", "Make the offer")).toList());
            all.offers().stream().filter(o -> "HR".equals(o.waitingOn()) || o.overdue())
                    .map(o -> offer(o, o.status() == OfferStatus.APPROVED ? "Send it" : "Open")).forEach(mine::add);
            add(groups, "OFFERS", "Offers", mine, "/offers");
        }
    }

    private static Todo offer(OfferRow o, String action) {
        return new Todo(o.candidateName(), o.openingTitle() + " · " + o.statusLabel() + " · joins " + DAY.format(o.joiningDate()),
                "/offers/" + o.id(), action);
    }

    private String codingPage(AppUser actor) {
        return accessPolicy.has(actor, Capability.REVIEW_AI_INTERVIEWS) ? "/reviews?show=coding" : "/coding-assignments";
    }

    private static String kind(InterviewResponse i) {
        return i.round() == null ? "Interview" : i.round().getLabel();
    }

    private static String about(InterviewResponse i) {
        return kind(i) + " · " + i.jobTitle() + " · " + WHEN.format(i.startAt().atZone(INDIA));
    }

    private static void add(List<Group> groups, String kind, String title, List<Todo> items, String more) {
        if (!items.isEmpty()) {
            groups.add(new Group(kind, title, items.size(), items.size() > SHOWN ? List.copyOf(items.subList(0, SHOWN)) : items, more));
        }
    }
}
