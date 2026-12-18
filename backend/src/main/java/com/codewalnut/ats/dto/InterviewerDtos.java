package com.codewalnut.ats.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** PIPE-44: interviewers and the skills they interview for. */
public final class InterviewerDtos {

    private InterviewerDtos() {}

    /** matches: this interviewer's skills that the opening (and candidate) need; upcoming: interviews booked ahead. */
    public record Interviewer(String name, String email, List<String> skills, List<String> matches, int upcoming) {}

    public record SkillsRequest(@NotBlank @Size(max = 254) String email, @Size(max = 30) List<@Size(max = 60) String> skills) {}
}
