-- ONB-47: colleagues also invited to an induction session's Google Meet (comma-separated user ids).
ALTER TABLE induction_session ADD COLUMN guest_ids TEXT NULL;
