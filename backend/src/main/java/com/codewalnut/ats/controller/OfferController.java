package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.OfferDtos.AnswerRequest;
import com.codewalnut.ats.dto.OfferDtos.ApproveRequest;
import com.codewalnut.ats.dto.OfferDtos.OfferList;
import com.codewalnut.ats.dto.OfferDtos.OfferRequest;
import com.codewalnut.ats.dto.OfferDtos.OfferView;
import com.codewalnut.ats.dto.OfferDtos.ReasonRequest;
import com.codewalnut.ats.dto.OfferDtos.SendOfferRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.OfferService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** OFR-10…OFR-15: HR makes the offer, Finance approves it, HR sends it. */
@RestController
@RequiredArgsConstructor
public class OfferController {

    private final OfferService offers;
    private final CurrentUserService currentUserService;

    @GetMapping("/api/v1/offers")
    public OfferList list() {
        return offers.list(currentUserService.require());
    }

    @GetMapping("/api/v1/offers/{id}")
    public OfferView open(@PathVariable UUID id) {
        return offers.open(currentUserService.require(), id);
    }

    @PostMapping("/api/v1/applications/{id}/offers")
    @ResponseStatus(HttpStatus.CREATED)
    public OfferView make(@PathVariable UUID id, @Valid @RequestBody OfferRequest request) {
        return offers.make(currentUserService.require(), id, request);
    }

    @PutMapping("/api/v1/offers/{id}")
    public OfferView change(@PathVariable UUID id, @Valid @RequestBody OfferRequest request) {
        return offers.change(currentUserService.require(), id, request);
    }

    @PostMapping("/api/v1/offers/{id}/submit")
    public OfferView submit(@PathVariable UUID id) {
        return offers.submit(currentUserService.require(), id, base());
    }

    @PostMapping("/api/v1/offers/{id}/approve")
    public OfferView approve(@PathVariable UUID id, @Valid @RequestBody ApproveRequest request) {
        return offers.approve(currentUserService.require(), id, request.seen(), base());
    }

    @PostMapping("/api/v1/offers/{id}/send-back")
    public OfferView sendBack(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return offers.sendBack(currentUserService.require(), id, request.reason(), base());
    }

    @PostMapping("/api/v1/offers/{id}/send")
    public OfferView send(@PathVariable UUID id, @Valid @RequestBody SendOfferRequest request) {
        return offers.send(currentUserService.require(), id, request.email());
    }

    @PostMapping("/api/v1/offers/{id}/answer")
    public OfferView answer(@PathVariable UUID id, @Valid @RequestBody AnswerRequest request) {
        return offers.answer(currentUserService.require(), id, request);
    }

    @PostMapping("/api/v1/offers/{id}/withdraw")
    public OfferView withdraw(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return offers.withdraw(currentUserService.require(), id, request.reason());
    }

    private static String base() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString();
    }
}
