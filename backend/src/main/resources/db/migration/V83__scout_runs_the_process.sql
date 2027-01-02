-- INT-61: on: Scout runs the hiring process of INT-60 in this opening up to the 15 min call, instead of the Autopilot's own rules.
ALTER TABLE autopilot_setting ADD COLUMN fixed_process BOOLEAN NOT NULL DEFAULT FALSE;
