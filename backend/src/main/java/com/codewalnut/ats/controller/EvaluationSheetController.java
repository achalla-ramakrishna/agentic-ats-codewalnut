package com.codewalnut.ats.controller;

import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.AutopilotService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** PIPE-52: one candidate's evaluation sheet on demand (e.g. at Shortlisted), previewed and emailed from your Gmail. */
@RestController
@RequiredArgsConstructor
public class EvaluationSheetController {

    private final AutopilotService autopilot;
    private final MailClient mailClient;
    private final CurrentUserService currentUserService;

    public record SendRequest(@NotEmpty @Size(max = 20) List<@Email String> to) {}

    private static String base() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString();
    }

    @GetMapping("/api/v1/applications/{id}/evaluation-sheet")
    public Map<String, Object> preview(@PathVariable UUID id) {
        var actor = currentUserService.require();
        AutopilotService.Sheet sheet = autopilot.sheetFor(actor, id, base());
        return Map.of("subject", sheet.subject(), "body", sheet.body(), "hire", sheet.hire(), "to", autopilot.sheetRecipients(actor, id));
    }

    @PostMapping("/api/v1/applications/{id}/evaluation-sheet")
    public Map<String, Object> send(@PathVariable UUID id, @Valid @RequestBody SendRequest request) {
        var actor = currentUserService.require();
        AutopilotService.Sheet sheet = autopilot.sheetFor(actor, id, base());
        List<String> to = request.to().stream().map(e -> e.strip().toLowerCase(Locale.ROOT)).distinct().toList();
        for (String email : to) {
            mailClient.send(new MailClient.Email(email, sheet.subject(), sheet.body()));
        }
        return Map.of("sent", to.size(), "to", to);
    }
}
