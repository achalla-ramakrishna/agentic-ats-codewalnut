-- ASMT-58: the AI's review of the code a candidate handed in, as a score sheet. One per assignment; a new run replaces the last one
-- once it is done. It decides nothing: take_home keeps the reviewer's own decision.
CREATE TABLE code_review (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    take_home_id BINARY(16) NOT NULL,
    status VARCHAR(20) NOT NULL,
    scope_note VARCHAR(1000) NULL,
    requested_by VARCHAR(254) NULL,
    requested_at DATETIME(6) NOT NULL,
    problem VARCHAR(500) NULL,
    sheet_json MEDIUMTEXT NULL,
    score INT NULL,
    finished_at DATETIME(6) NULL,
    model VARCHAR(100) NULL,
    input_tokens BIGINT NULL,
    output_tokens BIGINT NULL,
    CONSTRAINT uq_code_review_take_home UNIQUE (take_home_id),
    CONSTRAINT fk_code_review_take_home FOREIGN KEY (take_home_id) REFERENCES take_home (id) ON DELETE CASCADE,
    CONSTRAINT fk_code_review_company FOREIGN KEY (company_id) REFERENCES company (id)
);
