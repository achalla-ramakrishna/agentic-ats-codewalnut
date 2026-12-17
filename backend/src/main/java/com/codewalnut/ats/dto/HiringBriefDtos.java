package com.codewalnut.ats.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** PIPE-42: the daily hiring brief, worked out from Grove's own records. */
public final class HiringBriefDtos {

    private HiringBriefDtos() {}

    public record Brief(LocalDate date, String headline, Totals totals, List<Opening> openings, List<Day> days,
            List<Decision> decisions, Instant generatedAt) {}

    public record Totals(int applications, int coffeeChatsSent, int aiSubmissions, int selectedForInterview) {}

    /** seats: null when the opening has no headcount set. */
    public record Opening(String id, String title, Integer seats, int applications, int resumes, int coffeeChatsSent,
            int coffeeChatsTaken, int aiSent, int aiSubmitted, int reviewed, int selectedForInterview, int interviewed,
            int shortlisted, int offers, int codingSent, int codingSubmitted) {}

    public record Slot(Instant startAt, Instant endAt, String candidate, String interviewers, String opening, String title) {}

    /** label: e.g. "Wed 16 Dec"; counts per opening title. */
    public record Day(LocalDate date, String label, List<Slot> interviews, List<Count> byOpening) {}

    public record Count(String opening, int count) {}

    /** kind: WINDOWS_GIVEN, SELECT_NOT_MOVED, SPLIT_VERDICT, WAITING_REVIEW, RESUMES_FAILED, NO_INTERVIEW_BOOKED. */
    public record Decision(String kind, String title, String detail, String link) {}
}
