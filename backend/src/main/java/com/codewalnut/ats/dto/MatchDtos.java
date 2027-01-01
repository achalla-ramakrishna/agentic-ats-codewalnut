package com.codewalnut.ats.dto;

/** ASMT-60: how well somebody on a review list fits their opening, and what that rests on. */
public final class MatchDtos {

    private MatchDtos() {}

    /**
     * Everything of 100, null: not known. points: the order of the list. jobFit: the résumé against the job description. projects: what the
     * opening works with, in the résumé's projects; left out once there is a code score. closed: why they come last, e.g. Rejected.
     */
    public record Match(Integer points, Integer jobFit, Integer projects, Integer aiInterview, Integer code, String closed) {}
}
