package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.DailyUpdateDtos.Recipient;
import com.codewalnut.ats.dto.DailyUpdateDtos.RecipientRequest;
import com.codewalnut.ats.dto.DailyUpdateDtos.SaveRequest;
import com.codewalnut.ats.dto.DailyUpdateDtos.SendRequest;
import com.codewalnut.ats.dto.DailyUpdateDtos.Update;
import com.codewalnut.ats.dto.DailyUpdateDtos.UpdateRow;
import com.codewalnut.ats.dto.DailyUpdateDtos.Updates;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.DailyUpdateService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** PIPE-68: the daily updates by email, written from the progress of the day. Only {@code /send} sends anything. */
@RestController
@RequiredArgsConstructor
public class DailyUpdateController {

    private final DailyUpdateService updates;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/daily-updates")
    public Updates today() {
        return updates.today(currentUserService.require());
    }

    @PutMapping("/api/v1/daily-updates/{recipientId}")
    public Update save(@PathVariable UUID recipientId, @Valid @RequestBody SaveRequest request) {
        return updates.save(currentUserService.require(), recipientId, request);
    }

    @DeleteMapping("/api/v1/daily-updates/{recipientId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void startAgain(@PathVariable UUID recipientId) {
        updates.startAgain(currentUserService.require(), recipientId);
    }

    @PostMapping("/api/v1/daily-updates/{recipientId}/send")
    public Update send(@PathVariable UUID recipientId, @Valid @RequestBody SendRequest request) {
        return updates.send(currentUserService.require(), recipientId, request.revision());
    }

    @PutMapping("/api/v1/daily-updates/{recipientId}/candidates/{applicationId}")
    public UpdateRow addCandidate(@PathVariable UUID recipientId, @PathVariable UUID applicationId) {
        return updates.addCandidate(currentUserService.require(), recipientId, applicationId);
    }

    @DeleteMapping("/api/v1/daily-updates/{recipientId}/candidates/{applicationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeCandidate(@PathVariable UUID recipientId, @PathVariable UUID applicationId) {
        updates.removeCandidate(currentUserService.require(), recipientId, applicationId);
    }

    @PostMapping("/api/v1/daily-update-readers")
    @ResponseStatus(HttpStatus.CREATED)
    public Recipient addReader(@Valid @RequestBody RecipientRequest request) {
        return updates.addReader(currentUserService.require(), request);
    }

    @PutMapping("/api/v1/daily-update-readers/{id}")
    public Recipient changeReader(@PathVariable UUID id, @Valid @RequestBody RecipientRequest request) {
        return updates.changeReader(currentUserService.require(), id, request);
    }

    @DeleteMapping("/api/v1/daily-update-readers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeReader(@PathVariable UUID id) {
        updates.removeReader(currentUserService.require(), id);
    }
}
