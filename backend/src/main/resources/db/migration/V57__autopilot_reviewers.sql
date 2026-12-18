-- PIPE-45: the Autopilot assigns each submitted AI interview to one of the chosen reviewers (least busy first).
ALTER TABLE autopilot_setting ADD COLUMN reviewers TEXT NULL;
