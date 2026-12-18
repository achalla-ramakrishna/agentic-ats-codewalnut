-- PIPE-47: the Autopilot's personal interview is routed by a simple per-opening table: skill → interviewer
-- (e.g. Java → Dhaval, React → Sharath), with a fallback interviewer when no skill matches.
ALTER TABLE autopilot_setting ADD COLUMN skill_map TEXT NULL, ADD COLUMN fallback_interviewer VARCHAR(254) NULL;
