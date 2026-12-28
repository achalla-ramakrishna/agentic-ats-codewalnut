-- PIPE-60: each check of the connected account's email, calendar and Google Meet, and what it changed.
CREATE TABLE hiring_check (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    started_at DATETIME(6) NOT NULL,
    finished_at DATETIME(6) NULL,
    started_by VARCHAR(20) NOT NULL,
    changes_json MEDIUMTEXT NULL,
    problem VARCHAR(2000) NULL,
    INDEX ix_hiring_check_time (company_id, started_at),
    CONSTRAINT fk_hiring_check_company FOREIGN KEY (company_id) REFERENCES company (id)
);

-- Whether the connected account allows reading who joined its Google Meet calls.
ALTER TABLE autopilot_account ADD COLUMN can_see_meets BOOLEAN NOT NULL DEFAULT FALSE;

-- INT-55: an interview found in the connected Google Calendar, what the candidate answered to the invitation, and who joined.
ALTER TABLE interview
    ADD COLUMN from_calendar BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN candidate_reply VARCHAR(20) NULL,
    ADD COLUMN joined VARCHAR(1000) NULL;
CREATE INDEX idx_interview_calendar_event ON interview (company_id, calendar_event_id);
