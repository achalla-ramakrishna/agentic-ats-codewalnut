package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * ASMT-58, ASMT-59: one review by the AI of the code handed in for an assignment. A finished one never changes, apart from who ran the
 * tests: reading the work again makes the next version. People decide; this only prepares scores and evidence.
 */
@Entity
@Table(name = "code_review")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class CodeReview extends CompanyOwned {

    /** Waiting for its turn, or being read now. */
    public static final String RUNNING = "RUNNING";
    public static final String DONE = "DONE";
    /** problem says why; the next try uses the same row. */
    public static final String FAILED = "FAILED";
    /** Like FAILED, but the candidate has to do something first: their repository can't be opened. */
    public static final String BLOCKED = "BLOCKED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "take_home_id", nullable = false)
    private UUID takeHomeId;

    /** 1 for the first review of this assignment. */
    @Column(nullable = false)
    private int version;

    @Column(nullable = false, length = 20)
    private String status;

    /** What this candidate was asked for when it differs from the starter repository's brief. */
    @Column(name = "scope_note", length = 1000)
    private String scopeNote;

    /** Null: it started by itself when the work came in. */
    @Column(name = "requested_by", length = 254)
    private String requestedBy;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(length = 500)
    private String problem;

    /** The finished sheet (CodeReviewDtos.ScoreSheet). */
    @Column(name = "sheet_json", columnDefinition = "MEDIUMTEXT")
    private String sheetJson;

    /** The points it got, out of most. */
    @Column
    private Integer score;

    /** The points that could be judged: 100 for a full score. */
    @Column
    private Integer most;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(length = 100)
    private String model;

    @Column(name = "input_tokens")
    private Long inputTokens;

    @Column(name = "output_tokens")
    private Long outputTokens;

    /** Someone on our side who ran the candidate's tests on their own computer; null when nobody did. */
    @Column(name = "tests_run_by", length = 254)
    private String testsRunBy;

    @Column(name = "tests_run_at")
    private Instant testsRunAt;

    @Column(name = "tests_passed")
    private Boolean testsPassed;

    /** What they ran and what happened. */
    @Column(name = "tests_note", length = 1000)
    private String testsNote;

    public boolean isFinished() {
        return sheetJson != null;
    }

    /** It ended without a sheet. */
    public boolean isStuck() {
        return FAILED.equals(status) || BLOCKED.equals(status);
    }
}
