package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.Message;
import com.codewalnut.ats.domain.MessageAuthorType;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.dto.MessageDtos.ChatPerson;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.MessageRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * MSG-29: who takes part in the team chat about a candidate. The hiring team ({@code MESSAGE_CANDIDATES}) reads all of it. A colleague who
 * can't open the candidate, such as an interviewer, takes part once they interview them or were sent a message in it, and reads only what
 * was sent to them and what they wrote.
 */
@Component
@RequiredArgsConstructor
class ChatPeople {

    private final AccessPolicy accessPolicy;
    private final Members members;
    private final MessageRepository messages;
    private final InterviewRepository interviews;

    boolean hires(AppUser user) {
        return accessPolicy.has(user, Capability.MESSAGE_CANDIDATES);
    }

    /** Refused (and audited) for whoever doesn't take part. */
    void require(AppUser user, Application a) {
        if (!hires(user) && !invited(user, a)) {
            accessPolicy.require(user, Capability.MESSAGE_CANDIDATES);
        }
    }

    private boolean invited(AppUser user, Application a) {
        String me = lower(user.getEmail());
        return accessPolicy.has(user, Capability.VIEW_INTERVIEWS) && interviews.findByApplicationIdOrderByStartAtDesc(a.getId()).stream()
                        .anyMatch(i -> i.getStatus() != InterviewStatus.CANCELLED && InterviewFeedbackService.onPanel(i, me))
                || team(a).stream().anyMatch(m -> m.sentTo().contains(me));
    }

    /** What this person reads of the team chat. */
    List<Message> visible(AppUser user, Application a) {
        String me = lower(user.getEmail());
        boolean all = hires(user);
        return team(a).stream().filter(m -> all || m.sentTo().contains(me)
                || m.getAuthorType() == MessageAuthorType.STAFF && m.getAuthorEmail().equalsIgnoreCase(me)).toList();
    }

    /** Whom this person can write to: any colleague for the hiring team; for the others the hiring team and who is in their chat. */
    List<ChatPerson> choices(AppUser user, Application a) {
        Set<String> in = new LinkedHashSet<>();
        for (Message m : visible(user, a)) {
            if (m.getAuthorType() == MessageAuthorType.STAFF) {
                in.add(lower(m.getAuthorEmail()));
            }
            in.addAll(m.sentTo());
        }
        boolean hires = hires(user);
        return members.activeUsers().stream()
                .filter(u -> !u.getEmail().equalsIgnoreCase(user.getEmail()) && !members.capabilitiesOf(u).isEmpty())
                .filter(u -> hires || hires(u) || in.contains(lower(u.getEmail())))
                .map(u -> new ChatPerson(u.getEmail(), u.getName() == null ? u.getEmail() : u.getName(), in.contains(lower(u.getEmail()))))
                .sorted(Comparator.comparing(ChatPerson::inChat).reversed().thenComparing(ChatPerson::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** The colleagues with these addresses; refused when one of them can't be written to. */
    List<AppUser> chosen(AppUser user, Application a, List<String> emails) {
        if (emails == null || emails.isEmpty()) {
            return List.of();
        }
        List<ChatPerson> choices = choices(user, a);
        List<AppUser> active = members.activeUsers();
        List<AppUser> out = new ArrayList<>();
        for (String email : new LinkedHashSet<>(emails.stream().map(ChatPeople::lower).toList())) {
            if (choices.stream().noneMatch(p -> p.email().equalsIgnoreCase(email))) {
                throw new IllegalArgumentException("colleagues: choose people from the list");
            }
            active.stream().filter(u -> u.getEmail().equalsIgnoreCase(email)).findFirst().ifPresent(out::add);
        }
        return out;
    }

    private List<Message> team(Application a) {
        return messages.findByApplicationIdAndChannelOrderByCreatedAtAsc(a.getId(), MessageChannel.TEAM);
    }

    static String lower(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }
}
