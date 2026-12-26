-- ONB-48: a packet moves to Onboarding Grove with a one-time code; the copy here stays, locked.
ALTER TABLE onboarding_packet
    ADD COLUMN moved_at TIMESTAMP(6) NULL,
    ADD COLUMN moved_to VARCHAR(300) NULL;

-- Only a hash of the code is kept.
CREATE TABLE onboarding_packet_move (
    id BINARY(16) NOT NULL PRIMARY KEY,
    company_id BINARY(16) NOT NULL,
    packet_id BINARY(16) NOT NULL,
    code_hash CHAR(64) NOT NULL,
    created_by_id BINARY(16) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    used_at TIMESTAMP(6) NULL,
    UNIQUE KEY uq_onboarding_packet_move_code (code_hash),
    INDEX ix_onboarding_packet_move_packet (packet_id),
    CONSTRAINT fk_onboarding_packet_move_company FOREIGN KEY (company_id) REFERENCES company (id),
    CONSTRAINT fk_onboarding_packet_move_packet FOREIGN KEY (packet_id) REFERENCES onboarding_packet (id) ON DELETE CASCADE
);
