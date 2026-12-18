-- PIPE-43: the hiring Autopilot. Per opening, an agent moves candidates forward (Coffee Chat → AI interview → coding
-- assignment → personal interview booked on Google Meet), reminds, and sends soft rejections (after approval unless
-- turned off), emailing from one connected Google account that works while nobody is signed in.
CREATE TABLE autopilot_account (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    email VARCHAR(254) NOT NULL,
    refresh_token TEXT NOT NULL,
    connected_by VARCHAR(254) NOT NULL,
    connected_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uq_autopilot_account_company UNIQUE (company_id),
    CONSTRAINT fk_autopilot_account_company FOREIGN KEY (company_id) REFERENCES company (id)
);

CREATE TABLE autopilot_setting (
    job_id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    owner_email VARCHAR(254) NOT NULL,
    resume_min INT NOT NULL,
    chat_min INT NOT NULL,
    interview_min INT NOT NULL,
    reject_below INT NOT NULL,
    coffee_chat BOOLEAN NOT NULL,
    ai_interview BOOLEAN NOT NULL,
    need_reviewer BOOLEAN NOT NULL,
    coding_template VARCHAR(30) NULL,
    coding_revision VARCHAR(100) NULL,
    coding_reviewer VARCHAR(254) NULL,
    interviewers TEXT NULL,
    scheduler_email VARCHAR(254) NULL,
    interview_minutes INT NOT NULL,
    reject_enabled BOOLEAN NOT NULL,
    reject_ask BOOLEAN NOT NULL,
    notify_emails TEXT NULL,
    last_digest_at TIMESTAMP(6) NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    INDEX ix_autopilot_setting_company (company_id),
    CONSTRAINT fk_autopilot_setting_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_autopilot_setting_job FOREIGN KEY (job_id) REFERENCES job_opening (id) ON DELETE CASCADE
);

CREATE TABLE autopilot_action (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    job_id BINARY(16) NOT NULL,
    application_id BINARY(16) NOT NULL,
    kind VARCHAR(30) NOT NULL,
    ref_key VARCHAR(100) NULL,
    status VARCHAR(20) NOT NULL,
    detail TEXT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    done_at TIMESTAMP(6) NULL,
    INDEX ix_autopilot_action_job (job_id, created_at),
    INDEX ix_autopilot_action_app (application_id),
    CONSTRAINT fk_autopilot_action_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_autopilot_action_app FOREIGN KEY (application_id) REFERENCES application (id) ON DELETE CASCADE
);
