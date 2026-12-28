package com.codewalnut.ats.dto;

import com.codewalnut.ats.client.CodeReviewer.Action;
import com.codewalnut.ats.client.CodeReviewer.Severity;
import com.codewalnut.ats.client.CodeReviewer.Status;
import com.codewalnut.ats.client.CodeReviewer.Talk;
import com.codewalnut.ats.client.CodeReviewer.TestEvidence;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** ASMT-58, ASMT-59: the AI's reviews of a coding assignment, each a score sheet that stays. */
public final class CodeReviewDtos {

    private CodeReviewDtos() {}

    /** note: what this candidate was asked for, when it isn't the starter repository's own brief. */
    public record RunRequest(@Size(max = 1000) String note) {}

    /** started: how many reviews began now; waiting: work that waits for its review and has a sheet, or is being read. */
    public record StartedAll(int started, int waiting) {}

    /** ASMT-59: someone on our side ran the candidate's tests. note: what they ran and what happened. */
    public record TestsRunRequest(@NotNull Boolean passed, @NotBlank @Size(max = 1000) String note) {}

    /**
     * status: of the newest review: RUNNING, DONE, FAILED or BLOCKED (problem says why). The rest is the last finished sheet's, null before
     * there is one. most: the points that could be judged, 100 for a full score. outdated: the candidate handed in another link since.
     */
    public record Summary(String status, String problem, Integer score, Integer most, String summary, List<Score> scores, int warnings, Instant finishedAt,
            String note, boolean outdated, int version) {

        public String total() {
            return CodeReviewDtos.total(score, most);
        }
    }

    /** A score out of fewer points can't be compared with a full one, so it never looks like one. */
    public static String total(int score, int most) {
        return most == 100 ? score + "/100" : score + " of " + most + " points, no full score";
    }

    /** An area; most is 0 when nothing in it was asked for or could be judged. */
    public record Score(String label, int points, int most, String reason) {}

    public enum MarkStatus { MET, PARTIAL, NOT_MET, NOT_ASKED, CANT_TELL }

    /** A sub-point (ASMT-59). was, correction: its points before the independent check changed something, and why; null when it didn't. */
    public record Mark(String id, String label, MarkStatus status, int points, int most, String finding, String gap, List<Place> places, Integer was, String correction) {}

    public record Gap(Severity severity, String title, String text, List<Place> places) {}

    /** Something else the independent check found wrong on the sheet. */
    public record Correction(String about, String why, List<Place> places) {}

    /** A place in the code: url opens exactly that line of the version that was reviewed. */
    public record Place(String label, String url) {}

    public record Check(String id, String label, Status status, String evidence, String gap, List<Place> places) {}

    public record Point(String title, String text, List<Place> places) {}

    /**
     * Everything on the sheet, as it was when the review finished. filesRead: files a person wrote; commits: null when unknown. standard:
     * CodeWalnut's scoring standard that was used, null for sheets from before the sub-points; those have no marks. checked: the
     * independent check was done.
     */
    public record ScoreSheet(String assignment, String repoUrl, String workUrl, String what, String commit, Integer commits, String checksOnGitHub, int filesRead,
            List<String> notRead, String note, int score, String summary, List<Score> scores, List<Check> checks, List<Point> strengths,
            List<Point> backend, List<Point> frontend, List<TestEvidence> tests, String aiUse, List<Point> warnings, List<Action> plan, List<Talk> pairing,
            int most, List<Mark> marks, List<Gap> gaps, String nextStep, String standard, boolean checked, List<Correction> corrections) {

        /** Sheets kept from before ASMT-59 have none of the last ones. */
        public ScoreSheet {
            most = standard == null ? 100 : most;
            marks = marks == null ? List.of() : marks;
            gaps = gaps == null ? List.of() : gaps;
            corrections = corrections == null ? List.of() : corrections;
        }
    }

    // ---- under the coding step ----

    /** Where the review stands. Whether the candidate passes is never part of it. */
    public enum State { SUBMITTED, READING, BLOCKED, FAILED, REVIEWED, VERIFIED }

    /** by: their name. */
    public record TestsRun(String by, Instant at, boolean passed, String note) {}

    /** severity: for gaps. */
    public record Line(String title, String text, Severity severity) {}

    /** One finished sheet. evidence: what the review rests on; corrected: how many things the independent check changed; toCheck: its warnings. */
    public record Version(UUID id, int number, Instant finishedAt, int score, int most, boolean outdated, String evidence, String standard, String workLabel,
            String workUrl, String commit, String commitUrl, boolean checked, int corrected, String note, String summary, List<Score> scores, List<Line> strengths,
            List<Line> gaps, String nextStep, List<Line> toCheck, TestsRun testsRun) {}

    /** pending: a finished review, and nobody accepted or rejected the work yet. versions: newest first. */
    public record Scorecard(UUID takeHomeId, State state, String problem, String workLabel, String workUrl, boolean pending, List<Version> versions) {}
}
