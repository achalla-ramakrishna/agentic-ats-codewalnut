package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEvent;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.Message;
import com.codewalnut.ats.domain.MessageAuthorType;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.domain.Offer;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Step;
import com.codewalnut.ats.dto.OpeningDashboardDtos.StepNote;
import com.codewalnut.ats.repository.MessageRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * PIPE-61: what was said and sent at each hiring step: emails and WhatsApps in both directions, calls and meetings somebody noted,
 * and the team's notes. It stores nothing: everything comes from the candidate's history and messages. A note stands at the step it
 * was written for, anything else at the step that was under way at the time.
 */
@Component
@RequiredArgsConstructor
class StepNotes {

    /** How AutopilotInbox keeps a candidate's email and a meeting's recap in the history. */
    private static final Pattern EMAIL_IN = Pattern.compile("(?s)^📧 Email from (.+?) \\((“.*?”)\\): (.*)$");
    private static final Pattern RECAP = Pattern.compile("(?s)^🎥 Meeting recap \\((.*?)\\): (.*)$");
    private static final String OFFER = "OFFER";
    /** How a move to another opening is kept in the history. */
    static final String MOVED = "Moved from ";
    /** INT-55: how the calendar check says that a meeting was another round than it was kept as. */
    static final String MEETING = "The meeting on ";
    static final String ANOTHER_ROUND = ", not the ";

    private final MessageRepository messages;

    private record Started(Instant at, String step) {}

    List<Step> on(List<Step> steps, Application a, OpeningDashboardService.Data d, List<ApplicationEvent> events) {
        List<Started> started = started(a, d);
        record Placed(String step, StepNote note) {}
        List<Placed> all = new ArrayList<>();
        for (Message m : messages.findByApplicationIdAndChannelOrderByCreatedAtAsc(a.getId(), MessageChannel.CANDIDATE)) {
            boolean in = m.getAuthorType() != MessageAuthorType.STAFF;
            String how = !in ? WorkflowService.how(m) : m.getWhatsappStatus() != null ? "WhatsApp" : "Message";
            all.add(new Placed(at(started, m.getCreatedAt()), new StepNote(m.getCreatedAt(), how, in,
                    in ? a.getCandidate().getName() : m.getAuthorName() == null ? m.getAuthorEmail() : m.getAuthorName(),
                    (m.getSubject() == null ? "" : "“" + m.getSubject() + "” ") + m.getBody())));
        }
        for (ApplicationEvent e : events) {
            StepNote n = note(e, a);
            if (n != null) {
                all.add(new Placed(e.getStep() != null ? e.getStep().name() : e.getType() == ApplicationEventType.STEP_MARKED ? marked(e.getNote())
                        : at(started, e.getCreatedAt()), n));
            }
        }
        for (InterviewRequest r : d.requests().getOrDefault(a.getId(), List.of())) {
            if (r.getWindowsAt() != null && StringUtils.hasText(r.getCandidateNote())) {
                all.add(new Placed(StepMarks.step(r.getRound()).name(), new StepNote(r.getWindowsAt(), "Free times", true,
                        a.getCandidate().getName(), r.getCandidateNote())));
            }
        }
        return steps.stream().map(s -> s.with(all.stream().filter(p -> s.key().equals(p.step())).map(Placed::note)
                .sorted(Comparator.comparing(StepNote::at).reversed()).toList())).toList();
    }

    /** PIPE-67: what somebody of the team wrote themself: a note, why a step went as it did, or why someone is out. Null for the rest. */
    static String written(ApplicationEvent e) {
        if (e.getType() == ApplicationEventType.STAGE_CHANGED) {
            return e.getToStage() != null && e.getToStage().isExit() && StringUtils.hasText(e.getNote()) ? e.getNote() : null;
        }
        // What the candidate changed on their own page is in the history too, and isn't the team's word about them.
        boolean theirs = e.getActorEmail() != null && e.getActorEmail().equalsIgnoreCase(e.getApplication().getCandidate().getEmail());
        StepNote n = theirs || e.getNote() != null && (e.getNote().startsWith(MOVED) || e.getNote().startsWith(MEETING) && e.getNote().contains(ANOTHER_ROUND)) ? null : note(e, null);
        return n == null || !"Note".equals(n.how()) ? null : n.text();
    }

