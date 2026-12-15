-- ONB-39: HR proposes times for an induction session; the trainer picks one (or asks for another); the accepted time
-- becomes the Google Meet invite.
ALTER TABLE induction_session ADD COLUMN proposed_slots TEXT NULL;
ALTER TABLE induction_session ADD COLUMN proposed_by VARCHAR(254) NULL;
ALTER TABLE induction_session ADD COLUMN proposed_at TIMESTAMP(6) NULL;
ALTER TABLE induction_session ADD COLUMN accepted_slot DATETIME(6) NULL;
ALTER TABLE induction_session ADD COLUMN proposal_reply TEXT NULL;
