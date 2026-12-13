-- ONB-37: the new hire's company email. Once set, they sign in to the portal with it, not their personal email.
ALTER TABLE onboarding_packet
    ADD COLUMN work_email VARCHAR(254) NULL,
    ADD COLUMN work_email_set_at DATETIME(6) NULL,
    ADD COLUMN work_email_set_by_id BINARY(16) NULL;
CREATE INDEX idx_onboarding_packet_work_email ON onboarding_packet (work_email);

-- The task that creates the company email asks its owner for the address.
ALTER TABLE onboarding_template_task ADD COLUMN work_email BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE onboarding_task ADD COLUMN work_email BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE onboarding_template_task SET work_email = TRUE WHERE title = 'Create the company email ID';
UPDATE onboarding_task SET work_email = TRUE WHERE title = 'Create the company email ID';
