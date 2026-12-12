-- ONB-17: the new hire's portal invite is emailed automatically when a packet starts (ADR-0039).
-- invite_status: NULL for packets started before this (invite sent by hand), PENDING (send as soon as there is an
-- email and a step for the new hire), SENT, or NOT_SENT (invite_problem says why; HR can send it again).
ALTER TABLE onboarding_packet
    ADD COLUMN invite_status VARCHAR(20) NULL,
    ADD COLUMN invite_sent_at TIMESTAMP(6) NULL,
    ADD COLUMN invite_sent_to VARCHAR(254) NULL,
    ADD COLUMN invite_sent_by VARCHAR(254) NULL,
    ADD COLUMN invite_problem VARCHAR(300) NULL;
