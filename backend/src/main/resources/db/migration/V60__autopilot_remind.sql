-- PIPE-48: the Autopilot reminds candidates who haven't started their Coffee Chat or AI interview a few days after it
-- was sent, as well as the day before it's due.
ALTER TABLE autopilot_setting ADD COLUMN remind_after_days INT NOT NULL DEFAULT 2;
