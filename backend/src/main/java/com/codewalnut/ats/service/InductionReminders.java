package com.codewalnut.ats.service;

import com.codewalnut.ats.client.WhatsAppClient;
import com.codewalnut.ats.config.WhatsAppProperties;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.InductionSession;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.dto.InductionDtos.Reminders;
import com.codewalnut.ats.dto.OnboardingDtos.Person;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * The wording of induction session reminders and what the session page shows about them (ONB-34, ADR-0043). Sending
 * is {@link InductionReminderService}.
 */
@Component
@RequiredArgsConstructor
public class InductionReminders {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter LONG_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private final WhatsAppClient whatsApp;
    private final WhatsAppProperties whatsAppProperties;

    /** The new hire's number as WhatsApp wants it, or null. */
    String phone(OnboardingPacket packet) {
        return PhoneNumbers.forWhatsApp(packet.getNewHirePhone(), whatsAppProperties.defaultCountryCode());
    }

    /** Why automatic WhatsApp reminders won't reach the new hire, or null when they will. */
    String autoProblem(OnboardingPacket packet) {
        if (phone(packet) == null) {
            return StringUtils.hasText(packet.getNewHirePhone())
                    ? "The new hire's mobile number doesn't look right, so no WhatsApp reminders."
                    : "No mobile number for the new hire, so no WhatsApp reminders.";
        }
        if (!whatsApp.apiEnabled()) {
            return "WhatsApp Business isn't set up, so reminders can't go automatically. Send one from your WhatsApp.";
        }
        return null;
    }

    Reminders view(InductionSession s, OnboardingPacket packet, AppUser lastBy) {
        String problem = autoProblem(packet);
        String phone = phone(packet);
        String link = phone == null || s.getStartsAt() == null ? null
                : "https://wa.me/" + phone + "?text=" + URLEncoder.encode(
                        "Hi " + firstName(packet.getNewHireName()) + ", " + whatsAppText(s, Instant.now()),
                        StandardCharsets.UTF_8).replace("+", "%20");
        return new Reminders(problem == null, problem, s.getReminderDayAt(), s.getReminderHourAt(), s.getRemindedAt(),
                lastBy == null ? null : new Person(lastBy.getId(), lastBy.getName(), lastBy.getEmail()),
                s.getReminderNote(), link);
    }

    /** One line for WhatsApp, after "Hi <name>,": what, when (relative to now) and the Meet link. */
    String whatsAppText(InductionSession s, Instant now) {
        StringBuilder text = new StringBuilder("a reminder of your induction session \"").append(s.getTitle())
                .append("\" ").append(when(s.getStartsAt(), now)).append('.');
        if (StringUtils.hasText(s.getMeetLink())) {
            text.append(" Join on Google Meet: ").append(s.getMeetLink());
        }
        return text.toString();
    }

    String emailSubject(InductionSession s) {
        ZonedDateTime at = s.getStartsAt().atZone(INDIA);
        return "Reminder: Induction – " + s.getTitle() + ", " + DAY.format(at) + ", " + time(at) + " IST";
    }

    /** role: what the reader does in the session, e.g. "you're the trainer"; null for the new hire. */
    String emailBody(InductionSession s, OnboardingPacket packet, String greetName, String role, String trainerName,
            String portalUrl, String sender) {
        ZonedDateTime at = s.getStartsAt().atZone(INDIA);
        StringBuilder text = new StringBuilder("Hi ").append(firstName(greetName)).append(",\n\n");
        if (role == null) {
            text.append("A reminder of your induction session:\n\n");
        } else {
            text.append("A reminder of ").append(packet.getNewHireName()).append("'s induction session (")
                    .append(role).append("):\n\n");
        }
        text.append("  ").append(s.getTitle()).append('\n')
                .append("  ").append(LONG_DAY.format(at)).append(", ").append(time(at)).append(" IST (")
                .append(s.getDurationMinutes()).append(" minutes)\n");
        if (StringUtils.hasText(trainerName)) {
            text.append("  Trainer: ").append(trainerName).append('\n');
        }
        if (StringUtils.hasText(s.getMeetLink())) {
            text.append("  Join on Google Meet: ").append(s.getMeetLink()).append('\n');
        }
        if (role == null && StringUtils.hasText(portalUrl)) {
            text.append("\nMaterials, the recording and the quiz are in your onboarding portal: ").append(portalUrl)
                    .append('\n');
        }
        text.append('\n').append(sender);
        return text.toString();
    }

    /** "tomorrow, Mon 14 Dec at 10:30 am IST", "today at 4:00 pm IST (in about an hour)". */
    static String when(Instant startsAt, Instant now) {
        ZonedDateTime at = startsAt.atZone(INDIA);
        LocalDate today = now.atZone(INDIA).toLocalDate();
        String day = at.toLocalDate().equals(today) ? "today"
                : at.toLocalDate().equals(today.plusDays(1)) ? "tomorrow, " + DAY.format(at)
                : "on " + DAY.format(at);
        String text = day + " at " + time(at) + " IST";
        long minutes = Duration.between(now, startsAt).toMinutes();
        if (minutes > 0 && minutes <= 90) {
            text += minutes <= 20 ? " (starting soon)" : " (in about " + (minutes >= 45 ? "an hour" : minutes + " minutes") + ")";
        }
        return text;
    }

    /** "Fri 18 Dec at 10:00 am IST". */
    static String at(Instant startsAt) {
        ZonedDateTime at = startsAt.atZone(INDIA);
        return DAY.format(at) + " at " + time(at) + " IST";
    }

    private static String time(ZonedDateTime at) {
        return TIME.format(at).toLowerCase(Locale.ENGLISH);
    }

    static String firstName(String name) {
        return StringUtils.hasText(name) ? name.strip().split("\\s+")[0] : "there";
    }
}
