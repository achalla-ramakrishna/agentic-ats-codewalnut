-- INT-50: why the interviewer accepted or rejected the candidate. Required from now on; null on older feedback. Staff only.
ALTER TABLE interview_feedback ADD COLUMN decision_reason TEXT NULL;

-- ASMT-55: the coding reviewer's comments, what was good, what to improve, what to ask, and the reason; and an unfinished review.
ALTER TABLE take_home ADD COLUMN review_detail_json MEDIUMTEXT NULL;
ALTER TABLE take_home ADD COLUMN review_draft_json MEDIUMTEXT NULL;

-- OFR-10: an offer HR makes and Finance approves before it is sent. Pay is per year. Only some staff may see it (OFR-14).
CREATE TABLE offer (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    application_id BINARY(16) NOT NULL,
    status VARCHAR(20) NOT NULL,
    job_title VARCHAR(200) NOT NULL,
    fixed_pay BIGINT NOT NULL,
    variable_pay BIGINT NOT NULL,
    joining_bonus BIGINT NOT NULL,
    joining_date DATE NOT NULL,
    reply_by DATE NOT NULL,
    note_for_finance TEXT NULL,
    created_by VARCHAR(254) NOT NULL,
    submitted_by VARCHAR(254) NULL,
    submitted_at TIMESTAMP(6) NULL,
    decided_by VARCHAR(254) NULL,
    decided_at TIMESTAMP(6) NULL,
    decision_note TEXT NULL,
    sent_by VARCHAR(254) NULL,
    sent_at TIMESTAMP(6) NULL,
    answered_at TIMESTAMP(6) NULL,
    answer_note TEXT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    INDEX ix_offer_application (application_id, created_at),
    INDEX ix_offer_status (company_id, status),
    CONSTRAINT fk_offer_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_offer_application FOREIGN KEY (application_id) REFERENCES application (id) ON DELETE CASCADE
);
