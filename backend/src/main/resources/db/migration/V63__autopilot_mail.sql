-- PIPE-50: emails the Autopilot read from its connected inbox (gmail.readonly), so each is handled once:
-- candidate replies, Fathom / Google Meet recaps and emailed résumés.
CREATE TABLE autopilot_mail (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    message_id VARCHAR(100) NOT NULL,
    from_email VARCHAR(254) NULL,
    subject VARCHAR(500) NULL,
    kind VARCHAR(30) NOT NULL,
    outcome TEXT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    INDEX ix_autopilot_mail_time (company_id, created_at),
    CONSTRAINT uq_autopilot_mail_message UNIQUE (company_id, message_id),
    CONSTRAINT fk_autopilot_mail_company FOREIGN KEY (company_id) REFERENCES company (id)
);

-- Whether the connected Autopilot account granted read access to its inbox.
ALTER TABLE autopilot_account ADD COLUMN can_read BOOLEAN NOT NULL DEFAULT FALSE;
