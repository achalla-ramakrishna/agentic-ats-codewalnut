-- ASMT-52: a take-home coding assignment from a starter repository (Greenfield: build from a spec; Repair: fix an
-- existing app). The candidate gets a private link, works in their own private repo and hands in a pull-request link;
-- a reviewer scores it. Tracked Sent → Opened → Submitted → Reviewed, separately from the hiring stage.
CREATE TABLE take_home (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    application_id BINARY(16) NOT NULL,
    token VARCHAR(64) NOT NULL,
    template VARCHAR(30) NOT NULL,
    repo_url VARCHAR(500) NOT NULL,
    revision VARCHAR(100) NOT NULL,
    effort_hours INT NOT NULL,
    due_at TIMESTAMP(6) NOT NULL,
    reviewer_email VARCHAR(254) NULL,
    reviewer_github VARCHAR(200) NULL,
    status VARCHAR(20) NOT NULL,
    sent_by VARCHAR(254) NOT NULL,
    sent_at TIMESTAMP(6) NOT NULL,
    opened_at TIMESTAMP(6) NULL,
    submitted_at TIMESTAMP(6) NULL,
    pr_url VARCHAR(500) NULL,
    candidate_notes TEXT NULL,
    scores_json TEXT NULL,
    review_notes TEXT NULL,
    verdict VARCHAR(20) NULL,
    reviewed_by VARCHAR(254) NULL,
    reviewed_at TIMESTAMP(6) NULL,
    CONSTRAINT uq_take_home_token UNIQUE (token),
    INDEX ix_take_home_company (company_id),
    INDEX ix_take_home_app (application_id),
    CONSTRAINT fk_take_home_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_take_home_app FOREIGN KEY (application_id) REFERENCES application (id) ON DELETE CASCADE
);
