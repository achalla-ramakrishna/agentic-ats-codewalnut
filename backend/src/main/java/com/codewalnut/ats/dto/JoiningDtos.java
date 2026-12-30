package com.codewalnut.ats.dto;

import jakarta.validation.constraints.Size;
import java.time.Instant;

/** CAND-13 "Will they join?". */
public final class JoiningDtos {

    private JoiningDtos() {}

    /** from: where it was said, such as "AI interview"; null when the hiring team wrote it down. at: when it was said, if known. */
    public record Fact(String text, String from, Instant at) {}

    /** A fact nobody knows yet is null. seesPay: false leaves out both salaries, and amounts in the other texts. */
    public record Joining(Fact availableFrom, Fact noticePeriod, Fact currentPay, Fact expectedPay, Fact otherOffers, Fact goodToKnow,
            boolean seesPay, String savedBy, Instant savedAt) {}

    public record JoiningRequest(
            @Size(max = 200) String availableFrom,
            @Size(max = 200) String noticePeriod,
            @Size(max = 200) String currentPay,
            @Size(max = 200) String expectedPay,
            @Size(max = 500) String otherOffers,
            @Size(max = 1000) String goodToKnow) {}
}
