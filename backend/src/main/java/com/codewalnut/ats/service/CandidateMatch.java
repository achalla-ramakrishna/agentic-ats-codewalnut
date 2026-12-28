package com.codewalnut.ats.service;

import com.codewalnut.ats.config.AuthProperties;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Candidate;
import com.codewalnut.ats.domain.JobStatus;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.CandidateRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** PIPE-60: whose email or meeting this is, by email address, and which of their applications it belongs to. */
@Component
@RequiredArgsConstructor
class CandidateMatch {

    private final CandidateRepository candidates;
    private final ApplicationRepository applications;
    private final AuthProperties auth;

    /** Null for our own people and for anyone who isn't a candidate. */
    Candidate candidate(String email) {
        return email == null || email.isBlank() || auth.isAllowedEmail(email) ? null
                : candidates.findByEmail(email.strip().toLowerCase(Locale.ROOT)).orElse(null);
    }

    List<Application> applications(Candidate candidate) {
        return applications.findByCandidateIdOrderByCreatedAtDesc(candidate.getId());
    }

    /**
     * The one the text names, else the one that is furthest along; people still in the process first. Null when every opening they
     * applied to is closed.
     */
    static Application best(List<Application> theirs, String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        return theirs.stream().filter(a -> a.getJob().getStatus() != JobStatus.CLOSED)
                .min(Comparator.comparing((Application a) -> a.getStage().isExit())
                        .thenComparing(a -> !t.contains(a.getJob().getTitle().toLowerCase(Locale.ROOT)))
                        .thenComparing(a -> -a.getStage().current().ordinal())
                        .thenComparing(Application::getCreatedAt, Comparator.reverseOrder()))
                .orElse(null);
    }
}
