-- ASMT-50: a hands-on coding assignment per opening, drafted from the JD, approved by the interviewers, and worked on
-- live by candidates (screen shared, AI tools allowed) from a private link; the interviewer scores a rubric.
CREATE TABLE hands_on_assignment (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    job_id BINARY(16) NOT NULL,
    title VARCHAR(200) NOT NULL,
    brief TEXT NOT NULL,
    requirements TEXT NULL,
    open_questions TEXT NULL,
    deliverables TEXT NULL,
    rubric TEXT NULL,
    walkthrough TEXT NULL,
    minutes INT NOT NULL,
    status VARCHAR(30) NOT NULL,
    drafted_by_ai BOOLEAN NOT NULL DEFAULT FALSE,
    asked TEXT NULL,
    reviews_json TEXT NULL,
    created_by VARCHAR(254) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uq_hands_on_job UNIQUE (job_id),
    INDEX ix_hands_on_company (company_id),
    CONSTRAINT fk_hands_on_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_hands_on_job FOREIGN KEY (job_id) REFERENCES job_opening (id)
);

CREATE TABLE hands_on_session (
    token VARCHAR(64) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    assignment_id BINARY(16) NOT NULL,
    application_id BINARY(16) NOT NULL,
    created_by VARCHAR(254) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    opened_at TIMESTAMP(6) NULL,
    submitted_at TIMESTAMP(6) NULL,
    repo_url VARCHAR(500) NULL,
    candidate_notes TEXT NULL,
    scores_json TEXT NULL,
    interviewer_notes TEXT NULL,
    verdict VARCHAR(20) NULL,
    scored_by VARCHAR(254) NULL,
    scored_at TIMESTAMP(6) NULL,
    CONSTRAINT uq_hands_on_session_app UNIQUE (assignment_id, application_id),
    INDEX ix_hands_on_session_company (company_id),
    CONSTRAINT fk_hands_on_session_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_hands_on_session_assignment FOREIGN KEY (assignment_id) REFERENCES hands_on_assignment (id) ON DELETE CASCADE,
    CONSTRAINT fk_hands_on_session_app FOREIGN KEY (application_id) REFERENCES application (id) ON DELETE CASCADE
);
