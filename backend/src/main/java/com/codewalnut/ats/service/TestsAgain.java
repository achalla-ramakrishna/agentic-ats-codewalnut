package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.MessageChannel;
import com.codewalnut.ats.dto.MessageDtos.PostMessageRequest;
import com.codewalnut.ats.repository.ApplicationRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * INT-65: opens the tests a candidate didn't finish for a few more days and reminds them, in one email about both. Without the email
 * nothing is opened.
 */
@Service
@RequiredArgsConstructor
public class TestsAgain {

    private static final DateTimeFormatter UNTIL = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);

    private final ApplicationRepository applications;
    private final OpeningDashboardService dashboards;
    private final AssessmentInviteService invites;
    private final TakeHomeService takeHomes;
    private final MessageService messages;

    @Transactional
    public void open(AppUser actor, UUID applicationId, String baseUrl) {
        Application a = applications.findById(applicationId).orElseThrow(() -> new NotFoundException("Candidate not found"));
        ScoutPlan.Missed m = ScoutPlan.missed(a, dashboards.load(Set.of(applicationId)), Instant.now());
        if (m == null) {
            throw new IllegalStateException("nothing is left to finish");
        }
        Instant until = LocalDate.now(AutopilotEngine.INDIA).plusDays(ScoutPlan.MORE_DAYS).atTime(23, 59).atZone(AutopilotEngine.INDIA).toInstant();
        if (m.ai() != null) {
            invites.extend(actor, List.of(m.ai().getId()), ScoutPlan.MORE_DAYS);
        }
        ScoutWords.Mail mail = ScoutWords.again(a, m.ai() == null ? null : AssessmentInviteService.link(baseUrl, m.ai()),
                m.ai() == null ? 0 : m.ai().getAssessment().getDurationMinutes(), m.code() == null ? null : takeHomes.openAgain(actor, m.code().getId(), until, baseUrl),
                m.code() == null ? 0 : m.code().getEffortHours(), UNTIL.format(until.atZone(AutopilotEngine.INDIA)));
        if (!messages.post(actor, applicationId, new PostMessageRequest(MessageChannel.CANDIDATE, mail.body(), mail.subject(), true, false, mail.template()), baseUrl).emailed()) {
            throw new IllegalStateException("the email didn't go out");
        }
    }
}
