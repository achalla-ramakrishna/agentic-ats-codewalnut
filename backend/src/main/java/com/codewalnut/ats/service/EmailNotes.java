package com.codewalnut.ats.service;

import com.codewalnut.ats.client.MailReader;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEvent;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.Candidate;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.MessageRepository;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * PIPE-61: what we and a candidate wrote to each other in the connected mailbox, kept in the candidate's history at the time it was
 * written; {@link StepNotes} shows it at the hiring step it belongs to. It only records; nobody is emailed.
 */
@Component
@RequiredArgsConstructor
class EmailNotes {

    static final int LONGEST = 1500;
    private static final Pattern ADDRESS = Pattern.compile("[^\\s<>,;\"]+@[^\\s<>,;\"]+");

    private final CandidateMatch match;
    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final MessageRepository messages;

    /**
     * An email somebody wrote from this mailbox, for each candidate it went to; how many. The app's own emails are in its records
     * already. What it says about pay is left out: offers have their own page.
     */
    @Transactional
    int sent(AppUser actor, MailReader.InboxMessage m) {
        if (m.fromApp() || messages.existsByEmailMessageId(m.id())) {
            return 0;
        }
        String subject = SalaryMentions.in(m.subject()) ? "" : subject(m);
        String words = SalaryMentions.strip(words(m.text()));
        String text = WorkflowService.HOW.get("EMAIL") + ": " + (subject + (words == null ? "" : words)).strip();
        Set<UUID> kept = new HashSet<>();
        Matcher to = ADDRESS.matcher(m.to() == null ? "" : m.to());
        while (to.find()) {
            Candidate c = match.candidate(to.group());
            Application app = c == null || !kept.add(c.getId()) ? null : CandidateMatch.best(match.applications(c), m.subject());
            if (app != null) {
                keep(actor, app, ApplicationEventType.CONTACT_LOGGED, text, m.at());
            }
        }
        return kept.size();
    }

    /** A candidate's email, in their own words. instead: what to keep when it has none; more: a line to add. */
    @Transactional
    void received(AppUser actor, MailReader.InboxMessage m, Candidate candidate, Application app, String instead, String more) {
        String words = words(m.text());
        keep(actor, app, ApplicationEventType.NOTE, "📧 Email from " + candidate.getName() + " (" + (subject(m).isEmpty() ? "“no subject”" : subject(m).strip())
                + "): " + (words.isEmpty() ? instead : words) + more, m.at());
    }

    @Transactional
    void recap(AppUser actor, MailReader.InboxMessage m, Application app, String summary) {
        keep(actor, app, ApplicationEventType.NOTE, "🎥 Meeting recap (" + m.subject() + "): " + summary, m.at());
    }

    private void keep(AppUser actor, Application app, ApplicationEventType type, String text, Instant at) {
        events.save(ApplicationEvent.builder().application(app).type(type).note(text.strip()).actorEmail(actor.getEmail()).createdAt(at).build());
        // Lists show who had something happen last; an older email doesn't make anyone look newer.
        if (app.getUpdatedAt() == null || app.getUpdatedAt().isBefore(at)) {
            app.setUpdatedAt(at);
            applications.save(app);
        }
    }

    private static String subject(MailReader.InboxMessage m) {
        return StringUtils.hasText(m.subject()) ? "“" + m.subject().strip() + "” " : "";
    }

    /** What the sender wrote themselves, without the email they answer and without empty lines. */
    static String words(String text) {
        String own = EmailedCoding.written(text).replaceAll("[ \\t]+", " ").replaceAll("\\s*\\n\\s*", "\n").strip();
        return own.length() > LONGEST ? own.substring(0, LONGEST - 1).strip() + "…" : own;
    }
}
