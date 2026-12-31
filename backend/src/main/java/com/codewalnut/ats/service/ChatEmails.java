package com.codewalnut.ats.service;

import com.codewalnut.ats.client.AutopilotGoogle;
import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Message;
import com.codewalnut.ats.domain.MessageAuthorType;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.CompanyScope;
import com.codewalnut.ats.security.Members;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * The emails of the chat (MSG-27…MSG-29): each has what was written and a link that opens that very chat. To the candidate it goes from
 * the sender's own Gmail (MessageService); what is here goes to CodeWalnut's own people.
 */
@Slf4j
@Component
public class ChatEmails {

    /** A candidate wrote. baseUrl: the app's address; null when there was no request to take it from. */
    public record CandidateWrote(UUID messageId, String baseUrl) {}

    /** Several messages in a row are one email: the link shows the rest. */
    static final Duration IN_A_ROW = Duration.ofMinutes(10);

    private final MailClient mail;
    private final AutopilotGoogle google;
    private final MessageRepository messages;
    private final Members members;
    private final AccessPolicy accessPolicy;
    private final CompanyScope companyScope;
    private final String publicUrl;
    private final ExecutorService executor;

    public ChatEmails(MailClient mail, AutopilotGoogle google, MessageRepository messages, Members members, AccessPolicy accessPolicy,
            CompanyScope companyScope, @Value("${ats.public-url:}") String publicUrl, @Value("${ats.chat.async:true}") boolean async) {
        this.mail = mail;
        this.google = google;
        this.messages = messages;
        this.members = members;
        this.accessPolicy = accessPolicy;
        this.companyScope = companyScope;
        this.publicUrl = publicUrl;
        this.executor = async ? Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "chat-emails");
            t.setDaemon(true);
            return t;
        }) : null;
    }

    /** Where a candidate reads and answers: the conversation about this application, on their own page. */
    static String candidateChat(String baseUrl, UUID applicationId) {
        return baseUrl + (baseUrl.endsWith("/") ? "" : "/") + "?chat=" + applicationId;
    }

    /**
     * Tells a colleague what was written, from the sender's own Gmail or else the company's connected account. Null when it went out,
     * else why it didn't: the message itself is saved either way.
     */
    String tell(AppUser from, AppUser to, Application a, String text, String baseUrl) {
        String who = from.getName() == null ? from.getEmail() : from.getName();
        String about = a.getCandidate().getName();
        MailClient.Email email = new MailClient.Email(to.getEmail(), who + " wrote to you about " + about,
                who + " wrote about " + about + " (" + a.getJob().getTitle() + "):\n\n" + text + "\n\n--\nRead it and answer in the chat: "
                        + teamChat(to, a, baseUrl) + "\nOnly the team sees this chat, never the candidate.");
        try {
            if (mail.status().connected()) {
                mail.send(email);
            } else {
                google.acting(mail, () -> mail.send(email));
            }
            return null;
        } catch (CalendarNotConnectedException e) {
            return "Saved, but not emailed: connect Google first.";
        } catch (CalendarException e) {
            log.warn("A chat email to a colleague wasn't sent: {}", e.getMessage());
            return "Saved, but the email didn't go out: " + e.getMessage();
        }
    }

    /** The hiring team has the chat on the candidate's page; anyone else gets the chat alone. */
    private String teamChat(AppUser to, Application a, String baseUrl) {
        return address(baseUrl) + (accessPolicy.has(to, Capability.MESSAGE_CANDIDATES) && accessPolicy.has(to, Capability.VIEW_CANDIDATES)
                ? "candidates/" + a.getId() + "?tab=team" : "chat/" + a.getId());
    }

    private String address(String baseUrl) {
        return AutopilotEngine.address(baseUrl, publicUrl);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCandidateWrote(CandidateWrote event) {
        Runnable work = () -> companyScope.runAsOwnerOf(Message.class, event.messageId(), () -> candidateWrote(event));
        if (executor == null) {
            work.run();
        } else {
            executor.submit(work);
        }
    }

    /** Never throws: the candidate's message is saved, and Home shows it as waiting for a reply. */
    void candidateWrote(CandidateWrote event) {
        try {
            Message m = messages.findById(event.messageId()).orElse(null);
            if (m == null) {
                return;
            }
            Application a = m.getApplication();
            List<Message> before = messages.findByApplicationIdAndChannelOrderByCreatedAtAsc(a.getId(), MessageChannel.CANDIDATE).stream()
                    .filter(b -> b.getCreatedAt().isBefore(m.getCreatedAt())).toList();
            Message last = before.isEmpty() ? null : before.get(before.size() - 1);
            if (last != null && last.getAuthorType() == MessageAuthorType.CANDIDATE
                    && last.getCreatedAt().isAfter(m.getCreatedAt().minus(IN_A_ROW))) {
                return;
            }
            String to = whoAnswers(a, before);
            if (to == null) {
                return;
            }
            String name = a.getCandidate().getName();
            google.acting(mail, () -> mail.send(new MailClient.Email(to, name + " wrote to you about " + a.getJob().getTitle(),
                    name + " wrote in the chat about " + a.getJob().getTitle() + ":\n\n" + m.getBody() + "\n\n--\nRead it and answer in the chat: "
                            + address(event.baseUrl()) + "candidates/" + a.getId() + "?tab=candidate\nAn answer to this email doesn't reach them.")));
        } catch (CalendarNotConnectedException e) {
            log.info("Nobody was emailed about a candidate's message: no Google account is connected");
        } catch (RuntimeException e) {
            log.warn("The team wasn't emailed about a candidate's message: {}", e.getMessage());
        }
    }

    /** Whoever wrote to them last, else who made the opening, else the connected account; only people who can answer. */
    private String whoAnswers(Application a, List<Message> before) {
        List<AppUser> team = members.activeUsers().stream().filter(u -> accessPolicy.has(u, Capability.MESSAGE_CANDIDATES)).toList();
        Stream<String> wrote = before.reversed().stream().filter(b -> b.getAuthorType() == MessageAuthorType.STAFF).map(Message::getAuthorEmail);
        return Stream.concat(wrote, Stream.of(Objects.toString(a.getJob().getCreatedBy(), ""), Objects.toString(google.accountEmail(), "")))
                .filter(e -> team.stream().anyMatch(u -> u.getEmail().equalsIgnoreCase(e))).findFirst().orElse(null);
    }
}
