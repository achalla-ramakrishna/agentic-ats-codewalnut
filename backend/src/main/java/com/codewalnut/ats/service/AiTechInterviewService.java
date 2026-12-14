package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.dto.AiInterviewDtos.TechSendResult;
import com.codewalnut.ats.dto.AssessmentDtos.SendTestRequest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The step after the AI Coffee Chat (AINT-33): send the AI Tech Interview to the candidates the team picked. Each
 * candidate is sent in their own transaction, so one who can't be sent (no email, already has it open) doesn't stop
 * the others.
 */
@Service
@RequiredArgsConstructor
public class AiTechInterviewService {

    static final int MAX_AT_ONCE = 100;

    private final AiInterviewService interviews;
    private final AssessmentInviteService inviteService;

    public TechSendResult send(AppUser actor, List<UUID> applicationIds, int dueDays, boolean sendEmail, String baseUrl) {
        if (applicationIds == null || applicationIds.isEmpty()) {
            throw new IllegalArgumentException("applicationIds: pick at least one candidate");
        }
        if (applicationIds.size() > MAX_AT_ONCE) {
            throw new IllegalArgumentException("applicationIds: send to at most " + MAX_AT_ONCE + " at a time");
        }
        List<UUID> sent = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (UUID applicationId : new LinkedHashSet<>(applicationIds)) {
            try {
                UUID techCall = interviews.techCallFor(actor, applicationId);
                var result = inviteService.send(actor, applicationId,
                        new SendTestRequest(techCall, dueDays, sendEmail, false, null), baseUrl);
                sent.add(result.invite().id());
            } catch (org.springframework.security.access.AccessDeniedException e) {
                throw e;
            } catch (RuntimeException e) {
                skipped.add(e.getMessage());
            }
        }
        return new TechSendResult(sent, skipped);
    }
}
