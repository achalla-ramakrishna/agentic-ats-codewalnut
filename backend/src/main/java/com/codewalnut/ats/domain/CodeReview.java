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

/** ASMT-58: the AI's review of the code handed in for one assignment. People decide; this only prepares scores and evidence. */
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
    /** problem says why; the sheet of an earlier run stays. */
    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "take_home_id", nullable = false)
    private UUID takeHomeId;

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

    /** Out of 100. */
    @Column
    private Integer score;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(length = 100)
    private String model;

    @Column(name = "input_tokens")
    private Long inputTokens;

    @Column(name = "output_tokens")
    private Long outputTokens;
}