    /** Null for what isn't something said, sent or noted. */
    private static StepNote note(ApplicationEvent e, Application a) {
        String text = e.getNote() == null ? "" : e.getNote();
        return switch (e.getType()) {
            case CONTACT_LOGGED -> {
                int colon = text.indexOf(": ");
                String how = colon > 0 ? text.substring(0, colon) : text;
                yield new StepNote(e.getCreatedAt(), how.replace(" (outside the app)", ""), false, e.getActorEmail(), colon > 0 ? text.substring(colon + 2) : null);
            }
            case NOTE -> {
                Matcher in = EMAIL_IN.matcher(text);
                Matcher recap = RECAP.matcher(text);
                yield in.matches() ? new StepNote(e.getCreatedAt(), "Email", true, in.group(1), in.group(2) + " " + in.group(3))
                        : recap.matches() ? new StepNote(e.getCreatedAt(), "Meeting recap", false, null, recap.group(2))
                        : new StepNote(e.getCreatedAt(), "Note", false, e.getActorEmail(), text);
            }
            case STEP_MARKED -> {
                int line = text.indexOf('\n');
                yield line < 0 ? null : new StepNote(e.getCreatedAt(), "Note", false, e.getActorEmail(), text.substring(line + 1));
            }
            default -> null;
        };
    }

    /** MSG-30: an email between our mailbox and the candidate. in: they wrote it. */
    record Mail(boolean in, String subject, String text) {}

    /** The email this entry of the history keeps; null for anything else. */
    static Mail mail(ApplicationEvent e) {
        StepNote n = e.getType() == ApplicationEventType.CONTACT_LOGGED || e.getType() == ApplicationEventType.NOTE ? note(e, null) : null;
        if (n == null || !"Email".equals(n.how())) {
            return null;
        }
        String text = n.text() == null ? "" : n.text();
        int end = text.startsWith("“") ? text.indexOf('”') : -1;
        return end < 0 ? new Mail(n.in(), null, text) : new Mail(n.in(), text.substring(1, end), text.substring(end + 1).strip());
    }

    /** "15 min call: Passed" is about the 15 min call. */
    private static String marked(String text) {
        for (HiringStep s : HiringStep.values()) {
            if (text.startsWith(s.getLabel() + ": ")) {
                return s.name();
            }
        }
        return null;
    }

    /** The step that began last before this moment; the first one when none had. */
    private static String at(List<Started> started, Instant when) {
        return started.stream().filter(s -> !s.at().isAfter(when)).max(Comparator.comparing(Started::at)).map(Started::step)
                .orElse(HiringStep.CALL.name());
    }

    private static List<Started> started(Application a, OpeningDashboardService.Data d) {
        List<Started> out = new ArrayList<>();
        for (AssessmentInvite i : d.invites().getOrDefault(a.getId(), List.of())) {
            out.add(new Started(i.getSentAt(), (i.getAssessment().getFormat() == Assessment.Format.CALL ? HiringStep.CALL : HiringStep.AI_INTERVIEW).name()));
        }
        for (TakeHome h : d.coding().getOrDefault(a.getId(), List.of())) {
            out.add(new Started(h.getSentAt(), HiringStep.CODING.name()));
        }
        for (InterviewRequest r : d.requests().getOrDefault(a.getId(), List.of())) {
            out.add(new Started(r.getCreatedAt(), StepMarks.step(r.getRound()).name()));
        }
        for (Interview i : d.interviews().values()) {
            if (i.getRound() != null) {
                out.add(new Started(i.getStartAt().isBefore(i.getCreatedAt()) ? i.getStartAt() : i.getCreatedAt(), StepMarks.step(i.getRound()).name()));
            }
        }
        Offer offer = d.offers().get(a.getId());
        if (offer != null) {
            out.add(new Started(offer.getCreatedAt(), OFFER));
        }
        out.removeIf(s -> s.at() == null);
        return out;
    }
}
