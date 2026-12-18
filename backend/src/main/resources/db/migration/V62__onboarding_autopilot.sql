-- ONB-41: the Onboarding Autopilot. Once per company it chases task owners before and on due dates, escalates
-- overdue work, nudges new hires about their portal, reminds approvers, follows up induction time proposals and
-- sends a Day-1 readiness check, emailing from the company's connected Autopilot Google account (PIPE-43).
CREATE TABLE onboarding_autopilot (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    owner_email VARCHAR(254) NOT NULL,
    remind_before_days INT NOT NULL,
    escalate_after_days INT NOT NULL,
    escalate_to TEXT NULL,
    nudge_new_hire BOOLEAN NOT NULL,
    approval_after_hours INT NOT NULL,
    induction_followup BOOLEAN NOT NULL,
    day1_days INT NOT NULL,
    notify_emails TEXT NULL,
    last_digest_at TIMESTAMP(6) NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    CONSTRAINT uq_onboarding_autopilot_company UNIQUE (company_id),
    CONSTRAINT fk_onboarding_autopilot_company FOREIGN KEY (company_id) REFERENCES company (id)
);

CREATE TABLE onboarding_autopilot_action (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    packet_id BINARY(16) NULL,
    kind VARCHAR(30) NOT NULL,
    ref_key VARCHAR(150) NOT NULL,
    status VARCHAR(20) NOT NULL,
    detail TEXT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    INDEX ix_onb_autopilot_action_time (company_id, created_at),
    CONSTRAINT uq_onb_autopilot_action_ref UNIQUE (company_id, ref_key),
    CONSTRAINT fk_onb_autopilot_action_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_onb_autopilot_action_packet FOREIGN KEY (packet_id) REFERENCES onboarding_packet (id) ON DELETE CASCADE
);
