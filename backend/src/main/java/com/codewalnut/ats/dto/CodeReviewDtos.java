package com.codewalnut.ats.dto;

import com.codewalnut.ats.client.CodeReviewer.Action;
import com.codewalnut.ats.client.CodeReviewer.Status;
import com.codewalnut.ats.client.CodeReviewer.Talk;
import com.codewalnut.ats.client.CodeReviewer.TestEvidence;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** ASMT-58: the AI's review of a coding assignment, as a score sheet. */
public final class CodeReviewDtos {

    private CodeReviewDtos() {}

    /** note: what this candidate was asked for, when it isn't the starter repository's own brief. */
    public record RunRequest(@Size(max = 1000) String note) {}

    /** started: how many reviews began now; waiting: work that waits for its review and has a sheet, or is being read. */
    public record StartedAll(int started, int waiting) {}

    /**
     * status: RUNNING, DONE or FAILED (problem says why). score and summary are of the last finished sheet, null before there is one.
     * outdated: the candidate handed in another link since.
     */
    public record Summary(String status, String problem, Integer score, String summary, List<Score> scores, int warnings, Instant finishedAt, String note,
            boolean outdated) {}

    public record Score(String label, int points, int most, String reason) {}

    /** A place in the code: url opens exactly that line of the version that was reviewed. */
    public record Place(String label, String url) {}

    public record Check(String id, String label, Status status, String evidence, String gap, List<Place> places) {}

    public record Point(String title, String text, List<Place> places) {}

    /** Everything on the sheet, as it was when the review finished. filesRead: files a person wrote; commits: null when unknown. */
    public record ScoreSheet(String assignment, String repoUrl, String workUrl, String what, String commit, Integer commits, String checksOnGitHub, int filesRead,
            List<String> notRead, String note, int score, String summary, List<Score> scores, List<Check> checks, List<Point> strengths,
            List<Point> backend, List<Point> frontend, List<TestEvidence> tests, String aiUse, List<Point> warnings, List<Action> plan, List<Talk> pairing) {}
}
