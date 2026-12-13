package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.InductionSession;
import com.codewalnut.ats.security.CompanyScope;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Every few minutes, sends the induction reminders now due (ONB-34, ADR-0043), each as the session's company
 * (ADR-0034). Off in tests (ats.induction.reminders=false), which call the service with their own clock.
 */
@Slf4j
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "ats.induction.reminders", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class InductionReminderJob {

    private final InductionReminderService reminders;
    private final CompanyScope companyScope;

    @Scheduled(fixedDelayString = "${ats.induction.reminder-ms:300000}", initialDelayString = "${ats.induction.reminder-ms:300000}")
    public void run() {
        Instant now = Instant.now();
        for (UUID id : reminders.due(now)) {
            try {
                companyScope.runAsOwnerOf(InductionSession.class, id, () -> reminders.remindAuto(id, now));
            } catch (RuntimeException e) {
                log.warn("Induction reminder for session {} failed: {}", id, e.getMessage());
            }
        }
    }
}
