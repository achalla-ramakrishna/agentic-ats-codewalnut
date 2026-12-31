package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarClient.Guest;
import com.codewalnut.ats.client.CalendarClient.Meeting;
import com.codewalnut.ats.client.MeetRecords;
import com.codewalnut.ats.config.AuthProperties;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEvent;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.Candidate;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.dto.HiringSyncDtos.Change;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.InterviewRequestRepository;
import com.codewalnut.ats.security.Members;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * INT-55: interviews someone booked in Google Calendar by hand, kept here as they are there: booked, moved, cancelled, declined, and
 * who joined the call. It reads the calendar and never writes to it, and nobody is emailed. How an interview went stays for a person
 * to say.
 */
@Component
@RequiredArgsConstructor
class CalendarInterviews {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);
    private static final Pattern NOT_HIRING = Pattern.compile("\\b(induction|onboarding|joining|orientation|documentation)\\b");
    private static final Pattern CALL = Pattern.compile("\\b(15[ -]?min\\w*|intro|introductory|introduction|coffee chat|screening)\\b");
    private static final Pattern HR = Pattern.compile("(?<!\\d)(?<!\\d )\\b(hr|human resources?)\\b");
    private static final String BOOKED = " booked in Google Calendar";
    /** A meeting with more candidates than this is a group session, not an interview. */
    private static final int GROUP = 3;

    private final InterviewRepository interviews;
    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final InterviewRequestRepository requests;
    private final CandidateMatch match;
    private final TrackerService tracker;
    private final Members members;
    private final AuthProperties auth;

    /** Brings the interviews of one meeting up to date. */
    @Transactional
    List<Change> apply(AppUser actor, Meeting m, Instant now) {
        List<Interview> known = interviews.findByCalendarEventId(m.id());
        List<Change> changes = new ArrayList<>();
        if (m.cancelled()) {
            known.forEach(i -> cancelled(actor, i, m, changes));
            return changes;
        }
        record Invited(Candidate candidate, Guest guest) {}
        List<Invited> invited = m.guests().stream().map(g -> new Invited(match.candidate(g.email()), g)).filter(x -> x.candidate() != null).toList();
        if (invited.isEmpty() || invited.size() > GROUP) {
            return changes;
        }
        for (Invited x : invited) {
            Interview i = known.stream().filter(k -> k.getApplication().getCandidate().getId().equals(x.candidate().getId())).findFirst()
                    .orElseGet(() -> sameTime(x.candidate(), m));
            if (i == null) {
                i = found(actor, x.candidate(), x.guest(), m, now, changes);
            } else {
                follow(actor, i, m, now, changes);
            }
            if (i != null) {
                answered(actor, i, x.guest().response(), now, changes);
            }
        }
        return changes;
    }

    /** One that was recorded here by hand, or booked here from someone else's calendar: the same candidate at the same time. */
    private Interview sameTime(Candidate candidate, Meeting m) {
        List<UUID> ids = match.applications(candidate).stream().map(Application::getId).toList();
        Interview i = ids.isEmpty() ? null : interviews.findByApplicationIdIn(ids).stream()
                .filter(x -> x.getStatus() == InterviewStatus.SCHEDULED && Duration.between(x.getStartAt(), m.start()).abs().compareTo(Duration.ofMinutes(45)) <= 0).findFirst().orElse(null);
        if (i != null && i.getCalendarEventId() == null) {
            i.setCalendarEventId(m.id());
            i.setStartAt(m.start());
            i.setEndAt(m.end());
            i.setCalendarLink(cut(m.htmlLink(), 1000));
            i.setMeetLink(cut(m.meetLink(), 500));
        }
        return i;
    }

    private Interview found(AppUser actor, Candidate candidate, Guest guest, Meeting m, Instant now, List<Change> changes) {
        String title = StringUtils.hasText(m.title()) ? m.title().strip() : "Meeting";
        boolean over = !m.end().isAfter(now);
        Application app = CandidateMatch.best(match.applications(candidate), title);
        if (app == null || NOT_HIRING.matcher(title.toLowerCase(Locale.ROOT)).find()
                || app.getStage().current() == Stage.JOINED || app.getStage().current() == Stage.OFFER_SENT
                || (over && (app.getStage().isExit() || "declined".equals(guest.response())))) {
            return null;
        }
        List<String> interviewers = interviewers(m);
        InterviewRound round = round(title, Duration.between(m.start(), m.end()), interviewers);
        Interview i = interviews.save(Interview.builder().application(app).title(cut(title, 200)).round(round).startAt(m.start()).endAt(m.end())
                .timeZone(zone(m.timeZone()).getId()).interviewerEmails(interviewers.isEmpty() ? null : cut(String.join(",", interviewers), 2600))
                .status(InterviewStatus.SCHEDULED).meetLink(cut(m.meetLink(), 500)).calendarEventId(m.id()).calendarLink(cut(m.htmlLink(), 1000))
                .organizerEmail(m.organizer() == null ? actor.getEmail() : m.organizer()).fromCalendar(true).build());
        history(actor, i, ApplicationEventType.INTERVIEW_SCHEDULED, "In Google Calendar: " + title + ", " + when(i, m.start()), !over);
        if (round != InterviewRound.SCREENING && app.getStage().current() == Stage.SOURCED) {
            tracker.recordStage(actor, app, Stage.SELECTED_FOR_INTERVIEW, round.getLabel() + BOOKED);
        }
        changes.add(Change.of("INTERVIEW", candidate.getName() + ": " + round.getLabel() + (over ? " was on " : " booked for ") + when(i, m.start())
                + ".", app.getId()));
        return i;
    }

    /** One we know: its time and link, and its guests when it was booked in the calendar. */
    private void follow(AppUser actor, Interview i, Meeting m, Instant now, List<Change> changes) {
        if (i.getStatus() == InterviewStatus.CANCELLED || !m.id().equals(i.getCalendarEventId())) {
            return;
        }
        if (!i.getStartAt().equals(m.start()) || !i.getEndAt().equals(m.end())) {
            boolean moved = !i.getStartAt().equals(m.start());
            String before = when(i, i.getStartAt());
            i.setStartAt(m.start());
            i.setEndAt(m.end());
            i.setJoined(null);
            if (moved) {
                history(actor, i, ApplicationEventType.INTERVIEW_MOVED, "Moved in Google Calendar from " + before + " to " + when(i, m.start()), true);
                changes.add(Change.of("INTERVIEW", i.getApplication().getCandidate().getName() + ": " + label(i) + " moved from " + before + " to "
                        + when(i, m.start()) + ".", i.getApplication().getId()));
            }
        }
        if (m.meetLink() != null) {
            i.setMeetLink(cut(m.meetLink(), 500));
        }
        if (i.isFromCalendar()) {
            List<String> interviewers = interviewers(m);
            i.setInterviewerEmails(interviewers.isEmpty() ? null : cut(String.join(",", interviewers), 2600));
            named(actor, i, changes);
        }
        interviews.save(i);
    }

    /** Every in person interview found in the calendar that is a call of the hiring team becomes one, however long ago it was. */
    @Transactional
    List<Change> calls(AppUser actor) {
        List<Change> changes = new ArrayList<>();
        interviews.findByFromCalendarTrueAndRound(InterviewRound.IN_PERSON).forEach(i -> named(actor, i, changes));
        return changes;
    }

    /** The round follows who takes the meeting, and so does the stage when only the meeting had moved it. */
    private void named(AppUser actor, Interview i, List<Change> changes) {
        InterviewRound round = round(i.getTitle(), Duration.between(i.getStartAt(), i.getEndAt()), i.interviewers());
        if (round == i.getRound()) {
            return;
        }
        String text = StepNotes.MEETING + when(i, i.getStartAt()) + " is the " + OpeningDashboardService.roundName(round) + StepNotes.ANOTHER_ROUND
                + OpeningDashboardService.roundName(i.getRound()) + ".";
        i.setRound(round);
        interviews.save(i);
        Application app = i.getApplication();
        history(actor, i, ApplicationEventType.NOTE, text, false);
        if (round == InterviewRound.SCREENING) {
            if (app.getStage() == Stage.SELECTED_FOR_INTERVIEW && !interviewed(app)) {
                events.findByApplicationIdOrderByCreatedAtDesc(app.getId()).stream().filter(e -> e.getToStage() != null).findFirst()
                        .filter(e -> e.getToStage() == Stage.SELECTED_FOR_INTERVIEW && e.getFromStage() != null
                                && e.getNote() != null && e.getNote().endsWith(BOOKED))
                        .ifPresent(e -> tracker.recordStage(actor, app, e.getFromStage(), "It was the " + OpeningDashboardService.roundName(round)));
            }
        } else if (app.getStage().current() == Stage.SOURCED) {
            tracker.recordStage(actor, app, Stage.SELECTED_FOR_INTERVIEW, round.getLabel() + BOOKED);
        }
        changes.add(Change.of("INTERVIEW", app.getCandidate().getName() + ": " + text, app.getId()));
    }

    /** They have, or were asked for times for, an interview that isn't the 15 min call. */
    private boolean interviewed(Application app) {
        return interviews.findByApplicationIdIn(List.of(app.getId())).stream()
                .anyMatch(x -> x.getStatus() != InterviewStatus.CANCELLED && x.getRound() != InterviewRound.SCREENING)
                || requests.findByApplicationIdIn(List.of(app.getId())).stream()
                .anyMatch(r -> !InterviewRequest.CANCELLED.equals(r.getStatus()) && r.getRound() != InterviewRound.SCREENING);
    }

    private void answered(AppUser actor, Interview i, String reply, Instant now, List<Change> changes) {
        if (reply == null || reply.equals(i.getCandidateReply()) || i.getStatus() == InterviewStatus.CANCELLED) {
            return;
        }
        i.setCandidateReply(cut(reply, 20));
        interviews.save(i);
        if ("declined".equals(reply) && i.getEndAt().isAfter(now)) {
            String text = "declined the invitation to the " + label(i) + " on " + when(i, i.getStartAt()) + ".";
            history(actor, i, ApplicationEventType.NOTE, "They " + text, true);
            changes.add(Change.of("DECLINED", i.getApplication().getCandidate().getName() + " " + text, i.getApplication().getId()));
        }
    }

    private void cancelled(AppUser actor, Interview i, Meeting m, List<Change> changes) {
        // Removed from the calendar after it took place: that says nothing about the interview.
        if (i.getStatus() == InterviewStatus.CANCELLED || (m.changedAt() != null && m.changedAt().isAfter(i.getEndAt()))) {
            return;
        }
        i.setStatus(InterviewStatus.CANCELLED);
        i.setCancelReason("Cancelled in Google Calendar");
        i.setCancelledAt(m.changedAt() == null ? Instant.now() : m.changedAt());
        interviews.save(i);
        history(actor, i, ApplicationEventType.INTERVIEW_CANCELLED, i.getTitle() + ", " + when(i, i.getStartAt())
                + ". Cancelled in Google Calendar", true);
        changes.add(Change.of("INTERVIEW", i.getApplication().getCandidate().getName() + ": " + label(i) + " on " + when(i, i.getStartAt())
                + " was cancelled.", i.getApplication().getId()));
    }

    /** Keeps who joined the call. ours: the connected account organised it, so no record means nobody came. */
    @Transactional
    Change joined(UUID interviewId, List<MeetRecords.Person> people, boolean ours) {
        Interview i = interviews.findById(interviewId).orElse(null);
        if (i == null || (people.isEmpty() && !ours)) {
            return null;
        }
        String text = people.isEmpty() ? Interview.NOBODY_JOINED
                : people.stream().map(p -> p.name() + " (" + Math.max(1, p.stayed().toMinutes()) + " min)").collect(Collectors.joining(", "));
        i.setJoined(cut(text, 1000));
        interviews.save(i);
        return Change.of("JOINED", i.getApplication().getCandidate().getName() + ", " + label(i) + " on " + when(i, i.getStartAt()) + ": "
                + (people.isEmpty() ? "nobody joined the Google Meet." : "joined by " + text + "."), i.getApplication().getId());
    }

    /**
     * The colleagues who take it: not those who declined or are optional, and whoever only arranged it only when nobody else is on it.
     * If some of them are known as interviewers, just those.
     */
    private List<String> interviewers(Meeting m) {
        List<String> ours = m.guests().stream().filter(g -> !g.optional() && !"declined".equals(g.response())).map(Guest::email)
                .filter(auth::isAllowedEmail).distinct().toList();
        List<String> others = ours.stream().filter(e -> !e.equals(m.organizer())).toList();
        if (others.isEmpty()) {
            return m.organizer() != null && auth.isAllowedEmail(m.organizer()) ? List.of(m.organizer()) : ours;
        }
        List<String> known = members.activeUsers().stream().filter(u -> u.rolesView().contains(Role.INTERVIEWER))
                .map(u -> u.getEmail().toLowerCase(Locale.ROOT)).filter(others::contains).toList();
        return known.isEmpty() ? others : known;
    }

    /**
     * An in person interview is taken by an interviewer: a colleague with that role, or one who doesn't work in the app. What the rest
     * of the team holds is the 15 min call, whatever it is called and however long it is; the HR round says so in its title.
     */
    private InterviewRound round(String title, Duration length, List<String> interviewers) {
        InterviewRound round = round(title, length);
        if (round != InterviewRound.IN_PERSON || interviewers.isEmpty()) {
            return round;
        }
        Set<String> team = members.activeUsers().stream().filter(u -> !u.rolesView().contains(Role.INTERVIEWER))
                .map(u -> u.getEmail().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        return team.containsAll(interviewers) ? InterviewRound.SCREENING : round;
    }

    static InterviewRound round(String title, Duration length) {
        String t = title.toLowerCase(Locale.ROOT);
        return HR.matcher(t).find() ? InterviewRound.HR
                : CALL.matcher(t).find() || length.compareTo(Duration.ofMinutes(20)) <= 0 ? InterviewRound.SCREENING : InterviewRound.IN_PERSON;
    }

    private void history(AppUser actor, Interview i, ApplicationEventType type, String note, boolean news) {
        Application app = i.getApplication();
        if (news) {
            app.setUpdatedAt(Instant.now());
            applications.save(app);
        }
        events.save(ApplicationEvent.builder().application(app).type(type).note(note).actorEmail(actor.getEmail()).build());
    }

    private static String label(Interview i) {
        return i.getRound() == null ? "interview" : i.getRound().getLabel();
    }

    private static String when(Interview i, Instant at) {
        return WHEN.format(at.atZone(zone(i.getTimeZone())));
    }

    private static ZoneId zone(String id) {
        try {
            return ZoneId.of(id == null ? "Asia/Kolkata" : id);
        } catch (DateTimeException e) {
            return ZoneId.of("Asia/Kolkata");
        }
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
