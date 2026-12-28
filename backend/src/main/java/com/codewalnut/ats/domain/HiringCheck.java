package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** PIPE-60: one check of the connected account's email, calendar and Google Meet, and what it changed. */
@Entity
@Table(name = "hiring_check")
@Getter
@Setter
@NoArgsConstructor
public class HiringCheck extends CompanyOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    /** Null while it runs, and when the app stopped in the middle. */
    @Column(name = "finished_at")
    private Instant finishedAt;

    /** OPENED (someone opened the app), BUTTON or TIMER. */
    @Column(name = "started_by", nullable = false, length = 20)
    private String startedBy;

    /** HiringSyncDtos.Change, as a list. */
    @Column(name = "changes_json", columnDefinition = "MEDIUMTEXT")
    private String changesJson;

    /** What couldn't be read, in plain words. */
    @Column(length = 2000)
    private String problem;
}
