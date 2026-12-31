package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Message;
import com.codewalnut.ats.domain.MessageAuthorType;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.dto.AskDtos.Conversation;
import com.codewalnut.ats.dto.MessageDtos.MessageResponse;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ASK-13: Scout answers in the team chat about a candidate, when somebody of the hiring team asks it there. It looks things up as that
 * person, and only they can press what it prepared. The candidate and the client never see it, and it never writes to them.
 */
@Service
@RequiredArgsConstructor
public class ScoutInChat {

    /** Who wrote it, in place of an email address. */
    static final String AUTHOR = "scout";
    static final String NAME = "Scout";
    private static final int EARLIER = 12;
    private static final int LENGTH = 900;
    private static final int QUESTION = 2000;
    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH).withZone(ZoneId.of("Asia/Kolkata"));

    private final MessageService chats;
    private final ChatPeople people;
    private final MessageRepository messages;
    private final AskService ask;
    private final AccessPolicy accessPolicy;

    /** Answers the message this person just wrote in the team chat. */
    @Transactional
    public MessageResponse answer(AppUser actor, UUID applicationId, UUID messageId) {
        accessPolicy.require(actor, Capability.MESSAGE_CANDIDATES);
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        Application a = chats.teamChatOf(actor, applicationId);
        List<Message> all = people.visible(actor, a);
        int at = 0;
        while (at < all.size() && !all.get(at).getId().equals(messageId)) {
            at++;
        }
        if (at == all.size() || all.get(at).getAuthorType() != MessageAuthorType.STAFF || !all.get(at).getAuthorEmail().equalsIgnoreCase(actor.getEmail())) {
            throw new NotFoundException("Message not found");
        }
        if (at + 1 < all.size() && all.get(at + 1).getAuthorType() == MessageAuthorType.SCOUT) {
            throw new ConflictException("Scout answered this already");
        }
        String question = all.get(at).getBody().replaceFirst("(?iu)^\\W*scout\\b[\\s,:!.-]*", "").strip();
        String said = all.subList(Math.max(0, at - EARLIER), at).stream()
                .map(m -> name(m) + " (" + AT.format(m.getCreatedAt()) + "): " + plain(cut(PayWords.leaveOut(m.getBody()), LENGTH))).collect(Collectors.joining("\n"));
        Conversation answered = ask.ask(actor, null, question.isEmpty() ? "What is happening with this candidate, and what comes next?" : cut(question, QUESTION),
                new AskService.About(a.getCandidate().getName(), "About " + plain(a.getCandidate().getName()) + ", applicationId " + a.getId() + ", opening "
                        + plain(a.getJob().getTitle()) + (said.isEmpty() ? "" : "\n" + said)));
        return MessageResponse.from(messages.save(Message.builder()
                .application(a)
                .channel(MessageChannel.TEAM)
                .authorType(MessageAuthorType.SCOUT)
                .authorEmail(AUTHOR)
                .authorName(NAME)
                .body(answered.messages().getLast().text())
                .askConversationId(answered.id())
                .build()));
    }

    private static String name(Message m) {
        return plain(m.getAuthorName() == null ? m.getAuthorEmail() : m.getAuthorName());
    }

    /** Nothing written in the chat can end the part the AI reads as the chat. */
    private static String plain(String s) {
        return s.replace('<', '‹').replace('>', '›');
    }

    private static String cut(String s, int most) {
        return s.length() <= most ? s : s.substring(0, most).stripTrailing() + "…";
    }
}
