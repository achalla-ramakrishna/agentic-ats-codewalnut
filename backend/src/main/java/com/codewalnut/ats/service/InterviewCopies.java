package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * INT-58: who is copied on the emails to an interview's interviewers: whoever books it and the people an admin ticked under
 * Users. Only staff who see candidates, because the email carries the candidate's work and email address.
 */
@Component
@RequiredArgsConstructor
class InterviewCopies {

    private final Members members;
    private final AccessPolicy accessPolicy;

    List<AppUser> of(AppUser booker) {
        Map<String, AppUser> out = new LinkedHashMap<>();
        Stream.concat(Stream.of(booker), members.copiedOnInterviews().stream())
                .filter(u -> u.isActive() && accessPolicy.has(u, Capability.VIEW_CANDIDATES))
                .forEach(u -> out.putIfAbsent(u.getEmail().toLowerCase(Locale.ROOT), u));
        return List.copyOf(out.values());
    }
}
