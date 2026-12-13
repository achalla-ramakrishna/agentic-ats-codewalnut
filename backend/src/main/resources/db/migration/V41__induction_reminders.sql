-- ONB-34 (ADR-0043): reminders for induction sessions.
-- reminder_day_at / reminder_hour_at: when the automatic WhatsApp reminders (a day and an hour before) went out,
-- or were skipped because there was nothing to send to; reset when the session moves.
-- reminded_at / reminded_by_id / reminder_note: the last reminder someone sent with "Send reminder", and what it reached.
ALTER TABLE induction_session
    ADD COLUMN reminder_day_at TIMESTAMP(6) NULL,
    ADD COLUMN reminder_hour_at TIMESTAMP(6) NULL,
    ADD COLUMN reminded_at TIMESTAMP(6) NULL,
    ADD COLUMN reminded_by_id BINARY(16) NULL,
    ADD COLUMN reminder_note VARCHAR(500) NULL;

CREATE INDEX idx_induction_session_starts ON induction_session (status, starts_at);
