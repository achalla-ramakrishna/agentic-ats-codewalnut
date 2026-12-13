package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.client.WhatsAppClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.InductionSession;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.dto.InductionDtos.SessionView;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.InductionSessionRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Reminders for induction sessions (ONB-34, ADR-0043).
 *
 * <ul>
 *   <li>Automatic: WhatsApp to the new hire a day and an hour before each scheduled session, through the approved
 *       template, when WhatsApp Business is set up and the packet has their mobile number. Trainers and mentors get
 *       Google Calendar's own reminders from the Meet invite.</li>
 *   <li>"Send reminder": email from the sender's Gmail to the new hire, trainer and mentor, plus WhatsApp to the new
 *       hire. Email can only go while someone is signed in, because Gmail sends as that person (ADR-0006).</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InductionReminderService {

    /** The day-before reminder goes from 24 hours before; the hour-before one from 65 minutes before. */
    static final Duration DAY_BEFORE = Duration.ofHours(24);
    static final Duration HOUR_BEFORE = Duration.ofMinutes(65);
    /** Scheduled less than this ahead: the day-before reminder is skipped (the invite has just gone out). */
    static final Duration TOO_LATE_FOR_DAY = Duration.ofHours(3);

    private final InductionSessionRepository sessionRepository;
    private final OnboardingPacketRepository packetRepository;
    private final AppUserRepository userRepository;
    private final InductionService inductions;
    private final InductionReminders text;
    private final WhatsAppClient whatsApp;
    private final MailClient mailClient;
    private final AuditService auditService;

    /** Scheduled sessions a reminder may be due for (every company: called by the job, outside a request). */
    @Transactional(readOnly = true)
    public List<UUID> due(Instant now) {
        return sessionRepository.findByStatusAndStartsAtBetween(InductionSession.SCHEDULED, now, now.plus(DAY_BEFORE))
                .stream()
                .filter(s -> s.getReminderHourAt() == null)
                .map(InductionSession::getId)
                .toList();
    }

    /** Sends the reminder now due for one session, if any. Run as the session's company. */
    @Transactional
    public void remindAuto(UUID sessionId, Instant now) {
        InductionSession s = sessionRepository.findById(sessionId).orElse(null);
        if (s == null || !InductionSession.SCHEDULED.equals(s.getStatus()) || s.getStartsAt() == null
                || !s.getStartsAt().isAfter(now)) {
            return;
        }
        Duration left = Duration.between(now, s.getStartsAt());
        boolean hour = left.compareTo(HOUR_BEFORE) <= 0;
        if (hour ? s.getReminderHourAt() != null : s.getReminderDayAt() != null || left.compareTo(DAY_BEFORE) > 0) {
            return;
        }
        OnboardingPacket packet = packetRepository.findById(s.getPacketId()).orElse(null);
        boolean send = packet != null && packet.getStatus() == OnboardingPacketStatus.ACTIVE
                && (hour || left.compareTo(TOO_LATE_FOR_DAY) > 0);
        if (send && text.autoProblem(packet) == null) {
            try {
                sendWhatsApp(s, packet, now);
                log.info("Induction reminder ({}) sent by WhatsApp for session {}", hour ? "hour" : "day", s.getId());
            } catch (CalendarException e) {
                // Marked as done anyway: a reminder an hour late is worse than none. The page still offers "Send reminder".
                log.warn("Induction reminder for session {} not sent: {}", s.getId(), e.getMessage());
            }
        }
        // Marked even when nothing could be sent, so the job doesn't try again every few minutes.
        if (hour) {
            s.setReminderHourAt(now);
            if (s.getReminderDayAt() == null) {
                s.setReminderDayAt(now);
            }
        } else {
            s.setReminderDayAt(now);
        }
        sessionRepository.saveAndFlush(s);
    }

    /** "Send reminder": email from the sender's Gmail to the new hire, trainer and mentor; WhatsApp to the new hire. */
    @Transactional
    public SessionView remindNow(AppUser actor, UUID packetId, UUID sessionId, String portalUrl) {
        InductionSession s = inductions.editable(actor, packetId, sessionId);
        Instant now = Instant.now();
        if (!InductionSession.SCHEDULED.equals(s.getStatus()) || s.getStartsAt() == null || !s.getStartsAt().isAfter(now)) {
            throw new IllegalArgumentException("Only a session that's scheduled and still to come can have a reminder");
        }
        OnboardingPacket packet = packetRepository.findById(packetId).orElseThrow();
        AppUser trainer = s.getTrainerId() == null ? null : userRepository.findById(s.getTrainerId()).orElse(null);
        AppUser mentor = packet.getMentorId() == null ? null : userRepository.findById(packet.getMentorId()).orElse(null);
        String sender = actor.getName() != null ? actor.getName() : actor.getEmail();
        String trainerName = trainer == null ? null : trainer.getName();

        // email -> [name, role]; the new hire first, then the trainer and mentor (not the sender: they know).
        Map<String, String[]> readers = new LinkedHashMap<>();
        if (StringUtils.hasText(packet.portalEmail())) {
            readers.put(packet.portalEmail().toLowerCase(), new String[] {packet.getNewHireName(), null});
        }
        if (trainer != null && !trainer.getId().equals(actor.getId())) {
            readers.putIfAbsent(trainer.getEmail().toLowerCase(), new String[] {trainer.getName(), "you're the trainer"});
        }
        if (mentor != null && !mentor.getId().equals(actor.getId())) {
            readers.putIfAbsent(mentor.getEmail().toLowerCase(), new String[] {mentor.getName(), "you're the mentor"});
        }

        List<String> reached = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        int emailed = 0;
        for (Map.Entry<String, String[]> reader : readers.entrySet()) {
            try {
                mailClient.send(new MailClient.Email(reader.getKey(), text.emailSubject(s), text.emailBody(s, packet,
                        reader.getValue()[0], reader.getValue()[1], trainerName, portalUrl, sender)));
                emailed++;
            } catch (CalendarNotConnectedException e) {
                problems.add("email not sent: connect Google to send from your Gmail");
                break;
            } catch (CalendarException e) {
                problems.add("email not sent: " + e.getMessage());
                break;
            }
        }
        if (emailed > 0) {
            reached.add("email to " + (emailed == 1 ? "1 person" : emailed + " people"));
        }
        boolean whatsApped = false;
        if (text.autoProblem(packet) == null) {
            try {
                sendWhatsApp(s, packet, now);
                whatsApped = true;
                reached.add("WhatsApp to " + InductionReminders.firstName(packet.getNewHireName()));
            } catch (CalendarException e) {
                problems.add("WhatsApp not sent: " + e.getMessage());
            }
        }
        if (reached.isEmpty() && problems.isEmpty()) {
            problems.add("no one to send it to");
        }
        String note = "Reminder: " + (reached.isEmpty() ? "nothing sent" : "sent " + String.join(" and ", reached))
                + (problems.isEmpty() ? "" : "; " + String.join("; ", problems));
        s.setRemindedAt(now);
        s.setRemindedById(actor.getId());
        s.setReminderNote(note.length() > 500 ? note.substring(0, 500) : note);
        sessionRepository.saveAndFlush(s);
        auditService.record(actor, AuditAction.INDUCTION_REMINDER_SENT, "InductionSession", s.getId(),
                Map.of("packetId", packetId.toString(), "emails", emailed, "whatsApp", whatsApped));
        return inductions.sessionView(actor, packetId, sessionId);
    }

    // ------------------------------------------------------------------ messages when things are planned (ONB-35)

    /**
     * A session was scheduled or moved: email (from the scheduler's Gmail, with the portal link) and WhatsApp the new
     * hire. The trainer and mentor are guests on the Meet invite, so Google tells them.
     */
    @Transactional
    public SessionView announceScheduled(AppUser actor, UUID packetId, UUID sessionId, boolean moved, String portalUrl) {
        InductionSession s = sessionRepository.findById(sessionId).orElseThrow();
        OnboardingPacket packet = packetRepository.findById(packetId).orElseThrow();
        if (s.getStartsAt() != null && packet.getStatus() == OnboardingPacketStatus.ACTIVE) {
            String what = moved ? "has moved to " : "is scheduled for ";
            String line = "Your induction session \"" + s.getTitle() + "\" " + what + InductionReminders.at(s.getStartsAt())
                    + "." + (StringUtils.hasText(s.getMeetLink()) ? " Join on Google Meet: " + s.getMeetLink() : "");
            String subject = (moved ? "Induction session moved: " : "Induction session scheduled: ") + s.getTitle() + ", "
                    + InductionReminders.at(s.getStartsAt());
            String body = text.emailBody(s, packet, packet.getNewHireName(), null, trainerName(s), portalUrl, sender(actor))
                    .replaceFirst("A reminder of your induction session:", "Your induction session " + (moved ? "has moved" : "is scheduled") + ":");
            record(actor, s, (moved ? "Moved: " : "Scheduled: ") + tellNewHire(actor, packet, subject, body, line));
        }
        return inductions.sessionView(actor, packetId, sessionId);
    }

    /** Materials were added to a session: email and WhatsApp the new hire to read them. */
    @Transactional
    public SessionView announceMaterials(AppUser actor, UUID packetId, UUID sessionId, List<UUID> fileIds, String portalUrl) {
        InductionSession s = sessionRepository.findById(sessionId).orElseThrow();
        OnboardingPacket packet = packetRepository.findById(packetId).orElseThrow();
        List<String> names = OnboardingFileService.views(s.getMaterialsJson()).stream()
                .filter(f -> fileIds.contains(f.id())).map(f -> f.name()).toList();
        if (!names.isEmpty() && packet.getStatus() == OnboardingPacketStatus.ACTIVE) {
            String files = String.join(", ", names);
            String line = "New material for your induction session \"" + s.getTitle() + "\": " + files
                    + ". Read it in your onboarding portal before the session"
                    + (StringUtils.hasText(portalUrl) ? ": " + portalUrl : ".");
            String body = "Hi " + InductionReminders.firstName(packet.getNewHireName()) + ",\n\n"
                    + "There's new material for your induction session \"" + s.getTitle() + "\":\n\n"
                    + names.stream().map(n -> "  • " + n + "\n").collect(java.util.stream.Collectors.joining())
                    + (s.getStartsAt() != null ? "\nThe session is on " + InductionReminders.at(s.getStartsAt()) + ".\n" : "")
                    + (StringUtils.hasText(portalUrl) ? "\nOpen it in your onboarding portal: " + portalUrl + "\n" : "")
                    + "\n" + sender(actor);
            record(actor, s, "Materials: " + tellNewHire(actor, packet,
                    "New induction material: " + s.getTitle(), body, line));
        }
        return inductions.sessionView(actor, packetId, sessionId);
    }

    /**
     * A mentor was named: email the mentor (from the coordinator's Gmail, with a link to the induction), and, when
     * tellNewHire, email and WhatsApp the new hire who their mentor is. Returns what was sent, for the page.
     */
    @Transactional
    public String announceMentor(AppUser actor, UUID packetId, boolean tellNewHire, String appUrl) {
        OnboardingPacket packet = packetRepository.findById(packetId).orElseThrow();
        AppUser mentor = packet.getMentorId() == null ? null : userRepository.findById(packet.getMentorId()).orElse(null);
        if (mentor == null || packet.getStatus() != OnboardingPacketStatus.ACTIVE) {
            return null;
        }
        String mentorName = mentor.getName() != null ? mentor.getName() : mentor.getEmail();
        List<String> parts = new ArrayList<>();
        if (!mentor.getId().equals(actor.getId())) {
            StringBuilder body = new StringBuilder("Hi ").append(InductionReminders.firstName(mentorName)).append(",\n\n")
                    .append("You're now the mentor of ").append(packet.getNewHireName());
            if (StringUtils.hasText(packet.getClientName())) {
                body.append(", who joins the ").append(packet.getClientName()).append(" team");
            }
            if (packet.getJoiningDate() != null) {
                body.append(" on ").append(packet.getJoiningDate().format(java.time.format.DateTimeFormatter
                        .ofPattern("EEEE d MMMM", java.util.Locale.ENGLISH)));
            }
            body.append(".\n\nPlease guide them through the induction: schedule the sessions, share the materials, and "
                    + "review their quizzes and exercises. Everything is here: ")
                    .append(appUrl).append("onboarding/induction/").append(packetId).append("\n\n").append(sender(actor));
            try {
                mailClient.send(new MailClient.Email(mentor.getEmail(), "You're mentoring " + packet.getNewHireName(),
                        body.toString()));
                parts.add("emailed " + InductionReminders.firstName(mentorName));
            } catch (CalendarNotConnectedException e) {
                parts.add("couldn't email " + InductionReminders.firstName(mentorName) + ": connect Google");
            } catch (CalendarException e) {
                parts.add("couldn't email " + InductionReminders.firstName(mentorName) + ": " + e.getMessage());
            }
        }
        if (tellNewHire) {
            String line = "Your mentor is " + mentorName + " (" + mentor.getEmail() + "). They'll guide you through your "
                    + "induction; ask them anything.";
            String body = "Hi " + InductionReminders.firstName(packet.getNewHireName()) + ",\n\n"
                    + "Meet your mentor: " + mentorName + " (" + mentor.getEmail() + "). They'll guide you through your "
                    + "induction sessions and help you settle in. Feel free to reach out to them with any question.\n\n"
                    + "Your sessions, materials and quizzes are in your onboarding portal: " + appUrl + "welcome\n\n"
                    + sender(actor);
            parts.add(tellNewHire(actor, packet, "Meet your mentor, " + mentorName, body, line));
        }
        auditService.record(actor, AuditAction.INDUCTION_REMINDER_SENT, "OnboardingPacket", packetId,
                Map.of("message", "mentor"));
        return parts.isEmpty() ? null : "Mentor: " + String.join("; ", parts);
    }

    /** Email and (when set up) WhatsApp to the new hire; returns what reached them and what didn't, in words. */
    private String tellNewHire(AppUser actor, OnboardingPacket packet, String subject, String body, String whatsAppLine) {
        return tellNewHireAt(actor, packet, packet.portalEmail(), subject, body, whatsAppLine);
    }

    /** As tellNewHire, but the email goes to {@code to} (ONB-37: the personal email, to say the company one is ready). */
    public String tellNewHireAt(AppUser actor, OnboardingPacket packet, String to, String subject, String body,
            String whatsAppLine) {
        String first = InductionReminders.firstName(packet.getNewHireName());
        List<String> reached = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (StringUtils.hasText(to)) {
            try {
                mailClient.send(new MailClient.Email(to.strip(), subject, body));
                reached.add("email");
            } catch (CalendarNotConnectedException e) {
                problems.add("email not sent: connect Google to send from your Gmail");
            } catch (CalendarException e) {
                problems.add("email not sent: " + e.getMessage());
            }
        }
        if (text.autoProblem(packet) == null) {
            try {
                whatsApp.send(new WhatsAppClient.Outgoing(text.phone(packet), first,
                        StringUtils.hasText(packet.getJobTitle()) ? packet.getJobTitle() : "your induction",
                        whatsAppLine, false));
                reached.add("WhatsApp");
            } catch (CalendarException e) {
                problems.add("WhatsApp not sent: " + e.getMessage());
            }
        }
        String note = reached.isEmpty() ? "nothing sent to " + first : "sent " + String.join(" and ", reached) + " to " + first;
        return problems.isEmpty() ? note : note + "; " + String.join("; ", problems);
    }

    private void record(AppUser actor, InductionSession s, String note) {
        s.setRemindedAt(Instant.now());
        s.setRemindedById(actor.getId());
        s.setReminderNote(note.length() > 500 ? note.substring(0, 500) : note);
        sessionRepository.saveAndFlush(s);
        auditService.record(actor, AuditAction.INDUCTION_REMINDER_SENT, "InductionSession", s.getId(),
                Map.of("packetId", s.getPacketId().toString(), "message", note.substring(0, note.indexOf(':'))));
    }

    private String trainerName(InductionSession s) {
        return s.getTrainerId() == null ? null : userRepository.findById(s.getTrainerId()).map(AppUser::getName).orElse(null);
    }

    private static String sender(AppUser actor) {
        return actor.getName() != null ? actor.getName() : actor.getEmail();
    }

    private void sendWhatsApp(InductionSession s, OnboardingPacket packet, Instant now) {
        String line = text.whatsAppText(s, now);
        whatsApp.send(new WhatsAppClient.Outgoing(text.phone(packet), InductionReminders.firstName(packet.getNewHireName()),
                StringUtils.hasText(packet.getJobTitle()) ? packet.getJobTitle() : "your induction",
                Character.toUpperCase(line.charAt(0)) + line.substring(1), false));
    }
}
